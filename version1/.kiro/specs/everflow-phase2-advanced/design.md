# 设计文档: Everflow Phase 2 Advanced

## 概述

本设计文档描述 Everflow Phase 2 高级特性的技术实现方案。基于已完成的 Phase 2 基础（everflow-task、everflow-agent），增强四大功能组：

- **B 组（P0）**: 任务取消传播增强 — CancellableTask、CompositeTask、TaskHierarchy、CascadingCanceller、CleanupManager、ResourceGuard、TimeoutManager、取消事件
- **A 组（P0）**: Agent 模块增强 — 流式执行、ResponseParser、ContextInjectorHook、AgentConfig、会话事件、AgentSpecLoader、工厂增强、ToolPolicy 过滤
- **C 组（P1）**: 技能系统与 LSP 工具 — LSP 集成、AST-Grep、上下文注入、会话工具、交互式终端
- **D 组（P2）**: 分布式 Agent 通信 — 主节点规划、跨机器通信、群组管理、主节点选举、多模型调度、后台任务、会话高级操作

技术栈：纯 Kotlin + kotlinx.coroutines + kotlinx.serialization，无框架依赖。DDD 架构，每个模块对应限界上下文。

## 架构

### 模块依赖关系

```mermaid
graph TD
    subgraph "Phase 2 Advanced"
        TASK_ENH[everflow-task 增强]
        AGENT_ENH[everflow-agent 增强]
        COMM[everflow-communication]
    end

    subgraph "Phase 2 Base (已实现)"
        TASK[everflow-task]
        AGENT[everflow-agent]
    end

    subgraph "Phase 1 (已实现)"
        LLM[everflow-llm]
        TOOLS[everflow-tools]
        SKILL[everflow-skill]
        MEMORY[everflow-memory]
    end

    subgraph "Phase 0 (已实现)"
        CORE[everflow-core]
    end

    TASK_ENH --> TASK
    TASK_ENH --> CORE
    AGENT_ENH --> AGENT
    AGENT_ENH --> TASK_ENH
    AGENT_ENH --> LLM
    AGENT_ENH --> TOOLS
    AGENT_ENH --> MEMORY
    COMM --> AGENT_ENH
    COMM --> TASK_ENH
    COMM --> CORE
```

### 包结构

```
everflow-task/src/main/kotlin/com/everflow/task/
├── cancel/          # CancellableTask, CompositeTask, CascadingCanceller (增强)
├── hierarchy/       # TaskHierarchy (新增)
├── cleanup/         # CleanupManager, ResourceGuard (新增)
├── timeout/         # TimeoutManager (新增)
├── event/           # 取消事件 (增强)
├── api/             # TaskManager 取消增强 (增强)

everflow-agent/src/main/kotlin/com/everflow/agent/
├── config/          # AgentConfig (新增)
├── executor/        # ResponseParser (增强)
├── hook/            # ContextInjectorHook, RulesInjectorHook (增强)
├── spec/            # AgentSpecLoader, AgentSpecPrinter (增强)
├── api/             # AgentFactory 增强, Agent.executeStream (增强)
├── session/         # 会话事件 (增强)
├── event/           # SessionEvents (新增)

everflow-skill/src/main/kotlin/com/everflow/skill/
├── lsp/             # LspClient, LanguageServerConnection, LSP 工具 (新增)
├── astgrep/         # AstGrepTool (新增)
├── context/         # DirectoryAgentsInjector, RulesInjector (新增)
├── session/         # SessionTool (新增)
├── terminal/        # TmuxTool (新增)

everflow-communication/src/main/kotlin/com/everflow/communication/
├── planner/         # MasterPlanner, TaskDispatcher, ProgressAggregator (新增)
├── messenger/       # AgentMessenger (新增)
├── group/           # GroupManager (新增)
├── election/        # MasterElection (新增)
├── model/           # ModelSelectionStrategy (新增)
├── background/      # BackgroundTaskManager (新增)
```

### 设计模式

| 模式 | 应用场景 |
|------|---------|
| 模板方法 (Template Method) | CancellableTask — doExecute/onCancelled/cleanup |
| 组合 (Composite) | CompositeTask — 子任务管理 |
| 策略 (Strategy) | ModelSelectionStrategy — 按任务类型选模型 |
| 观察者 (Observer) | EventBus — 取消事件、会话事件 |
| 工厂 (Factory) | AgentFactory — 依赖注入增强 |
| 保护代理 (Guard) | ResourceGuard — 资源自动释放 |
| 责任链 (Chain of Responsibility) | Hook 系统 — ContextInjector、RulesInjector |

## 组件与接口

### B 组: 任务取消传播增强

#### CancellableTask 抽象类

```kotlin
// everflow-task/cancel/CancellableTask.kt
package com.everflow.task.cancel

import com.everflow.task.model.TaskResult

/**
 * 可取消任务抽象类 — 模板方法模式
 *
 * 封装取消检查、生命周期回调和资源清理的统一流程。
 * 子类只需实现 doExecute，可选覆盖 onCancellationRequested/onCancelled/cleanup。
 */
abstract class CancellableTask(
    val taskId: String,
    protected val cancellationToken: CancellationToken,
) {
    /** 模板方法：执行任务 */
    suspend fun execute(): TaskResult {
        val listener: (CancellationReason) -> Unit = { onCancellationRequested(it) }
        cancellationToken.addListener(listener)
        try {
            return doExecute()
        } catch (e: TaskCancelledException) {
            onCancelled(e.reason)
            return TaskResult.Cancelled(reason = e.reason.name)
        } finally {
            cancellationToken.removeListener(listener)
            cleanup()
        }
    }

    /** 子类实现：实际执行逻辑 */
    protected abstract suspend fun doExecute(): TaskResult

    /** 取消请求到达时的回调（默认空实现） */
    protected open fun onCancellationRequested(reason: CancellationReason) {}

    /** 任务被取消后的回调（默认空实现） */
    protected open fun onCancelled(reason: CancellationReason) {}

    /** 清理资源（finally 中调用，默认空实现） */
    protected open suspend fun cleanup() {}

    /** 检查取消状态，已取消则抛出异常 */
    protected fun checkCancellation() {
        cancellationToken.throwIfCancelled()
    }

    /** 在取消安全上下文中执行代码块 */
    protected suspend fun <T> withCancelSafe(block: suspend () -> T): T {
        checkCancellation()
        return block()
    }
}
```

#### CompositeTask

```kotlin
// everflow-task/cancel/CompositeTask.kt
package com.everflow.task.cancel

import com.everflow.task.model.TaskResult

/**
 * 复合任务 — 组合模式
 *
 * 支持创建子任务，子任务共享父级的取消令牌（通过 createChild）。
 * 父任务取消时，所有子任务自动取消。
 */
abstract class CompositeTask(
    taskId: String,
    cancellationToken: CancellationToken,
) : CancellableTask(taskId, cancellationToken) {

    private val children = mutableListOf<CancellableTask>()

    /** 创建子任务的取消令牌 */
    protected fun createChildToken(): CancellationToken =
        cancellationToken.createChild()

    /** 注册子任务 */
    protected fun addChild(child: CancellableTask) {
        synchronized(children) { children.add(child) }
    }

    /** 顺序执行所有子任务，收集结果 */
    protected suspend fun executeChildren(): List<TaskResult> {
        return children.map { child ->
            checkCancellation()
            child.execute()
        }
    }

    override suspend fun cleanup() {
        // 子任务的清理由各自的 finally 块处理
        children.clear()
    }
}
```

#### TaskHierarchy

```kotlin
// everflow-task/hierarchy/TaskHierarchy.kt
package com.everflow.task.hierarchy

import java.util.concurrent.ConcurrentHashMap

/**
 * 父子任务层级管理器
 *
 * 维护双向映射：parent → children, child → parent。
 * 线程安全：使用 ConcurrentHashMap。
 */
class TaskHierarchy {
    /** parentId → Set<childId> */
    private val children = ConcurrentHashMap<String, MutableSet<String>>()
    /** childId → parentId */
    private val parents = ConcurrentHashMap<String, String>()

    fun registerChild(parentId: String, childId: String) {
        children.getOrPut(parentId) { ConcurrentHashMap.newKeySet() }.add(childId)
        parents[childId] = parentId
    }

    fun unregister(taskId: String) {
        // 移除作为子节点的记录
        val parentId = parents.remove(taskId)
        if (parentId != null) {
            children[parentId]?.remove(taskId)
        }
        // 移除作为父节点的记录（子节点变为孤儿）
        val childIds = children.remove(taskId)
        childIds?.forEach { parents.remove(it) }
    }

    fun getChildren(parentId: String): Set<String> =
        children[parentId]?.toSet() ?: emptySet()

    fun getParent(childId: String): String? = parents[childId]

    fun getAllDescendants(taskId: String): Set<String> {
        val result = mutableSetOf<String>()
        val queue = ArrayDeque(getChildren(taskId))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (result.add(current)) {
                queue.addAll(getChildren(current))
            }
        }
        return result
    }

    fun getAncestors(taskId: String): List<String> {
        val result = mutableListOf<String>()
        var current = getParent(taskId)
        while (current != null) {
            result.add(current)
            current = getParent(current)
        }
        return result
    }
}
```

#### CascadingCanceller

```kotlin
// everflow-task/cancel/CascadingCanceller.kt
package com.everflow.task.cancel

import com.everflow.core.event.EventBus
import com.everflow.task.event.TaskCancelledEvent
import com.everflow.task.hierarchy.TaskHierarchy
import org.slf4j.LoggerFactory

/**
 * 级联取消执行器
 *
 * 自底向上取消所有后代任务：先取消叶子节点，再取消中间节点。
 * 单个任务取消失败不影响其余任务的取消。
 */
class CascadingCanceller(
    private val hierarchy: TaskHierarchy,
    private val tokenRegistry: Map<String, CancellationToken>,
    private val eventBus: EventBus,
) {
    private val logger = LoggerFactory.getLogger(CascadingCanceller::class.java)

    suspend fun cancelCascading(taskId: String, reason: CancellationReason) {
        val descendants = hierarchy.getAllDescendants(taskId)
        // 自底向上：按层级深度排序（叶子优先）
        val sorted = descendants.sortedByDescending { hierarchy.getAncestors(it).size }

        val errors = mutableListOf<Pair<String, Exception>>()
        for (descendantId in sorted) {
            try {
                tokenRegistry[descendantId]?.cancel(reason)
            } catch (e: Exception) {
                logger.error("Failed to cancel task {}: {}", descendantId, e.message)
                errors.add(descendantId to e)
            }
        }
        // 最后取消自身
        tokenRegistry[taskId]?.cancel(reason)

        eventBus.publish(
            TaskCancelledEvent(
                taskId = taskId,
                reason = reason,
                graceful = true,
                cleanupSuccessful = errors.isEmpty(),
            )
        )
    }
}
```

#### CleanupManager

```kotlin
// everflow-task/cleanup/CleanupManager.kt
package com.everflow.task.cleanup

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * 清理回调管理器
 *
 * 按注册逆序执行清理回调。
 * 在不可取消的协程上下文中执行，确保清理不被中断。
 * 单个回调失败不影响其余回调。
 */
class CleanupManager {
    private val logger = LoggerFactory.getLogger(CleanupManager::class.java)
    private val callbacks = ConcurrentHashMap<String, MutableList<suspend () -> Unit>>()

    fun registerCleanup(taskId: String, callback: suspend () -> Unit) {
        callbacks.getOrPut(taskId) { mutableListOf() }.add(callback)
    }

    suspend fun cleanup(taskId: String) {
        val taskCallbacks = callbacks.remove(taskId) ?: return
        withContext(NonCancellable) {
            for (callback in taskCallbacks.reversed()) {
                try {
                    callback()
                } catch (e: Exception) {
                    logger.error("Cleanup callback failed for task {}: {}", taskId, e.message)
                }
            }
        }
    }

    fun hasCallbacks(taskId: String): Boolean =
        callbacks.containsKey(taskId) && callbacks[taskId]?.isNotEmpty() == true
}
```

#### ResourceGuard

```kotlin
// everflow-task/cleanup/ResourceGuard.kt
package com.everflow.task.cleanup

import java.io.Closeable

/**
 * 资源保护器
 *
 * 封装 Closeable 资源，自动向 CleanupManager 注册关闭回调。
 * 任务清理时自动释放资源。
 */
class ResourceGuard<T : Closeable>(
    private val resource: T,
    taskId: String,
    cleanupManager: CleanupManager,
) : Closeable {

    init {
        cleanupManager.registerCleanup(taskId) { resource.close() }
    }

    fun get(): T = resource

    override fun close() {
        resource.close()
    }
}
```

#### TimeoutManager

```kotlin
// everflow-task/timeout/TimeoutManager.kt
package com.everflow.task.timeout

import com.everflow.task.cancel.CancellationReason
import com.everflow.task.cancel.CancellationToken
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

/**
 * 超时管理器
 *
 * 为任务、LLM 请求和工具执行配置独立超时。
 * 超时后自动通过 CancellationToken 取消。
 */
class TimeoutManager(
    private val config: TimeoutConfig = TimeoutConfig(),
) {
    private val activeTimers = ConcurrentHashMap<String, Job>()

    fun startTaskTimeout(
        taskId: String,
        token: CancellationToken,
        scope: CoroutineScope,
        timeoutMs: Long = config.taskTimeoutMs,
    ) {
        val job = scope.launch {
            delay(timeoutMs)
            token.cancel(CancellationReason.Timeout)
        }
        activeTimers[taskId] = job
    }

    fun cancelTimeout(taskId: String) {
        activeTimers.remove(taskId)?.cancel()
    }

    fun updateConfig(newConfig: TimeoutConfig) {
        // 仅影响后续新任务
    }
}

data class TimeoutConfig(
    val taskTimeoutMs: Long = 30 * 60 * 1000L,      // 30 分钟
    val llmRequestTimeoutMs: Long = 2 * 60 * 1000L,  // 2 分钟
    val toolExecutionTimeoutMs: Long = 5 * 60 * 1000L, // 5 分钟
) {
    init {
        require(taskTimeoutMs > 0) { "taskTimeoutMs must be positive" }
        require(llmRequestTimeoutMs > 0) { "llmRequestTimeoutMs must be positive" }
        require(toolExecutionTimeoutMs > 0) { "toolExecutionTimeoutMs must be positive" }
    }
}
```

#### TaskManager 取消增强

```kotlin
// 在 TaskManager 接口中新增方法
interface TaskManager : Lifecycle {
    // ... 已有方法 ...

    /** 优雅取消：等待最多 gracefulTimeoutMs 让任务自行清理 */
    suspend fun gracefulCancel(taskId: String, reason: String, gracefulTimeoutMs: Long = 30_000L): Task?

    /** 强制取消：立即取消，跳过清理等待 */
    suspend fun forceCancel(taskId: String, reason: String): Task?

    /** 批量取消 */
    suspend fun cancelTasks(taskIds: List<String>, reason: String): List<Task>

    /** 按 Agent 取消 */
    suspend fun cancelAgentTasks(agentId: String, reason: String): List<Task>
}
```

#### 取消事件

```kotlin
// everflow-task/event/CancellationEvents.kt
package com.everflow.task.event

import com.everflow.core.event.Event
import com.everflow.task.cancel.CancellationReason

data class CancellationRequestedEvent(
    val taskId: String,
    val reason: CancellationReason,
    val requestedBy: String,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event

data class TaskCancelledEvent(
    val taskId: String,
    val reason: CancellationReason,
    val graceful: Boolean,
    val cleanupSuccessful: Boolean,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event

data class CancellationFailedEvent(
    val taskId: String,
    val reason: CancellationReason,
    val error: String,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event
```

### A 组: Agent 模块增强

#### AgentConfig

```kotlin
// everflow-agent/config/AgentConfig.kt
package com.everflow.agent.config

/**
 * Agent 模块配置 — 值对象
 *
 * 集中管理 Agent 相关的配置参数。
 * 不可变，init 块做防御性校验。
 */
data class AgentConfig(
    val maxConcurrentSessions: Int = 10,
    val defaultTimeoutMs: Long = 1_800_000L,
    val defaultModel: String = "claude-sonnet-4-20250514",
    val defaultTemperature: Double = 0.1,
    val defaultMaxTokens: Int = 4096,
    val maxRetries: Int = 3,
    val retryDelayMs: Long = 1000L,
) {
    init {
        require(maxConcurrentSessions > 0) { "maxConcurrentSessions must be positive" }
        require(defaultTimeoutMs > 0) { "defaultTimeoutMs must be positive" }
        require(defaultModel.isNotBlank()) { "defaultModel must not be blank" }
        require(defaultTemperature in 0.0..2.0) { "defaultTemperature must be in [0.0, 2.0]" }
        require(defaultMaxTokens > 0) { "defaultMaxTokens must be positive" }
        require(maxRetries >= 0) { "maxRetries must be non-negative" }
        require(retryDelayMs >= 0) { "retryDelayMs must be non-negative" }
    }
}
```

#### AgentSpecLoader & AgentSpecPrinter

```kotlin
// everflow-agent/spec/AgentSpecLoader.kt
package com.everflow.agent.spec

/**
 * AgentSpec 加载器
 *
 * 从 YAML 或 JSON 文件加载 AgentSpec。
 * 根据文件扩展名自动选择解析器。
 */
class AgentSpecLoader {
    fun loadFromYaml(content: String): Result<AgentSpec>
    fun loadFromJson(content: String): Result<AgentSpec>
    fun loadFromFile(path: String): Result<AgentSpec>
}

/**
 * AgentSpec 打印器
 *
 * 将 AgentSpec 格式化输出为 YAML 字符串。
 * 与 AgentSpecLoader 构成往返一致性。
 */
class AgentSpecPrinter {
    fun printToYaml(spec: AgentSpec): String
}
```

#### ResponseParser

```kotlin
// everflow-agent/executor/ResponseParser.kt
package com.everflow.agent.executor

/**
 * LLM 响应解析器
 *
 * 从 LLM 文本响应中提取结构化内容。
 * 支持工具调用标记提取、纯文本降级。
 */
class ResponseParser {
    fun parse(rawResponse: String): ParsedResponse
}

class ResponseParserPrinter {
    fun print(response: ParsedResponse): String
}

sealed class ParsedResponse {
    data class Text(val content: String) : ParsedResponse()
    data class ToolCall(
        val toolName: String,
        val arguments: Map<String, Any?>,
        val rawText: String = "",
    ) : ParsedResponse()
    data class Mixed(
        val textParts: List<String>,
        val toolCalls: List<ToolCall>,
    ) : ParsedResponse()
    data class Degraded(val rawText: String, val parseError: String) : ParsedResponse()
}
```

#### Agent.executeStream

```kotlin
// Agent 接口增强
interface Agent {
    val spec: AgentSpec
    val state: AgentState
    suspend fun execute(task: String, context: AgentContext): AgentResult
    fun cancel()

    /** 流式执行，返回 AgentChunk 流 */
    fun executeStream(task: String, context: AgentContext): Flow<AgentChunk>
}
```

#### AgentFactory 增强

```kotlin
// everflow-agent/api/EnhancedAgentFactory.kt
package com.everflow.agent.api

import com.everflow.agent.config.AgentConfig
import com.everflow.agent.spec.AgentSpec
import com.everflow.core.hook.HookManager
import com.everflow.llm.api.LlmProvider
import com.everflow.memory.api.MemoryStore
import com.everflow.tools.api.ToolRegistry

/**
 * 增强版 AgentFactory
 *
 * 创建 Agent 时注入所有依赖，并根据 ToolPolicy 过滤工具集。
 */
class EnhancedAgentFactory(
    private val llmProvider: LlmProvider,
    private val toolRegistry: ToolRegistry,
    private val memoryStore: MemoryStore,
    private val hookManager: HookManager,
    private val config: AgentConfig = AgentConfig(),
) : AgentFactory {

    override fun create(spec: AgentSpec): Agent {
        val filteredTools = filterTools(spec.toolPolicy)
        // 创建注入了依赖的 Agent 实例
        return InjectedAgent(spec, llmProvider, filteredTools, memoryStore, hookManager)
    }

    private fun filterTools(policy: ToolPolicy): List<Tool> {
        var tools = toolRegistry.list()
        if (policy.allowedTools.isNotEmpty()) {
            tools = tools.filter { it.name in policy.allowedTools }
        }
        if (policy.deniedTools.isNotEmpty()) {
            tools = tools.filter { it.name !in policy.deniedTools }
        }
        return tools
    }
}
```

#### 会话事件

```kotlin
// everflow-agent/event/SessionEvents.kt
package com.everflow.agent.event

import com.everflow.core.event.Event

data class SessionCreatedEvent(
    val sessionId: String,
    val agentName: String,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event

data class SessionStartedEvent(
    val sessionId: String,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event

data class SessionCompletedEvent(
    val sessionId: String,
    val result: String,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event

data class SessionFailedEvent(
    val sessionId: String,
    val error: String,
    override val timestamp: Long = System.currentTimeMillis(),
) : Event
```

#### ContextInjectorHook & RulesInjectorHook

```kotlin
// everflow-agent/hook/ContextInjectorHook.kt
package com.everflow.agent.hook

import com.everflow.core.hook.*
import java.io.File

/**
 * 上下文注入 Hook
 *
 * POST_TOOL_USE 触发，从工作目录向上遍历查找 AGENTS.md，
 * 找到则追加到工具结果中。
 */
class ContextInjectorHook(
    private val workingDirectory: String,
) : Hook {
    override val name = "context-injector"
    override val trigger = HookTrigger.POST_TOOL_USE
    override val priority = 50
    override var enabled = true

    override suspend fun execute(context: HookContext): HookResult {
        val agentsMd = findAgentsMd(workingDirectory) ?: return HookResult.Continue
        val content = agentsMd.readText()
        // 追加到上下文
        val modifiedContext = context.copy(
            additionalContext = (context.additionalContext ?: "") + "\n\n## AGENTS.md\n$content"
        )
        return HookResult.Modify(modifiedContext)
    }

    private fun findAgentsMd(dir: String): File? {
        var current = File(dir)
        while (current.exists()) {
            val agentsMd = File(current, "AGENTS.md")
            if (agentsMd.exists()) return agentsMd
            current = current.parentFile ?: break
        }
        return null
    }
}

// everflow-agent/hook/RulesInjectorHook.kt
package com.everflow.agent.hook

import com.everflow.core.hook.*
import java.io.File
import java.nio.file.FileSystems

/**
 * 规则注入 Hook
 *
 * POST_TOOL_USE 触发，根据当前操作的文件路径匹配 .everflow/rules/*.md，
 * 匹配的规则内容追加到工具结果中。
 */
class RulesInjectorHook(
    private val rulesDirectory: String,
) : Hook {
    override val name = "rules-injector"
    override val trigger = HookTrigger.POST_TOOL_USE
    override val priority = 40
    override var enabled = true

    override suspend fun execute(context: HookContext): HookResult {
        val filePath = context.filePath ?: return HookResult.Continue
        val matchedRules = findMatchingRules(filePath)
        if (matchedRules.isEmpty()) return HookResult.Continue

        val rulesContent = matchedRules.joinToString("\n\n") { it.readText() }
        val modifiedContext = context.copy(
            additionalContext = (context.additionalContext ?: "") + "\n\n## Rules\n$rulesContent"
        )
        return HookResult.Modify(modifiedContext)
    }

    private fun findMatchingRules(filePath: String): List<File> {
        val rulesDir = File(rulesDirectory)
        if (!rulesDir.exists()) return emptyList()
        return rulesDir.listFiles { f -> f.extension == "md" }
            ?.filter { ruleFile -> matchesGlob(ruleFile, filePath) }
            ?: emptyList()
    }

    private fun matchesGlob(ruleFile: File, filePath: String): Boolean {
        // 从规则文件的 frontmatter 中提取 globs 模式并匹配
        val content = ruleFile.readText()
        val globPatterns = extractGlobs(content)
        return globPatterns.any { pattern ->
            FileSystems.getDefault().getPathMatcher("glob:$pattern")
                .matches(java.nio.file.Path.of(filePath))
        }
    }

    private fun extractGlobs(content: String): List<String> {
        // 解析 YAML frontmatter 中的 globs 字段
        val frontmatterRegex = Regex("---\\s*\\n(.*?)\\n---", RegexOption.DOT_MATCHES_ALL)
        val match = frontmatterRegex.find(content) ?: return emptyList()
        val globsRegex = Regex("globs:\\s*\\[(.+?)]")
        val globsMatch = globsRegex.find(match.groupValues[1]) ?: return emptyList()
        return globsMatch.groupValues[1].split(",").map { it.trim().trim('"', '\'') }
    }
}
```

### C 组: 技能系统与 LSP 工具

#### LspClient 接口与 LSP 工具

```kotlin
// everflow-skill/lsp/LspClient.kt
package com.everflow.skill.lsp

/**
 * LSP 客户端接口
 *
 * 封装语言服务器协议操作。
 * 按文件扩展名自动检测语言并路由到对应的语言服务器。
 */
interface LspClient {
    fun getServer(languageId: String): LanguageServerConnection?
    suspend fun getDiagnostics(path: String): List<Diagnostic>
    suspend fun rename(path: String, position: Position, newName: String): RenameResult
    suspend fun gotoDefinition(path: String, position: Position): List<Location>
    suspend fun findReferences(path: String, position: Position): List<Location>
    suspend fun getSymbols(path: String): List<DocumentSymbol>
    suspend fun getCodeActions(path: String, range: Range): List<CodeAction>
    suspend fun prepareRename(path: String, position: Position): PrepareRenameResult?
}

data class Position(val line: Int, val character: Int)
data class Range(val start: Position, val end: Position)
data class Location(val path: String, val range: Range)
data class Diagnostic(
    val range: Range,
    val severity: DiagnosticSeverity,
    val message: String,
    val source: String? = null,
)
enum class DiagnosticSeverity { ERROR, WARNING, INFORMATION, HINT }
data class DocumentSymbol(val name: String, val kind: String, val range: Range)
data class CodeAction(val title: String, val kind: String)
data class RenameResult(val changes: Map<String, List<TextEdit>>)
data class TextEdit(val range: Range, val newText: String)
data class PrepareRenameResult(val range: Range, val placeholder: String)

/**
 * 语言服务器连接
 */
interface LanguageServerConnection {
    val languageId: String
    val isConnected: Boolean
    suspend fun initialize()
    suspend fun shutdown()
}
```

#### LSP 工具实现（7 个工具注册为 Tool）

```kotlin
// everflow-skill/lsp/LspTools.kt
package com.everflow.skill.lsp

import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolResult

/**
 * LSP 工具集
 *
 * 每个 LSP 操作封装为一个 Tool，注册到 ToolRegistry。
 */
class LspDiagnosticsTool(private val lspClient: LspClient) : Tool {
    override val name = "lsp_diagnostics"
    override val description = "获取文件的诊断信息（错误、警告等）"
    override val category = ToolCategory.CODE_ANALYSIS
    override val parameters = mapOf("path" to "文件路径")

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val path = arguments["path"] as? String
            ?: return ToolResult.Error("Missing required parameter: path")
        return try {
            val diagnostics = lspClient.getDiagnostics(path)
            ToolResult.Success(formatDiagnostics(diagnostics))
        } catch (e: Exception) {
            ToolResult.Error("LSP diagnostics failed: ${e.message}")
        }
    }

    private fun formatDiagnostics(diagnostics: List<Diagnostic>): String =
        diagnostics.joinToString("\n") { d ->
            "${d.severity}: ${d.message} at ${d.range.start.line}:${d.range.start.character}"
        }
}
// 其余 6 个 LSP 工具（lsp_rename, lsp_goto_definition, lsp_find_references,
// lsp_symbols, lsp_code_action, lsp_prepare_rename）结构类似，省略重复代码。
```

#### AstGrepTool

```kotlin
// everflow-skill/astgrep/AstGrepTool.kt
package com.everflow.skill.astgrep

import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolResult

/**
 * AST-Grep 搜索工具
 *
 * 基于语法树的代码搜索，调用外部 ast-grep CLI。
 */
class AstGrepSearchTool : Tool {
    override val name = "ast_grep_search"
    override val description = "基于语法树模式搜索代码"
    override val category = ToolCategory.CODE_ANALYSIS
    override val parameters = mapOf(
        "pattern" to "搜索模式",
        "language" to "语言（可选）",
        "path" to "搜索路径（可选）",
    )

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val pattern = arguments["pattern"] as? String
            ?: return ToolResult.Error("Missing required parameter: pattern")
        val language = arguments["language"] as? String
        val path = arguments["path"] as? String ?: "."
        return try {
            val result = executeAstGrep("search", pattern, language, path)
            ToolResult.Success(result)
        } catch (e: Exception) {
            ToolResult.Error("ast-grep search failed: ${e.message}")
        }
    }

    private fun executeAstGrep(
        command: String, pattern: String, language: String?, path: String
    ): String {
        val cmd = mutableListOf("sg", "--pattern", pattern, path)
        if (language != null) cmd.addAll(listOf("--lang", language))
        val process = ProcessBuilder(cmd).redirectErrorStream(true).start()
        return process.inputStream.bufferedReader().readText()
    }
}

/**
 * AST-Grep 替换工具
 */
class AstGrepReplaceTool : Tool {
    override val name = "ast_grep_replace"
    override val description = "基于语法树模式替换代码"
    override val category = ToolCategory.CODE_EDIT
    override val parameters = mapOf(
        "pattern" to "搜索模式",
        "replacement" to "替换内容",
        "language" to "语言（可选）",
        "path" to "搜索路径（可选）",
        "dryRun" to "预览模式（可选，默认 false）",
    )

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val pattern = arguments["pattern"] as? String
            ?: return ToolResult.Error("Missing required parameter: pattern")
        val replacement = arguments["replacement"] as? String
            ?: return ToolResult.Error("Missing required parameter: replacement")
        val dryRun = arguments["dryRun"] as? Boolean ?: false
        val language = arguments["language"] as? String
        val path = arguments["path"] as? String ?: "."
        return try {
            val cmd = mutableListOf("sg", "--pattern", pattern, "--rewrite", replacement, path)
            if (language != null) cmd.addAll(listOf("--lang", language))
            if (dryRun) cmd.add("--dry-run")
            val process = ProcessBuilder(cmd).redirectErrorStream(true).start()
            ToolResult.Success(process.inputStream.bufferedReader().readText())
        } catch (e: Exception) {
            ToolResult.Error("ast-grep replace failed: ${e.message}")
        }
    }
}
```

#### SessionTool

```kotlin
// everflow-skill/session/SessionTool.kt
package com.everflow.skill.session

import com.everflow.agent.api.SessionManager
import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolResult

/**
 * 会话列表工具
 */
class SessionListTool(private val sessionManager: SessionManager) : Tool {
    override val name = "session_list"
    override val description = "列出所有活跃会话"
    override val category = ToolCategory.SESSION
    override val parameters = mapOf("limit" to "返回数量限制（可选）")

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val sessions = sessionManager.listActive()
        val limit = (arguments["limit"] as? Number)?.toInt() ?: sessions.size
        val result = sessions.take(limit).joinToString("\n") { s ->
            "${s.id} | ${s.agentName} | ${s.state}"
        }
        return ToolResult.Success(result)
    }
}

/**
 * 会话读取工具
 */
class SessionReadTool(private val sessionManager: SessionManager) : Tool {
    override val name = "session_read"
    override val description = "读取会话的消息历史"
    override val category = ToolCategory.SESSION
    override val parameters = mapOf(
        "sessionId" to "会话 ID",
        "limit" to "消息数量限制（可选）",
    )

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val sessionId = arguments["sessionId"] as? String
            ?: return ToolResult.Error("Missing required parameter: sessionId")
        val session = sessionManager.get(sessionId)
            ?: return ToolResult.Error("Session not found: $sessionId")
        // 返回会话消息历史
        return ToolResult.Success("Session $sessionId messages")
    }
}

/**
 * 会话搜索工具
 */
class SessionSearchTool(private val sessionManager: SessionManager) : Tool {
    override val name = "session_search"
    override val description = "搜索会话消息"
    override val category = ToolCategory.SESSION
    override val parameters = mapOf(
        "query" to "搜索关键词",
        "sessionId" to "限定会话 ID（可选）",
    )

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val query = arguments["query"] as? String
            ?: return ToolResult.Error("Missing required parameter: query")
        return ToolResult.Success("Search results for: $query")
    }
}

/**
 * 会话信息工具
 */
class SessionInfoTool(private val sessionManager: SessionManager) : Tool {
    override val name = "session_info"
    override val description = "获取会话元数据和统计信息"
    override val category = ToolCategory.SESSION
    override val parameters = mapOf("sessionId" to "会话 ID")

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val sessionId = arguments["sessionId"] as? String
            ?: return ToolResult.Error("Missing required parameter: sessionId")
        val session = sessionManager.get(sessionId)
            ?: return ToolResult.Error("Session not found: $sessionId")
        return ToolResult.Success("Session info for: $sessionId")
    }
}
```

#### TmuxTool

```kotlin
// everflow-skill/terminal/TmuxTool.kt
package com.everflow.skill.terminal

import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolResult
import java.util.concurrent.TimeUnit

/**
 * 交互式终端工具
 *
 * 通过 tmux 执行长时间运行的命令。
 */
class TmuxTool(
    private val defaultTimeoutSeconds: Long = 30,
) : Tool {
    override val name = "interactive_bash"
    override val description = "在 tmux 会话中执行交互式命令"
    override val category = ToolCategory.TERMINAL
    override val parameters = mapOf(
        "command" to "要执行的命令",
        "timeout" to "超时秒数（可选）",
    )

    override suspend fun execute(arguments: Map<String, Any?>, agentId: String): ToolResult {
        val command = arguments["command"] as? String
            ?: return ToolResult.Error("Missing required parameter: command")
        val timeout = (arguments["timeout"] as? Number)?.toLong() ?: defaultTimeoutSeconds

        return try {
            if (!isTmuxAvailable()) {
                return ToolResult.Error("tmux is not installed or not available")
            }
            val sessionName = "everflow-$agentId"
            ensureSession(sessionName)
            sendCommand(sessionName, command)
            val output = captureOutput(sessionName, timeout)
            ToolResult.Success(output)
        } catch (e: Exception) {
            ToolResult.Error("tmux execution failed: ${e.message}")
        }
    }

    private fun isTmuxAvailable(): Boolean =
        try { ProcessBuilder("which", "tmux").start().waitFor() == 0 } catch (_: Exception) { false }

    private fun ensureSession(name: String) {
        ProcessBuilder("tmux", "has-session", "-t", name).start().waitFor().let { exitCode ->
            if (exitCode != 0) {
                ProcessBuilder("tmux", "new-session", "-d", "-s", name).start().waitFor()
            }
        }
    }

    private fun sendCommand(session: String, command: String) {
        ProcessBuilder("tmux", "send-keys", "-t", session, command, "Enter").start().waitFor()
    }

    private fun captureOutput(session: String, timeoutSeconds: Long): String {
        Thread.sleep(timeoutSeconds * 1000)
        val process = ProcessBuilder("tmux", "capture-pane", "-t", session, "-p").start()
        process.waitFor(5, TimeUnit.SECONDS)
        return process.inputStream.bufferedReader().readText()
    }
}
```

### D 组: 分布式 Agent 通信

#### MasterPlanner & TaskDispatcher & ProgressAggregator

```kotlin
// everflow-communication/planner/MasterPlanner.kt
package com.everflow.communication.planner

/**
 * 主节点规划器
 *
 * 将高层目标分解为可分布式执行的任务计划。
 */
interface MasterPlanner {
    suspend fun plan(goal: String): DistributedPlan
    suspend fun replan(plan: DistributedPlan, feedback: PlanFeedback): DistributedPlan
}

data class DistributedPlan(
    val planId: String,
    val tasks: List<PlannedTask>,
    val dependencies: Map<String, Set<String>>,
)

data class PlannedTask(
    val taskId: String,
    val description: String,
    val requiredCapabilities: Set<String>,
    val estimatedDuration: Long,
)

data class PlanFeedback(
    val planId: String,
    val completedTasks: Set<String>,
    val failedTasks: Map<String, String>,
    val message: String,
)

// everflow-communication/planner/TaskDispatcher.kt
package com.everflow.communication.planner

/**
 * 任务分发器
 *
 * 根据节点能力标签、当前负载和亲和性规则分配任务。
 */
interface TaskDispatcher {
    suspend fun dispatch(task: PlannedTask): DispatchResult
    fun registerNode(node: NodeInfo)
    fun unregisterNode(nodeId: String)
}

data class NodeInfo(
    val nodeId: String,
    val capabilities: Set<String>,
    val currentLoad: Double,
    val maxConcurrency: Int,
)

data class DispatchResult(
    val taskId: String,
    val assignedNodeId: String,
    val success: Boolean,
    val error: String? = null,
)

// everflow-communication/planner/ProgressAggregator.kt
package com.everflow.communication.planner

/**
 * 进度聚合器
 *
 * 收集各节点的任务进度更新，汇总全局进度。
 */
interface ProgressAggregator {
    fun reportProgress(update: TaskUpdate)
    fun getGlobalProgress(planId: String): GlobalProgress
    fun detectBlocked(planId: String): List<String>
}

data class TaskUpdate(
    val taskId: String,
    val nodeId: String,
    val progress: Double,
    val status: String,
    val timestamp: Long = System.currentTimeMillis(),
)

data class GlobalProgress(
    val planId: String,
    val totalTasks: Int,
    val completedTasks: Int,
    val failedTasks: Int,
    val overallProgress: Double,
)
```

#### AgentMessenger

```kotlin
// everflow-communication/messenger/AgentMessenger.kt
package com.everflow.communication.messenger

import kotlinx.coroutines.flow.Flow

/**
 * Agent 消息通信接口
 *
 * 支持点对点、群组和广播通信。
 */
interface AgentMessenger {
    suspend fun sendTo(targetAgentId: String, message: AgentMessage)
    suspend fun sendToGroup(groupId: String, message: AgentMessage)
    suspend fun broadcast(message: AgentMessage)
    suspend fun request(targetAgentId: String, message: AgentMessage, timeoutMs: Long = 30_000): AgentMessage
    fun subscribe(messageType: String, handler: suspend (AgentMessage) -> Unit)
    fun subscribeGroup(groupId: String, handler: suspend (AgentMessage) -> Unit)
    fun incoming(): Flow<AgentMessage>
}

data class AgentMessage(
    val id: String,
    val fromAgentId: String,
    val toAgentId: String? = null,
    val groupId: String? = null,
    val type: String,
    val payload: String,
    val correlationId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)
```

#### GroupManager

```kotlin
// everflow-communication/group/GroupManager.kt
package com.everflow.communication.group

/**
 * 群组管理器
 *
 * 管理任务组和主题组。
 */
interface GroupManager {
    fun createTaskGroup(taskId: String, members: Set<String> = emptySet()): AgentGroup
    fun createTopicGroup(topic: String, members: Set<String> = emptySet()): AgentGroup
    fun join(groupId: String, agentId: String)
    fun leave(groupId: String, agentId: String)
    fun getGroup(groupId: String): AgentGroup?
    fun getAgentGroups(agentId: String): List<AgentGroup>
    suspend fun broadcastToGroup(groupId: String, message: Any)
}

data class AgentGroup(
    val groupId: String,
    val type: GroupType,
    val members: Set<String>,
    val metadata: Map<String, String> = emptyMap(),
)

enum class GroupType { TASK, TOPIC }
```

#### MasterElection

```kotlin
// everflow-communication/election/MasterElection.kt
package com.everflow.communication.election

/**
 * 主节点选举接口
 *
 * 实现领导者选举协议。
 */
interface MasterElection {
    suspend fun campaign(nodeId: String): ElectionResult
    fun currentMaster(): String?
    fun onMasterLost(callback: () -> Unit)
    fun isMaster(): Boolean
}

data class ElectionResult(
    val elected: Boolean,
    val masterId: String,
    val term: Long,
)
```

#### ModelSelectionStrategy

```kotlin
// everflow-communication/model/ModelSelectionStrategy.kt
package com.everflow.communication.model

/**
 * 模型选择策略
 *
 * 按任务类型和复杂度选择最优 LLM 模型。
 */
interface ModelSelectionStrategy {
    fun select(taskType: TaskType): String
    fun registerMapping(taskType: TaskType, model: String)
}

enum class TaskType {
    SIMPLE_EDIT,      // 简单编辑 → 轻量模型
    CODE_REVIEW,      // 代码审查 → 中等模型
    ARCHITECTURE,     // 架构设计 → 高级模型
    BUG_FIX,          // Bug 修复 → 中等模型
    REFACTORING,      // 重构 → 高级模型
    DOCUMENTATION,    // 文档 → 轻量模型
    TESTING,          // 测试 → 中等模型
}
```

#### BackgroundTaskManager

```kotlin
// everflow-communication/background/BackgroundTaskManager.kt
package com.everflow.communication.background

/**
 * 后台任务管理器
 *
 * 管理后台运行的长时间任务。
 */
interface BackgroundTaskManager {
    fun backgroundCurrentTask(taskId: String): Boolean
    fun listTasks(): List<BackgroundTask>
    fun getTask(taskId: String): BackgroundTask?
    fun onTaskComplete(taskId: String, callback: (BackgroundTask) -> Unit)
}

data class BackgroundTask(
    val taskId: String,
    val description: String,
    val status: BackgroundTaskStatus,
    val progress: Double = 0.0,
    val startedAt: Long = System.currentTimeMillis(),
)

enum class BackgroundTaskStatus { RUNNING, COMPLETED, FAILED, CANCELLED }
```

#### SessionManager 高级操作

```kotlin
// SessionManager 接口增强
interface SessionManager {
    // ... 已有方法 ...

    /** 恢复会话 */
    suspend fun resume(sessionId: String): AgentSession
    /** 分叉会话 */
    suspend fun fork(sessionId: String): AgentSession
    /** 重命名会话 */
    suspend fun rename(sessionId: String, newName: String)
    /** 添加标签 */
    suspend fun tag(sessionId: String, tags: Set<String>)
    /** 压缩上下文 */
    suspend fun compact(sessionId: String)
    /** 获取上下文使用统计 */
    suspend fun contextUsage(sessionId: String): ContextUsageInfo
}

data class ContextUsageInfo(
    val sessionId: String,
    val totalTokens: Int,
    val messageCount: Int,
    val compactedCount: Int,
)
```

## 数据模型

### 核心数据模型关系

```mermaid
classDiagram
    class CancellableTask {
        <<abstract>>
        +taskId: String
        #cancellationToken: CancellationToken
        +execute(): TaskResult
        #doExecute(): TaskResult
        #onCancellationRequested(reason)
        #onCancelled(reason)
        #cleanup()
        #checkCancellation()
    }

    class CompositeTask {
        <<abstract>>
        -children: List~CancellableTask~
        #createChildToken(): CancellationToken
        #addChild(child)
        #executeChildren(): List~TaskResult~
    }

    class TaskHierarchy {
        -children: ConcurrentHashMap
        -parents: ConcurrentHashMap
        +registerChild(parentId, childId)
        +unregister(taskId)
        +getAllDescendants(taskId): Set
        +getAncestors(taskId): List
    }

    class CleanupManager {
        -callbacks: ConcurrentHashMap
        +registerCleanup(taskId, callback)
        +cleanup(taskId)
    }

    class ResourceGuard~T~ {
        -resource: T
        +get(): T
        +close()
    }

    class TimeoutConfig {
        +taskTimeoutMs: Long
        +llmRequestTimeoutMs: Long
        +toolExecutionTimeoutMs: Long
    }

    class AgentConfig {
        +maxConcurrentSessions: Int
        +defaultTimeoutMs: Long
        +defaultModel: String
        +defaultTemperature: Double
        +defaultMaxTokens: Int
    }

    class ParsedResponse {
        <<sealed>>
    }
    class Text { +content: String }
    class ToolCallResponse { +toolName: String; +arguments: Map }
    class Mixed { +textParts: List; +toolCalls: List }
    class Degraded { +rawText: String; +parseError: String }

    CancellableTask <|-- CompositeTask
    CancellableTask --> CancellationToken
    CompositeTask --> CancellableTask : children
    ResourceGuard --> CleanupManager
    ParsedResponse <|-- Text
    ParsedResponse <|-- ToolCallResponse
    ParsedResponse <|-- Mixed
    ParsedResponse <|-- Degraded
```

### 事件模型

| 事件 | 字段 | 触发时机 |
|------|------|---------|
| CancellationRequestedEvent | taskId, reason, requestedBy, timestamp | 取消请求发起 |
| TaskCancelledEvent | taskId, reason, graceful, cleanupSuccessful, timestamp | 任务取消完成 |
| CancellationFailedEvent | taskId, reason, error, timestamp | 取消过程出错 |
| SessionCreatedEvent | sessionId, agentName, timestamp | 会话创建 |
| SessionStartedEvent | sessionId, timestamp | 会话开始执行 |
| SessionCompletedEvent | sessionId, result, timestamp | 会话成功完成 |
| SessionFailedEvent | sessionId, error, timestamp | 会话执行失败 |

## 正确性属性

*正确性属性是系统在所有有效执行中应保持为真的特征或行为——本质上是关于系统应该做什么的形式化陈述。属性是人类可读规范与机器可验证正确性保证之间的桥梁。*

以下属性基于需求文档中的验收标准推导，经过冗余消除后保留独立的验证价值。

### Property 1: CancellableTask cleanup 不变量

*For any* CancellableTask 子类实例和任意执行结果（成功、取消或异常），execute 方法完成后 cleanup 方法必定被调用。

**Validates: Requirements 1.3**

### Property 2: CancellableTask 取消回调触发

*For any* CancellableTask 子类实例，当 CancellationToken 在 doExecute 执行期间被取消导致 TaskCancelledException，onCancelled 回调必定被调用且传入正确的 CancellationReason。

**Validates: Requirements 1.2**

### Property 3: checkCancellation 与 token 状态一致

*For any* CancellableTask 实例，checkCancellation 抛出异常当且仅当关联的 CancellationToken 已被取消。

**Validates: Requirements 1.4**

### Property 4: CompositeTask 取消级联

*For any* CompositeTask 及其子任务集合，取消父任务的 CancellationToken 后，所有通过 createChildToken 创建的子令牌均处于已取消状态。

**Validates: Requirements 2.3**

### Property 5: TaskHierarchy 注册/注销往返一致性

*For any* 任务层级结构，注册一组父子关系后再逐一注销所有任务，TaskHierarchy 应恢复到空状态（无残留关系）。

**Validates: Requirements 3.1, 3.2**

### Property 6: TaskHierarchy getAllDescendants 完整性

*For any* 树形任务层级，getAllDescendants 返回的集合应包含且仅包含从指定节点可达的所有后代节点。

**Validates: Requirements 3.3**

### Property 7: TaskHierarchy getAncestors 有序性

*For any* 任务层级中的节点，getAncestors 返回的列表应从直接父级开始到根节点结束，且列表长度等于该节点的深度。

**Validates: Requirements 3.4**

### Property 8: CascadingCanceller 自底向上取消顺序

*For any* 任务层级，CascadingCanceller 执行级联取消时，每个节点的取消时间戳应晚于其所有后代节点的取消时间戳。

**Validates: Requirements 4.1**

### Property 9: CleanupManager 逆序执行

*For any* 按顺序注册的 N 个清理回调，cleanup 执行时回调的调用顺序应与注册顺序完全相反。

**Validates: Requirements 5.1, 5.2**

### Property 10: ResourceGuard 自动清理

*For any* Closeable 资源和关联的 ResourceGuard，当 CleanupManager 执行该任务的清理时，资源的 close 方法必定被调用。

**Validates: Requirements 6.1, 6.4**

### Property 11: 批量取消完整性

*For any* 任务 ID 列表，cancelTasks 执行后，列表中所有存在的任务均应处于已取消状态。

**Validates: Requirements 7.3**

### Property 12: 按 Agent 取消完整性

*For any* agentId，cancelAgentTasks 执行后，该 Agent 关联的所有任务均应处于已取消状态。

**Validates: Requirements 7.4**

### Property 13: 取消事件发布一致性

*For any* 成功的取消操作，EventBus 应发布 CancellationRequestedEvent 和 TaskCancelledEvent，且两个事件的 taskId 一致。

**Validates: Requirements 9.1, 9.2**

### Property 14: AgentLoop 取消检查点

*For any* 已取消的 CancellationToken，AgentLoop 在下一次 LLM 调用或工具调用前应中断执行。

**Validates: Requirements 10.1, 10.2**

### Property 15: ResponseParser 往返一致性

*For any* 有效的 ParsedResponse 对象，先通过 ResponseParserPrinter 格式化为文本再通过 ResponseParser 解析，应产生等价的对象。

**Validates: Requirements 12.5**

### Property 16: ResponseParser 降级安全

*For any* 格式异常的 LLM 响应文本，ResponseParser 应返回 Degraded 类型结果（包含原始文本）而非抛出异常。

**Validates: Requirements 12.3**

### Property 17: AgentConfig 防御性校验

*For any* 非法配置参数（负数、空字符串、超范围值），AgentConfig 构造应抛出 IllegalArgumentException。

**Validates: Requirements 13.2**

### Property 18: AgentSpec YAML 往返一致性

*For any* 有效的 AgentSpec 对象，先通过 AgentSpecPrinter 打印为 YAML 再通过 AgentSpecLoader 解析，应产生等价的 AgentSpec。

**Validates: Requirements 14.5**

### Property 19: AgentSpecLoader 错误处理

*For any* 无效的 YAML/JSON 内容，AgentSpecLoader 应返回 Result.failure 且包含描述性错误信息。

**Validates: Requirements 14.3**

### Property 20: ToolPolicy 过滤正确性

*For any* ToolPolicy（含 allowedTools 和 deniedTools）和工具注册表，AgentFactory 过滤后的工具集应等于 (allowedTools ∩ 全部工具) - deniedTools。当 allowedTools 为空时，应等于 全部工具 - deniedTools。

**Validates: Requirements 15.2, 15.3, 15.4**

### Property 21: ContextInjectorHook 注入条件

*For any* 工作目录，ContextInjectorHook 注入 AGENTS.md 内容当且仅当该目录或其祖先目录中存在 AGENTS.md 文件。

**Validates: Requirements 17.1, 17.2**

### Property 22: RulesInjectorHook glob 匹配

*For any* 文件路径和规则文件集合，RulesInjectorHook 注入的规则内容应恰好是 glob 模式匹配该文件路径的所有规则文件的内容。

**Validates: Requirements 18.1, 18.2, 18.4**

### Property 23: 流式输出 chunk 映射

*For any* LLM 流式响应的 CompletionChunk 序列，AgentLoop 应将每个 chunk 转换为对应的 AgentChunk 并按原始顺序发射。

**Validates: Requirements 11.2**

### Property 24: ModelSelectionStrategy 映射一致性

*For any* 已注册的 TaskType → Model 映射，select 方法应返回对应的模型标识。

**Validates: Requirements 27.1**

### Property 25: GroupManager 成员管理

*For any* 群组和 Agent，join 后该 Agent 应出现在群组成员列表中，leave 后应从成员列表中移除。

**Validates: Requirements 25.3, 25.4**

### Property 26: SessionManager fork 独立性

*For any* 会话，fork 创建的副本应包含原会话的完整状态，且对副本的修改不影响原会话。

**Validates: Requirements 29.2**

## 错误处理

### 取消传播错误处理

| 场景 | 处理策略 |
|------|---------|
| 单个子任务取消失败 | CascadingCanceller 记录错误日志，继续取消其余任务 |
| 清理回调抛出异常 | CleanupManager 记录错误日志，继续执行剩余回调 |
| 超时取消失败 | TimeoutManager 记录错误，发布 CancellationFailedEvent |
| 优雅取消超时 | 自动升级为强制取消 |
| CancellationToken 重复取消 | 幂等操作，第二次调用无效果 |

### Agent 模块错误处理

| 场景 | 处理策略 |
|------|---------|
| AgentSpec YAML/JSON 解析失败 | 返回 Result.failure 包含描述性错误信息 |
| ResponseParser 格式异常 | 返回 Degraded 类型，包含原始文本 |
| AgentConfig 参数非法 | 构造时抛出 IllegalArgumentException |
| ContextInjectorHook 文件读取失败 | 记录警告日志，返回 HookResult.Continue |
| RulesInjectorHook glob 匹配异常 | 记录警告日志，跳过该规则文件 |
| 流式执行中 LLM 连接断开 | 关闭 Flow，返回已收集的部分结果 |

### 技能系统错误处理

| 场景 | 处理策略 |
|------|---------|
| LSP 服务器未启动 | 返回 ToolResult.Error 包含描述性信息 |
| LSP 连接超时 | 返回 ToolResult.Error，建议重试 |
| ast-grep CLI 不可用 | 返回 ToolResult.Error 包含安装指引 |
| ast-grep 模式语法错误 | 返回 ToolResult.Error 包含语法错误详情 |
| tmux 未安装 | 返回 ToolResult.Error 包含安装指引 |
| 会话工具查询不存在的 sessionId | 返回 ToolResult.Error 包含 "Session not found" |

### 分布式通信错误处理

| 场景 | 处理策略 |
|------|---------|
| 消息发送目标不可达 | AgentMessenger 返回发送失败，触发重试 |
| 请求-响应超时 | 返回超时异常，调用方决定重试策略 |
| 主节点选举冲突 | 使用 term 号解决冲突，高 term 优先 |
| 任务分发无可用节点 | TaskDispatcher 返回失败，等待节点恢复 |
| 进度聚合检测到阻塞 | ProgressAggregator 标记阻塞任务，通知 MasterPlanner |

## 测试策略

### 测试框架

- **单元测试**: Kotest FunSpec + 中文测试名
- **属性测试**: Kotest Property-Based Testing（`io.kotest.property`）
- **Mock**: MockK
- **断言**: Kotest Assertions

### 属性测试配置

- 每个属性测试最少运行 100 次迭代
- 使用 Kotest 的 `Arb` 生成器生成随机输入
- 每个属性测试必须引用设计文档中的属性编号
- 标签格式: `// Feature: everflow-phase2-advanced, Property N: 属性标题`

### 测试分层

| 层级 | 范围 | 工具 |
|------|------|------|
| 属性测试 | 核心数据结构和算法的通用属性 | Kotest Property |
| 单元测试 | 具体示例、边界条件、错误处理 | Kotest FunSpec |
| 集成测试 | 组件间交互、事件发布 | Kotest FunSpec + MockK |

### 属性测试重点

| 属性 | 测试重点 | 生成器 |
|------|---------|--------|
| Property 5: TaskHierarchy 往返 | 随机树结构的注册/注销 | Arb.string() 生成 taskId |
| Property 6: getAllDescendants | 随机树的后代完整性 | 随机树生成器 |
| Property 9: CleanupManager 逆序 | 随机回调序列的执行顺序 | Arb.list(Arb.int()) |
| Property 15: ResponseParser 往返 | 随机 ParsedResponse 的序列化/反序列化 | 自定义 ParsedResponse 生成器 |
| Property 18: AgentSpec YAML 往返 | 随机 AgentSpec 的 YAML 序列化/反序列化 | 自定义 AgentSpec 生成器 |
| Property 20: ToolPolicy 过滤 | 随机工具集和策略的过滤结果 | Arb.set(Arb.string()) |

### 单元测试重点

- CancellableTask: 成功执行、取消执行、异常执行的具体场景
- TimeoutManager: 超时触发取消的具体时间场景
- AgentSpecLoader: 具体的 YAML/JSON 文件解析示例
- 会话事件: 具体的会话生命周期事件发布验证
- LSP/AST-Grep/Tmux: 外部依赖的 Mock 测试
