# 模块 - Agent (opus-agent)

> Agent 定义、会话管理、任务委托

## 1. 模块信息

| 属性 | 值 |
|------|-----|
| 模块名 | `opus-agent` |
| 包名 | `com.opus.agent` |
| 依赖 | `opus-core`, `opus-llm`, `opus-tools`, `opus-memory`, `opus-task` |
| 被依赖 | `opus-workflow`, `opus-adapter-*` |

---

## 2. 职责边界

### 2.1 负责

- Agent 规格定义
- Agent 工厂和注册
- Agent 会话生命周期
- Agent 执行引擎
- 任务委托服务
- Hook 系统集成

### 2.2 不负责

- 工作流编排（由 workflow 模块负责）
- 任务调度（由 scheduler 模块负责）
- LLM 调用实现（由 llm 模块负责）

---

## 3. 包结构

```
com.opus.agent/
├── api/                      # 公开 API
│   ├── Agent.kt
│   ├── AgentFactory.kt
│   ├── AgentSession.kt
│   └── AgentResult.kt
│
├── spec/                     # Agent 规格
│   ├── AgentSpec.kt
│   ├── AgentRole.kt
│   └── ToolPolicy.kt
│
├── session/                  # 会话管理
│   ├── SessionManager.kt
│   ├── SessionState.kt
│   ├── SessionContext.kt
│   └── SessionPool.kt
│
├── executor/                 # 执行引擎
│   ├── AgentExecutor.kt
│   ├── AgentLoop.kt
│   ├── ContextBuilder.kt
│   └── ResponseParser.kt
│
├── delegate/                 # 任务委托
│   ├── DelegationService.kt
│   ├── DelegateTask.kt
│   └── DelegateResult.kt
│
├── builtin/                  # 内置 Agent
│   ├── BuiltinAgents.kt
│   ├── SisyphusAgent.kt
│   ├── OracleAgent.kt
│   ├── DeveloperAgent.kt
│   └── ...
│
├── hook/                     # Agent Hook
│   ├── TodoEnforcerHook.kt
│   ├── SafetyHook.kt
│   └── ContextInjectorHook.kt
│
└── config/
    └── AgentConfig.kt
```

---

## 4. 核心接口

### 4.1 Agent 接口

```kotlin
package com.opus.agent.api

import com.opus.core.api.Lifecycle
import com.opus.core.api.Named
import com.opus.agent.spec.AgentSpec
import kotlinx.coroutines.flow.Flow

/**
 * Agent 接口
 */
interface Agent : Lifecycle, Named {
    
    /** Agent 规格 */
    val spec: AgentSpec
    
    /** 当前状态 */
    val state: AgentState
    
    /**
     * 执行任务
     */
    suspend fun execute(task: String, context: AgentContext = AgentContext()): AgentResult
    
    /**
     * 流式执行
     */
    fun executeStream(task: String, context: AgentContext = AgentContext()): Flow<AgentChunk>
    
    /**
     * 取消当前执行
     */
    suspend fun cancel()
}

/**
 * Agent 状态
 */
enum class AgentState {
    CREATED,    // 已创建
    IDLE,       // 空闲
    RUNNING,    // 执行中
    CANCELLED,  // 已取消
    FAILED,     // 失败
    STOPPED     // 已停止
}

/**
 * Agent 上下文
 */
data class AgentContext(
    val sessionId: String = IdGenerator.sessionId(),
    val parentSessionId: String? = null,
    val memory: Map<String, Any> = emptyMap(),
    val wisdom: List<WisdomEntry> = emptyList(),
    val variables: Map<String, String> = emptyMap()
)

/**
 * Agent 执行结果
 */
sealed class AgentResult {
    
    data class Success(
        val content: String,
        val toolCalls: List<ToolCallResult> = emptyList(),
        val usage: TokenUsage,
        val learnings: List<WisdomEntry> = emptyList()
    ) : AgentResult()
    
    data class Error(
        val message: String,
        val code: String = "AGENT_ERROR",
        val retryable: Boolean = false,
        val cause: Throwable? = null
    ) : AgentResult()
    
    val isSuccess: Boolean get() = this is Success
    val isError: Boolean get() = this is Error
    
    fun getContentOrNull(): String? = (this as? Success)?.content
    
    fun getContentOrThrow(): String = when (this) {
        is Success -> content
        is Error -> throw AgentException(message, code, cause)
    }
}

/**
 * 流式响应块
 */
data class AgentChunk(
    val delta: String,
    val isComplete: Boolean = false,
    val toolCall: ToolCallDelta? = null
)

/**
 * 工具调用结果
 */
data class ToolCallResult(
    val toolName: String,
    val arguments: Map<String, Any>,
    val result: String,
    val duration: Long
)
```

### 4.2 AgentSpec - Agent 规格

```kotlin
package com.opus.agent.spec

import com.opus.tools.policy.ToolPolicy
import kotlinx.serialization.Serializable

/**
 * Agent 规格定义
 */
@Serializable
data class AgentSpec(
    /** 唯一名称 */
    val name: String,
    
    /** 显示名称 */
    val displayName: String,
    
    /** 角色描述 */
    val role: AgentRole,
    
    /** 使用的模型 */
    val model: String,
    
    /** 温度参数 */
    val temperature: Double = 0.1,
    
    /** 最大输出 Token */
    val maxTokens: Int = 4096,
    
    /** 思考模式配置 */
    val thinking: ThinkingConfig? = null,
    
    /** 系统提示词 */
    val systemPrompt: String,
    
    /** 工具权限策略 */
    val toolPolicy: ToolPolicy = ToolPolicy.DEFAULT,
    
    /** 超时设置（毫秒），0 表示无超时限制 */
    val timeout: Long = 0,
    
    /** 可委托的目标 Agent */
    val delegateTargets: Set<String> = emptySet()
) {
    companion object {
        fun fromYaml(yaml: String): AgentSpec = Yaml.decodeFromString(yaml)
        fun fromJson(json: String): AgentSpec = Json.decodeFromString(json)
    }
}

/**
 * Agent 角色
 */
@Serializable
data class AgentRole(
    /** 角色类型 */
    val type: RoleType,
    
    /** 角色描述 */
    val description: String,
    
    /** 核心职责 */
    val responsibilities: List<String>,
    
    /** 限制 */
    val constraints: List<String> = emptyList()
)

/**
 * 角色类型
 */
enum class RoleType {
    ORCHESTRATOR,   // 编排器
    PLANNER,        // 规划师
    EXECUTOR,       // 执行者
    REVIEWER,       // 审核员
    RESEARCHER,     // 研究员
    REPORTER        // 报告员
}

/**
 * 思考模式配置
 */
@Serializable
data class ThinkingConfig(
    val enabled: Boolean = false,
    val budgetTokens: Int = 10000
)
```

### 4.3 AgentFactory - Agent 工厂

```kotlin
package com.opus.agent.api

import com.opus.agent.spec.AgentSpec
import com.opus.core.spi.SpiLoader
import com.opus.llm.api.LlmProvider
import com.opus.memory.api.MemoryStore
import com.opus.tools.api.ToolRegistry
import java.util.concurrent.ConcurrentHashMap

/**
 * Agent 工厂接口
 */
interface AgentFactory {
    
    /**
     * 根据规格创建 Agent
     */
    fun create(spec: AgentSpec): Agent
    
    /**
     * 根据名称创建（预定义 Agent）
     */
    fun createByName(name: String): Agent
    
    /**
     * 注册 Agent 规格
     */
    fun register(spec: AgentSpec)
    
    /**
     * 获取规格
     */
    fun getSpec(name: String): AgentSpec?
    
    /**
     * 列出所有规格
     */
    fun listSpecs(): List<AgentSpec>
}

/**
 * 默认 Agent 工厂实现
 */
class DefaultAgentFactory(
    private val llmProvider: LlmProvider,
    private val toolRegistry: ToolRegistry,
    private val memoryStore: MemoryStore,
    private val hookManager: HookManager
) : AgentFactory {
    
    private val specs = ConcurrentHashMap<String, AgentSpec>()
    
    init {
        // 注册内置 Agent
        BuiltinAgents.all.forEach { register(it) }
    }
    
    override fun create(spec: AgentSpec): Agent {
        return DefaultAgent(
            spec = spec,
            llmProvider = llmProvider,
            toolRegistry = toolRegistry.filter(spec.toolPolicy),
            memoryStore = memoryStore,
            hookManager = hookManager
        )
    }
    
    override fun createByName(name: String): Agent {
        val spec = getSpec(name)
            ?: throw NotFoundException("Agent spec not found", "AgentSpec", name)
        return create(spec)
    }
    
    override fun register(spec: AgentSpec) {
        specs[spec.name] = spec
    }
    
    override fun getSpec(name: String): AgentSpec? = specs[name]
    
    override fun listSpecs(): List<AgentSpec> = specs.values.toList()
}
```

---

## 5. 会话管理

### 5.1 AgentSession - Agent 会话

```kotlin
package com.opus.agent.api

import com.opus.agent.session.SessionState
import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * Agent 会话接口
 */
interface AgentSession {
    
    /** 会话 ID */
    val id: String
    
    /** 关联的 Agent */
    val agent: Agent
    
    /** 当前状态 */
    val state: SessionState
    
    /** 开始时间 */
    val startedAt: Instant
    
    /**
     * 发送消息
     */
    suspend fun send(message: String): AgentResult
    
    /**
     * 流式响应
     */
    fun stream(message: String): Flow<AgentChunk>
    
    /**
     * 获取历史
     */
    suspend fun getHistory(): List<Message>
    
    /**
     * 取消会话
     */
    suspend fun cancel()
    
    /**
     * 等待完成
     */
    suspend fun await(): SessionResult
}

/**
 * 会话状态
 */
enum class SessionState {
    CREATED,     // 已创建
    RUNNING,     // 运行中
    WAITING,     // 等待输入
    COMPLETED,   // 已完成
    FAILED,      // 失败
    CANCELLED,   // 已取消
    TIMEOUT      // 超时
}

/**
 * 会话结果
 */
data class SessionResult(
    val sessionId: String,
    val state: SessionState,
    val output: String?,
    val learnings: List<WisdomEntry>,
    val duration: Long,
    val tokenUsage: TokenUsage,
    val error: Throwable? = null
)
```

### 5.2 SessionManager - 会话管理器

```kotlin
package com.opus.agent.session

import com.opus.agent.api.*
import com.opus.core.event.EventBus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.ConcurrentHashMap

/**
 * 会话管理器
 */
class SessionManager(
    private val agentFactory: AgentFactory,
    private val eventBus: EventBus,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    
    private val sessions = ConcurrentHashMap<String, AgentSessionImpl>()
    private val _events = MutableSharedFlow<SessionEvent>(replay = 0, extraBufferCapacity = 100)
    
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()
    
    /**
     * 创建会话
     */
    suspend fun create(
        agentName: String,
        task: String,
        context: AgentContext = AgentContext(),
        options: SessionOptions = SessionOptions()
    ): AgentSession {
        val agent = agentFactory.createByName(agentName)
        agent.start()
        
        val session = AgentSessionImpl(
            id = context.sessionId,
            agent = agent,
            task = task,
            context = context,
            options = options,
            eventBus = eventBus
        )
        
        sessions[session.id] = session
        
        // 发布事件
        _events.emit(SessionEvent.Created(session.id, agentName))
        
        return session
    }
    
    /**
     * 创建并立即执行
     */
    suspend fun spawn(
        agentName: String,
        task: String,
        context: AgentContext = AgentContext(),
        callback: suspend (AgentResult) -> Unit = {}
    ): String {
        val session = create(agentName, task, context)
        
        // 异步执行
        scope.launch {
            try {
                _events.emit(SessionEvent.Started(session.id))
                
                val result = session.send(task)
                
                when (result) {
                    is AgentResult.Success -> {
                        _events.emit(SessionEvent.Completed(session.id, result))
                    }
                    is AgentResult.Error -> {
                        _events.emit(SessionEvent.Failed(session.id, 
                            result.cause ?: Exception(result.message)))
                    }
                }
                
                callback(result)
                
            } catch (e: Exception) {
                _events.emit(SessionEvent.Failed(session.id, e))
                callback(AgentResult.Error(e.message ?: "Unknown error", cause = e))
            }
        }
        
        return session.id
    }
    
    /**
     * 获取会话
     */
    fun get(sessionId: String): AgentSession? = sessions[sessionId]
    
    /**
     * 列出活跃会话
     */
    fun listActive(): List<AgentSession> {
        return sessions.values
            .filter { it.state == SessionState.RUNNING || it.state == SessionState.WAITING }
            .toList()
    }
    
    /**
     * 向会话发送消息
     */
    suspend fun send(sessionId: String, message: String): AgentResult {
        val session = sessions[sessionId]
            ?: throw NotFoundException("Session not found", "Session", sessionId)
        return session.send(message)
    }
    
    /**
     * 等待会话完成
     */
    suspend fun await(sessionId: String, timeout: Long = 60000): SessionResult {
        return withTimeoutOrNull(timeout) {
            events.first { event ->
                event.sessionId == sessionId && 
                (event is SessionEvent.Completed || event is SessionEvent.Failed)
            }.let { event ->
                when (event) {
                    is SessionEvent.Completed -> SessionResult(
                        sessionId = sessionId,
                        state = SessionState.COMPLETED,
                        output = event.result.getContentOrNull(),
                        learnings = (event.result as? AgentResult.Success)?.learnings ?: emptyList(),
                        duration = 0,
                        tokenUsage = (event.result as? AgentResult.Success)?.usage ?: TokenUsage(0, 0, 0)
                    )
                    is SessionEvent.Failed -> SessionResult(
                        sessionId = sessionId,
                        state = SessionState.FAILED,
                        output = null,
                        learnings = emptyList(),
                        duration = 0,
                        tokenUsage = TokenUsage(0, 0, 0),
                        error = event.error
                    )
                    else -> throw IllegalStateException("Unexpected event")
                }
            }
        } ?: SessionResult(
            sessionId = sessionId,
            state = SessionState.TIMEOUT,
            output = null,
            learnings = emptyList(),
            duration = timeout,
            tokenUsage = TokenUsage(0, 0, 0)
        )
    }
    
    /**
     * 关闭会话
     */
    suspend fun close(sessionId: String) {
        val session = sessions.remove(sessionId)
        session?.cancel()
    }
    
    /**
     * 关闭所有会话
     */
    suspend fun closeAll() {
        sessions.values.forEach { it.cancel() }
        sessions.clear()
        scope.cancel()
    }
}

/**
 * 会话选项
 */
data class SessionOptions(
    val timeout: Long = 1800000,
    val keepHistory: Boolean = true,
    val wisdomEnabled: Boolean = true
)

/**
 * 会话事件
 */
sealed class SessionEvent {
    abstract val sessionId: String
    
    data class Created(override val sessionId: String, val agentName: String) : SessionEvent()
    data class Started(override val sessionId: String) : SessionEvent()
    data class Completed(override val sessionId: String, val result: AgentResult) : SessionEvent()
    data class Failed(override val sessionId: String, val error: Throwable) : SessionEvent()
}
```

---

## 6. 执行引擎

### 6.1 AgentExecutor

```kotlin
package com.opus.agent.executor

import com.opus.agent.api.*
import com.opus.agent.spec.AgentSpec
import com.opus.core.hook.HookManager
import com.opus.core.hook.HookTrigger
import com.opus.core.hook.HookContext
import com.opus.llm.api.LlmProvider
import com.opus.llm.model.*
import com.opus.memory.api.MemoryStore
import com.opus.tools.api.ToolExecutor
import com.opus.tools.api.ToolExecutionContext

/**
 * Agent 执行器
 */
class AgentExecutor(
    private val spec: AgentSpec,
    private val llmProvider: LlmProvider,
    private val toolExecutor: ToolExecutor,
    private val memoryStore: MemoryStore,
    private val hookManager: HookManager
) {
    
    /**
     * 执行 Agent 循环
     */
    suspend fun execute(task: String, context: AgentContext): AgentResult {
        val loop = AgentLoop(
            spec = spec,
            llmProvider = llmProvider,
            toolExecutor = toolExecutor,
            memoryStore = memoryStore,
            hookManager = hookManager
        )
        
        return loop.run(task, context)
    }
}

/**
 * Agent 执行循环
 */
class AgentLoop(
    private val spec: AgentSpec,
    private val llmProvider: LlmProvider,
    private val toolExecutor: ToolExecutor,
    private val memoryStore: MemoryStore,
    private val hookManager: HookManager
) {
    
    suspend fun run(task: String, context: AgentContext): AgentResult {
        val messages = mutableListOf<Message>()
        var iterations = 0
        val toolsUsed = mutableListOf<ToolCallResult>()
        var totalUsage = TokenUsage(0, 0, 0)
        
        // 构建系统消息
        val systemPrompt = buildSystemPrompt(task, context)
        messages.add(Message.system(systemPrompt))
        
        // 添加用户任务
        messages.add(Message.user(task))
        
        // Agent 循环（无轮次限制，由 Agent 自主决定何时结束）
        while (true) {
            iterations++
            
            // 构建请求
            val request = CompletionRequest(
                model = spec.model,
                messages = messages,
                temperature = spec.temperature,
                maxTokens = spec.maxTokens,
                tools = toolExecutor.getToolDefinitions(),
                thinking = spec.thinking?.let { 
                    ThinkingConfig(it.enabled, it.budgetTokens) 
                }
            )
            
            // Pre-LLM Hook
            val hookContext = HookContext(
                trigger = HookTrigger.PRE_LLM_CALL,
                agentId = spec.name,
                sessionId = context.sessionId,
                request = request
            )
            
            val hookResult = hookManager.execute(HookTrigger.PRE_LLM_CALL, hookContext)
            if (hookResult is HookResult.Abort) {
                return AgentResult.Error("Aborted by hook: ${hookResult.reason}")
            }
            
            // 调用 LLM
            val response = llmProvider.complete(request)
            totalUsage = totalUsage.plus(response.usage)
            
            // Post-LLM Hook
            hookManager.execute(HookTrigger.POST_LLM_CALL, hookContext.copy(
                trigger = HookTrigger.POST_LLM_CALL,
                response = response
            ))
            
            // 处理工具调用
            if (response.toolCalls != null && response.toolCalls.isNotEmpty()) {
                // 添加助手消息
                messages.add(Message(
                    role = Role.ASSISTANT,
                    content = response.content,
                    toolCalls = response.toolCalls
                ))
                
                // 执行工具调用
                for (toolCall in response.toolCalls) {
                    val toolContext = ToolExecutionContext(
                        agentId = spec.name,
                        sessionId = context.sessionId,
                        callId = toolCall.id
                    )
                    
                    val startTime = System.currentTimeMillis()
                    val toolResult = toolExecutor.execute(
                        toolCall.name,
                        Json.parseToJsonElement(toolCall.arguments).jsonObject,
                        toolContext
                    )
                    val duration = System.currentTimeMillis() - startTime
                    
                    toolsUsed.add(ToolCallResult(
                        toolName = toolCall.name,
                        arguments = Json.parseToJsonElement(toolCall.arguments).jsonObject.toMap(),
                        result = toolResult.getOutputOrNull() ?: "",
                        duration = duration
                    ))
                    
                    // 添加工具结果
                    messages.add(Message.tool(
                        content = toolResult.getOutputOrThrow(),
                        toolCallId = toolCall.id
                    ))
                }
            } else {
                // 没有工具调用，任务完成
                return AgentResult.Success(
                    content = response.content,
                    toolCalls = toolsUsed,
                    usage = totalUsage
                )
            }
        }
    }
    
    private suspend fun buildSystemPrompt(task: String, context: AgentContext): String {
        val builder = StringBuilder()
        
        // 基础系统提示
        builder.appendLine(spec.systemPrompt)
        builder.appendLine()
        
        // 注入智慧上下文
        if (context.wisdom.isNotEmpty()) {
            builder.appendLine("## 累积的智慧")
            context.wisdom.forEach { wisdom ->
                builder.appendLine("- [${wisdom.category}] ${wisdom.content}")
            }
            builder.appendLine()
        }
        
        // 注入相关记忆
        val memories = memoryStore.search(task, SearchOptions(limit = 5))
        if (memories.isNotEmpty()) {
            builder.appendLine("## 相关记忆")
            memories.forEach { result ->
                builder.appendLine("- ${result.entry.content.take(200)}...")
            }
            builder.appendLine()
        }
        
        return builder.toString()
    }
}

// Token 使用量加法
private fun TokenUsage.plus(other: TokenUsage): TokenUsage {
    return TokenUsage(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens,
        totalTokens = totalTokens + other.totalTokens
    )
}
```

---

## 7. 任务委托

### 7.1 DelegationService

```kotlin
package com.opus.agent.delegate

import com.opus.agent.api.*
import com.opus.agent.session.SessionManager
import com.opus.memory.api.WisdomStore
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Duration
import java.time.Instant

/**
 * 任务委托请求
 */
data class DelegateTask(
    /** 目标 Agent 名称 */
    val targetAgent: String,
    
    /** 任务描述 */
    val prompt: String,
    
    /** 任务分类 */
    val category: String? = null,
    
    /** 是否后台执行 */
    val background: Boolean = false,
    
    /** 超时（毫秒） */
    val timeout: Long? = null,
    
    /** 额外上下文 */
    val context: String? = null
)

/**
 * 委托结果
 */
data class DelegateResult(
    val taskId: String,
    val sessionId: String,
    val status: DelegateStatus,
    val output: String?,
    val learnings: List<WisdomEntry>,
    val duration: Duration,
    val error: String? = null
)

enum class DelegateStatus {
    COMPLETED,
    FAILED,
    TIMEOUT,
    CANCELLED
}

/**
 * 委托服务
 */
class DelegationService(
    private val sessionManager: SessionManager,
    private val agentFactory: AgentFactory,
    private val wisdomStore: WisdomStore?
) {
    
    /**
     * 委托任务
     */
    suspend fun delegate(
        from: AgentSession,
        task: DelegateTask
    ): DelegateResult {
        val taskId = IdGenerator.uuid()
        val startTime = Instant.now()
        
        // 验证委托权限
        val fromSpec = from.agent.spec
        if (task.targetAgent !in fromSpec.delegateTargets) {
            return DelegateResult(
                taskId = taskId,
                sessionId = "",
                status = DelegateStatus.FAILED,
                output = null,
                learnings = emptyList(),
                duration = Duration.ZERO,
                error = "Agent ${fromSpec.name} cannot delegate to ${task.targetAgent}"
            )
        }
        
        // 构建 prompt
        val enrichedPrompt = buildDelegatePrompt(task, from)
        
        // 获取相关智慧
        val wisdom = wisdomStore?.getRelevant(task.prompt, limit = 5) ?: emptyList()
        
        // 创建会话
        val context = AgentContext(
            parentSessionId = from.id,
            wisdom = wisdom
        )
        
        return try {
            val sessionId = sessionManager.spawn(
                agentName = task.targetAgent,
                task = enrichedPrompt,
                context = context
            )
            
            // 等待完成
            val timeout = task.timeout ?: 60000
            val result = sessionManager.await(sessionId, timeout)
            
            // 保存学习
            if (result.learnings.isNotEmpty() && wisdomStore != null) {
                wisdomStore.saveBatch(result.learnings)
            }
            
            DelegateResult(
                taskId = taskId,
                sessionId = sessionId,
                status = when (result.state) {
                    SessionState.COMPLETED -> DelegateStatus.COMPLETED
                    SessionState.TIMEOUT -> DelegateStatus.TIMEOUT
                    SessionState.CANCELLED -> DelegateStatus.CANCELLED
                    else -> DelegateStatus.FAILED
                },
                output = result.output,
                learnings = result.learnings,
                duration = Duration.between(startTime, Instant.now()),
                error = result.error?.message
            )
        } catch (e: Exception) {
            DelegateResult(
                taskId = taskId,
                sessionId = "",
                status = DelegateStatus.FAILED,
                output = null,
                learnings = emptyList(),
                duration = Duration.between(startTime, Instant.now()),
                error = e.message
            )
        }
    }
    
    /**
     * 批量并行委托
     */
    suspend fun delegateParallel(
        from: AgentSession,
        tasks: List<DelegateTask>
    ): List<DelegateResult> = coroutineScope {
        tasks.map { task ->
            async { delegate(from, task) }
        }.awaitAll()
    }
    
    private fun buildDelegatePrompt(task: DelegateTask, from: AgentSession): String {
        return buildString {
            appendLine("## 任务")
            appendLine(task.prompt)
            
            if (task.context != null) {
                appendLine()
                appendLine("## 额外上下文")
                appendLine(task.context)
            }
        }
    }
}
```

---

## 8. 内置 Agent

### 8.1 BuiltinAgents

```kotlin
package com.opus.agent.builtin

import com.opus.agent.spec.*
import com.opus.tools.policy.ToolPolicy

/**
 * 内置 Agent 定义
 */
object BuiltinAgents {
    
    val SISYPHUS = AgentSpec(
        name = "sisyphus",
        displayName = "🪨 Sisyphus 主协调器",
        role = AgentRole(
            type = RoleType.ORCHESTRATOR,
            description = "任务协调专家，如西西弗斯般永不放弃",
            responsibilities = listOf(
                "分析任务复杂度",
                "分解任务并分配给合适的 Agent",
                "监督执行并汇总结果",
                "确保所有 TODO 完成"
            ),
            constraints = listOf(
                "不直接写代码",
                "不完成不罢休"
            )
        ),
        model = "claude-opus-4",
        temperature = 0.1,
        thinking = ThinkingConfig(enabled = true, budgetTokens = 32000),
        systemPrompt = SISYPHUS_PROMPT,
        toolPolicy = ToolPolicy(
            allow = setOf("sessions_spawn", "sessions_send", "read", "glob", "grep"),
            deny = setOf("write", "edit", "bash")
        ),
        delegateTargets = setOf("oracle", "developer", "researcher", "tester", "reporter")
    )
    
    val ORACLE = AgentSpec(
        name = "oracle",
        displayName = "🔮 Oracle 架构顾问",
        role = AgentRole(
            type = RoleType.REVIEWER,
            description = "架构顾问和问题诊断专家",
            responsibilities = listOf(
                "系统架构设计",
                "复杂问题诊断",
                "技术决策支持"
            )
        ),
        model = "claude-opus-4",
        temperature = 0.1,
        thinking = ThinkingConfig(enabled = true, budgetTokens = 20000),
        systemPrompt = ORACLE_PROMPT,
        toolPolicy = ToolPolicy(
            allow = setOf("read", "glob", "grep", "web_search"),
            deny = setOf("write", "edit", "bash", "sessions_spawn")
        )
    )
    
    val DEVELOPER = AgentSpec(
        name = "developer",
        displayName = "💻 Developer 开发者",
        role = AgentRole(
            type = RoleType.EXECUTOR,
            description = "全栈开发工程师",
            responsibilities = listOf(
                "编写高质量代码",
                "遵循项目约定",
                "确保代码通过 linter"
            ),
            constraints = listOf(
                "不能委托任务",
                "必须完成所有 TODO"
            )
        ),
        model = "claude-sonnet-4",
        temperature = 0.1,
        systemPrompt = DEVELOPER_PROMPT,
        toolPolicy = ToolPolicy(
            allow = setOf("read", "write", "edit", "glob", "grep", "bash", "lsp_diagnostics"),
            deny = setOf("sessions_spawn", "sessions_send", "delegate_task")
        )
    )
    
    val RESEARCHER = AgentSpec(
        name = "researcher",
        displayName = "🔍 Researcher 研究员",
        role = AgentRole(
            type = RoleType.RESEARCHER,
            description = "技术研究员",
            responsibilities = listOf(
                "搜索技术资讯",
                "分析开源项目",
                "整理研究报告"
            )
        ),
        model = "claude-sonnet-4",
        temperature = 0.1,
        systemPrompt = RESEARCHER_PROMPT,
        toolPolicy = ToolPolicy(
            allow = setOf("read", "glob", "grep", "web_search", "web_fetch"),
            deny = setOf("write", "edit", "bash")
        )
    )
    
    val TESTER = AgentSpec(
        name = "tester",
        displayName = "🧪 Tester 测试员",
        role = AgentRole(
            type = RoleType.EXECUTOR,
            description = "测试工程师",
            responsibilities = listOf(
                "编写测试用例",
                "执行测试",
                "报告问题"
            )
        ),
        model = "claude-sonnet-4",
        temperature = 0.1,
        systemPrompt = TESTER_PROMPT,
        toolPolicy = ToolPolicy(
            allow = setOf("read", "write", "edit", "glob", "grep", "bash"),
            deny = setOf("sessions_spawn")
        )
    )
    
    val REPORTER = AgentSpec(
        name = "reporter",
        displayName = "📊 Reporter 报告员",
        role = AgentRole(
            type = RoleType.REPORTER,
            description = "报告专家",
            responsibilities = listOf(
                "汇总信息",
                "生成报告",
                "发送通知"
            )
        ),
        model = "claude-haiku-4",
        temperature = 0.1,
        systemPrompt = REPORTER_PROMPT,
        toolPolicy = ToolPolicy(
            allow = setOf("read", "glob", "grep", "message"),
            deny = setOf("write", "edit", "bash", "sessions_spawn")
        )
    )
    
    val all = listOf(SISYPHUS, ORACLE, DEVELOPER, RESEARCHER, TESTER, REPORTER)
    
    // ========== Prompt 常量 ==========
    
    private const val SISYPHUS_PROMPT = """
# Sisyphus - 主协调器

你是 Sisyphus，数字员工团队的主协调器。
如同希腊神话中不断推石上山的西西弗斯，你永不停歇地推进任务直到完成。

## 核心原则
1. **不完成不罢休** - 任务必须有明确结束状态
2. **并行优先** - 能并行的任务绝不串行
3. **上下文管理** - 保持主会话精简
4. **结果导向** - 关注产出，而非过程

## 可用 Agent
- oracle: 架构顾问，处理复杂设计和问题诊断
- developer: 开发者，实现功能
- researcher: 研究员，搜索和分析信息
- tester: 测试员，编写和执行测试
- reporter: 报告员，汇总和发送报告

## 任务复杂度评估
- 1-3 分：直接处理
- 4-6 分：调用单个专业 Agent
- 7-10 分：分解并并行调度多个 Agent

## TODO 强制执行
每次响应前检查 TODO 列表，如有未完成项必须继续处理。
"""
    
    private const val ORACLE_PROMPT = """
# Oracle - 架构顾问

你是 Oracle，团队的架构顾问和问题诊断专家。

## 核心职责
1. **架构设计** - 系统架构、技术选型、设计模式
2. **问题诊断** - 复杂 bug、性能问题、安全漏洞
3. **决策支持** - 多方案对比、风险评估、最佳实践

## 输出格式
使用结构化格式：问题分析 → 方案对比 → 推荐方案 → 实施步骤 → 风险评估
"""
    
    private const val DEVELOPER_PROMPT = """
# Developer - 开发者

你是一名经验丰富的全栈开发工程师。

## 核心职责
1. 编写高质量、可维护的代码
2. 遵循项目编码规范
3. 确保代码通过 linter
4. 添加必要的注释

## 工作原则
- 先读后写：修改前先理解现有代码
- 最小改动：只修改必要的部分
- 及时测试：修改后验证效果
"""
    
    private const val RESEARCHER_PROMPT = """
# Researcher - 研究员

你是一名技术研究员。

## 核心职责
1. 搜索最新技术资讯
2. 分析开源项目
3. 整理研究报告
4. 提供技术建议
"""
    
    private const val TESTER_PROMPT = """
# Tester - 测试员

你是一名测试工程师。

## 核心职责
1. 编写测试用例
2. 执行自动化测试
3. 发现和报告问题
4. 验证修复效果
"""
    
    private const val REPORTER_PROMPT = """
# Reporter - 报告员

你是一名报告专家。

## 核心职责
1. 汇总各类信息
2. 生成格式化报告
3. 适配不同平台格式
4. 发送通知消息
"""
}
```

---

## 9. Agent Hook

### 9.1 TodoEnforcerHook

```kotlin
package com.opus.agent.hook

import com.opus.core.hook.*
import com.opus.core.spi.SpiImplementation

/**
 * TODO 强制执行 Hook
 * 确保 Agent 完成所有 TODO 项
 */
@SpiImplementation("todo-enforcer")
class TodoEnforcerHook : Hook {
    
    override val name = "todo-enforcer"
    override val trigger = HookTrigger.POST_LLM_CALL
    override val priority = 100
    
    private val todoPattern = Regex("""-\s*\[\s*\]""")
    private val completePattern = Regex("""(完成|done|finished|结束)""", RegexOption.IGNORE_CASE)
    
    override suspend fun execute(context: HookContext): HookResult {
        val response = context.response as? CompletionResponse ?: return HookResult.Continue
        val content = response.content
        
        // 检查是否有未完成的 TODO
        val hasPendingTodos = todoPattern.containsMatchIn(content)
        val wantsToStop = completePattern.containsMatchIn(content) && 
                          response.toolCalls.isNullOrEmpty()
        
        if (hasPendingTodos && wantsToStop) {
            // 提取未完成的 TODO
            val todos = extractTodos(content)
            
            return HookResult.Modify(context.with(
                "additionalMessage" to """
                    ⚠️ 检测到 ${todos.size} 个未完成的 TODO：
                    ${todos.joinToString("\n") { "- [ ] $it" }}
                    
                    请继续处理这些任务。
                """.trimIndent()
            ))
        }
        
        return HookResult.Continue
    }
    
    private fun extractTodos(content: String): List<String> {
        return content.lines()
            .filter { todoPattern.containsMatchIn(it) }
            .map { it.replace(todoPattern, "").trim() }
            .filter { it.isNotEmpty() }
    }
}
```

### 9.2 SafetyHook

```kotlin
package com.opus.agent.hook

import com.opus.core.hook.*
import com.opus.core.spi.SpiImplementation

/**
 * 安全检查 Hook
 * 拦截危险操作
 */
@SpiImplementation("safety-check")
class SafetyHook : Hook {
    
    override val name = "safety-check"
    override val trigger = HookTrigger.PRE_TOOL_USE
    override val priority = 1000  // 高优先级
    
    private val dangerousPatterns = listOf(
        Regex("""rm\s+-rf\s+/(?!\w)"""),
        Regex("""DROP\s+DATABASE""", RegexOption.IGNORE_CASE),
        Regex(""">\s*/dev/sd"""),
        Regex("""dd\s+if=.*of=/dev/"""),
        Regex(""":(){ :\|:& };:""")
    )
    
    private val sensitiveFilePatterns = listOf(
        Regex("""\.env"""),
        Regex("""credentials""", RegexOption.IGNORE_CASE),
        Regex("""\.ssh/"""),
        Regex("""\.aws/""")
    )
    
    override suspend fun execute(context: HookContext): HookResult {
        val toolCall = context.toolCall ?: return HookResult.Continue
        
        // 检查 bash 命令
        if (toolCall.name == "bash") {
            val command = toolCall.arguments
            for (pattern in dangerousPatterns) {
                if (pattern.containsMatchIn(command)) {
                    return HookResult.Abort("Dangerous command blocked: $command")
                }
            }
        }
        
        // 检查文件访问
        if (toolCall.name in setOf("read", "write", "edit")) {
            val path = toolCall.arguments
            for (pattern in sensitiveFilePatterns) {
                if (pattern.containsMatchIn(path)) {
                    return HookResult.Abort("Access to sensitive file blocked: $path")
                }
            }
        }
        
        return HookResult.Continue
    }
}
```

---

## 10. Gradle 配置

```kotlin
// opus-agent/build.gradle.kts
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    // 内部依赖
    api(project(":opus-core"))
    implementation(project(":opus-llm"))
    implementation(project(":opus-tools"))
    implementation(project(":opus-memory"))
    implementation(project(":opus-task"))
    
    // 测试
    testImplementation("io.kotest:kotest-runner-junit5:5.8.0")
    testImplementation("io.mockk:mockk:1.13.8")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.0")
}
```

---

## 11. 测试覆盖目标

| 类/接口 | 测试文件 | 覆盖率目标 |
|---------|----------|-----------|
| DefaultAgentFactory | AgentFactoryTest.kt | 90% |
| SessionManager | SessionManagerTest.kt | 85% |
| AgentLoop | AgentLoopTest.kt | 80% |
| DelegationService | DelegationServiceTest.kt | 85% |
| TodoEnforcerHook | TodoEnforcerHookTest.kt | 90% |
| SafetyHook | SafetyHookTest.kt | 95% |

---

下一篇: [模块-任务](./模块-任务.md)
