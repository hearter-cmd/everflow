# Design Document: Everflow Phase 2 — Agent系统

## Overview

本设计文档覆盖 Everflow Phase 2 的 2 个新 Gradle 模块的核心接口、数据模型和基础实现。聚焦 P0 优先级：`everflow-task` 的完整任务状态机、管理器、依赖图、取消令牌，以及 `everflow-agent` 的 Agent 接口、工厂、会话管理、执行引擎、委托服务和内置 Agent。

### 模块依赖关系

```mermaid
graph TD
    A[everflow-core] --> F[everflow-task]
    A --> G[everflow-agent]
    B[everflow-llm] --> G
    C[everflow-tools] --> G
    E[everflow-memory] --> G
    F --> G
```

### 设计原则

- **DDD 架构**：每个模块对应一个限界上下文，包内按 api/model/impl 组织
- **框架无关**：主代码零框架依赖，纯 Kotlin + kotlinx 生态
- **接口驱动**：所有核心能力通过接口定义，实现可替换
- **值对象不可变**：所有 data class 使用 val，init 块做防御性校验
- **线程安全**：共享可变状态使用 ConcurrentHashMap、@Volatile、@Synchronized
- **状态机模式**：任务状态转换通过严格的状态机管理

## Architecture

### 模块结构

```
version1/
├── everflow-core/          # Phase 0（已完成）
├── everflow-llm/           # Phase 1（已完成）
├── everflow-tools/         # Phase 1（已完成）
├── everflow-skill/         # Phase 1（已完成）
├── everflow-memory/        # Phase 1（已完成）
├── everflow-task/          # 任务状态机与管理
│   └── src/main/kotlin/com/everflow/task/
│       ├── api/            # TaskManager, TaskQueue 接口
│       ├── model/          # Task, TaskState, TaskPriority, TaskDefinition, TaskResult 等
│       ├── state/          # TaskStateMachine
│       ├── queue/          # PriorityTaskQueue 实现
│       ├── dependency/     # DependencyGraph
│       ├── cancel/         # CancellationToken, CancellationReason
│       └── event/          # TaskStateChangedEvent, TaskAssignedEvent 等
└── everflow-agent/         # Agent 系统
    └── src/main/kotlin/com/everflow/agent/
        ├── api/            # Agent, AgentFactory, AgentSession, SessionManager 接口
        ├── spec/           # AgentSpec, AgentRole, AgentState
        ├── model/          # AgentContext, AgentResult, AgentChunk, DelegateTask 等
        ├── session/        # DefaultSessionManager 实现
        ├── executor/       # AgentExecutor, AgentLoop 实现
        ├── delegate/       # DelegationService 实现
        ├── builtin/        # BuiltinAgents 预定义规格
        └── hook/           # TodoEnforcerHook, SafetyHook
```

## Components and Interfaces

### Module: everflow-task

#### TaskStateMachine

```kotlin
package com.everflow.task.state

/**
 * 任务状态机 — 管理任务状态转换
 *
 * 采用状态机模式，定义所有合法的状态转换路径。
 * 转换时自动设置时间戳副作用。
 * 无状态单例，线程安全。
 */
object TaskStateMachine {
    /** 检查转换是否合法 */
    fun canTransition(from: TaskState, to: TaskState): Boolean

    /** 执行转换，非法则抛 IllegalStateException */
    fun transition(task: Task, toState: TaskState): Task

    /** 获取可达状态集 */
    fun getNextStates(current: TaskState): Set<TaskState>

    /** 是否终态（COMPLETED / CANCELLED） */
    fun isTerminal(state: TaskState): Boolean

    /** 是否可重试（FAILED / TIMED_OUT） */
    fun canRetry(state: TaskState): Boolean
}
```

#### TaskManager

```kotlin
package com.everflow.task.api

/**
 * 任务管理器接口 — 端口
 *
 * 统一管理任务的创建、状态更新、完成、取消和重试。
 * 实现 Lifecycle 接口，支持启动/停止管理。
 */
interface TaskManager : Lifecycle {
    /** 创建任务（无依赖则自动入队） */
    suspend fun create(definition: TaskDefinition): Task

    /** 批量创建 */
    suspend fun createBatch(definitions: List<TaskDefinition>): List<Task>

    /** 获取任务 */
    fun get(taskId: String): Task?

    /** 更新状态 */
    suspend fun updateState(taskId: String, state: TaskState, reason: String? = null): Task?

    /** 分配给 Agent */
    suspend fun assign(taskId: String, agentId: String): Task?

    /** 标记完成 */
    suspend fun complete(taskId: String, result: TaskResult): Task?

    /** 取消任务 */
    suspend fun cancel(taskId: String, reason: String): Task?

    /** 重试任务 */
    suspend fun retry(taskId: String): Task?

    /** 查询任务 */
    fun query(filter: TaskFilter): List<Task>
}
```

#### TaskQueue

```kotlin
package com.everflow.task.api

/**
 * 任务队列接口 — 端口
 */
interface TaskQueue {
    fun enqueue(task: Task)
    fun dequeue(): Task?
    fun peek(): Task?
    fun size(): Int
    fun isEmpty(): Boolean
}
```

#### DependencyGraph

```kotlin
package com.everflow.task.dependency

/**
 * 依赖图 — 管理任务间的依赖关系
 *
 * 支持环检测（DFS + 递归栈）、拓扑排序（DFS 后序反转）、并行分组。
 * 线程安全：内部使用同步保护。
 */
class DependencyGraph {
    fun addTask(taskId: String, dependencies: Set<String> = emptySet())
    fun removeTask(taskId: String)
    fun getDependencies(taskId: String): Set<String>
    fun getDependents(taskId: String): Set<String>
    fun hasCycle(): Boolean
    fun topologicalSort(): List<String>
    fun getParallelGroups(): List<Set<String>>
}
```

#### CancellationToken

```kotlin
package com.everflow.task.cancel

/**
 * 取消令牌 — 取消传播的核心机制
 *
 * 父令牌取消时，所有子令牌自动取消。
 * 线程安全：使用 @Volatile 和 synchronized 保护状态。
 */
class CancellationToken private constructor(
    private val parent: CancellationToken? = null,
) {
    companion object {
        /** 创建根令牌 */
        fun create(): CancellationToken
    }

    /** 创建子令牌 */
    fun createChild(): CancellationToken

    /** 执行取消 */
    fun cancel(reason: CancellationReason = CancellationReason.UserRequested)

    /** 是否已取消（含父令牌） */
    fun isCancelled(): Boolean

    /** 取消原因 */
    fun cancellationReason(): CancellationReason?

    /** 添加取消监听器（已取消则立即回调） */
    fun addListener(listener: (CancellationReason) -> Unit)

    /** 移除监听器 */
    fun removeListener(listener: (CancellationReason) -> Unit)

    /** 检查并抛异常 */
    fun throwIfCancelled()
}

/**
 * 取消原因 — 密封接口
 */
sealed interface CancellationReason {
    data object UserRequested : CancellationReason
    data object Timeout : CancellationReason
    data object ParentCancelled : CancellationReason
    data object SystemShutdown : CancellationReason
    data object ResourceExhausted : CancellationReason
    data class Error(val message: String) : CancellationReason
    data class Custom(val message: String) : CancellationReason
}
```

### Module: everflow-agent

#### Agent 接口

```kotlin
package com.everflow.agent.api

/**
 * Agent 核心接口 — 端口
 *
 * Agent 是系统的核心执行单元。每个 Agent 绑定一个 AgentSpec，拥有独立的状态。
 */
interface Agent {
    val spec: AgentSpec
    val state: AgentState

    /** 同步执行任务 */
    suspend fun execute(task: String, context: AgentContext): AgentResult

    /** 取消当前执行 */
    fun cancel()
}
```

#### AgentFactory

```kotlin
package com.everflow.agent.api

/**
 * Agent 工厂接口 — 端口
 *
 * 根据规格创建 Agent 实例，管理规格注册。
 * 初始化时自动注册所有内置 Agent。
 */
interface AgentFactory {
    fun create(spec: AgentSpec): Agent
    fun createByName(name: String): Agent
    fun register(spec: AgentSpec)
    fun getSpec(name: String): AgentSpec?
    fun listSpecs(): List<AgentSpec>
}
```

#### AgentSession 与 SessionManager

```kotlin
package com.everflow.agent.api

/**
 * Agent 会话接口
 *
 * 会话是 Agent 执行的运行时容器，持有对话历史和状态。
 */
interface AgentSession {
    val sessionId: String
    val state: SessionState

    suspend fun send(message: String): AgentResult
    fun getHistory(): List<Message>
    fun cancel()
    suspend fun await(): SessionResult
}

/**
 * 会话管理器接口 — 端口
 *
 * 管理所有 Agent 会话的创建、执行、等待和关闭。
 */
interface SessionManager {
    suspend fun create(
        agentName: String,
        task: String,
        context: AgentContext? = null,
        options: SessionOptions? = null,
    ): AgentSession

    suspend fun spawn(
        agentName: String,
        task: String,
        context: AgentContext? = null,
        callback: ((SessionResult) -> Unit)? = null,
    ): String

    suspend fun get(sessionId: String): AgentSession?
    fun listActive(): List<AgentSession>
    suspend fun send(sessionId: String, message: String): AgentResult
    suspend fun await(sessionId: String, timeout: Long? = null): SessionResult
    suspend fun close(sessionId: String)
    suspend fun closeAll()
}
```

#### AgentExecutor

```kotlin
package com.everflow.agent.executor

/**
 * Agent 执行引擎接口 — 端口
 */
interface AgentExecutor {
    suspend fun execute(
        agent: Agent,
        task: String,
        context: AgentContext,
        cancellationToken: CancellationToken,
    ): AgentResult
}
```

#### AgentLoop

```kotlin
package com.everflow.agent.executor

/**
 * Agent 循环 — 执行引擎核心
 *
 * 实现 LLM 调用 → 工具执行 → 再调用 的迭代流程。
 * 无轮次限制，Agent 自主决定何时结束。
 *
 * 伪代码：
 * 1. 构建系统提示词（spec.systemPrompt + wisdom + memory）
 * 2. loop:
 *    a. 检查取消令牌
 *    b. 执行 PRE_LLM_CALL Hook
 *    c. 调用 LLM
 *    d. 执行 POST_LLM_CALL Hook
 *    e. 如果有工具调用 → 执行工具 → 继续循环
 *    f. 如果无工具调用 → 返回结果
 */
class AgentLoop(
    private val llmProvider: LlmProvider,
    private val toolExecutor: ToolExecutor,
    private val hookManager: HookManager,
) : AgentExecutor
```

#### DelegationService

```kotlin
package com.everflow.agent.delegate

/**
 * 委托服务接口 — 端口
 *
 * 允许一个 Agent 将子任务分配给另一个 Agent。
 */
interface DelegationService {
    /** 单个委托 */
    suspend fun delegate(fromAgent: String, task: DelegateTask): DelegateResult

    /** 批量并行委托 */
    suspend fun delegateAll(fromAgent: String, tasks: List<DelegateTask>): List<DelegateResult>
}
```

## Data Models

### everflow-task 值对象

```kotlin
package com.everflow.task.model

/**
 * 任务状态枚举
 */
enum class TaskState {
    PENDING,
    QUEUED,
    ASSIGNED,
    RUNNING,
    WAITING_DEPENDENCY,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
    TIMED_OUT,
}

/**
 * 任务优先级枚举
 */
enum class TaskPriority(val level: Int) : Comparable<TaskPriority> {
    LOWEST(1),
    LOW(2),
    NORMAL(3),
    HIGH(4),
    HIGHEST(5),
    CRITICAL(6);
}

```kotlin
/**
 * 任务定义 — 创建任务的输入模型
 */
data class TaskDefinition(
    val name: String,
    val description: String,
    val priority: TaskPriority = TaskPriority.NORMAL,
    val requiredCapabilities: Set<String> = emptySet(),
    val dependencies: Set<String> = emptySet(),
    val timeout: Long = 1_800_000L,
    val maxRetries: Int = 0,
    val metadata: Map<String, String> = emptyMap(),
    val tags: Set<String> = emptySet(),
) {
    init {
        require(name.isNotBlank()) { "Task name must not be blank" }
        require(timeout > 0) { "timeout must be positive" }
        require(maxRetries >= 0) { "maxRetries must be non-negative" }
    }

    /** 创建 Task 实例 */
    fun createTask(): Task
}

/**
 * 任务实体
 */
data class Task(
    val id: String,
    val name: String,
    val description: String,
    val state: TaskState = TaskState.PENDING,
    val priority: TaskPriority = TaskPriority.NORMAL,
    val createdAt: Instant = Instant.now(),
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,
    val metadata: TaskMetadata = TaskMetadata(),
    val dependencies: Set<String> = emptySet(),
    val requiredCapabilities: Set<String> = emptySet(),
)

/**
 * 任务元数据
 */
data class TaskMetadata(
    val timeout: Long = 1_800_000L,
    val maxRetries: Int = 0,
    val retryCount: Int = 0,
    val customData: Map<String, String> = emptyMap(),
    val tags: Set<String> = emptySet(),
    val assignedAgent: String? = null,
    val workflowId: String? = null,
    val parentTaskId: String? = null,
)

/**
 * 任务结果 — 密封接口
 */
sealed interface TaskResult {
    data class Success(
        val taskId: String,
        val duration: Long,
        val output: String,
        val agentId: String? = null,
        val artifacts: List<Artifact> = emptyList(),
    ) : TaskResult

    data class Failure(
        val taskId: String,
        val duration: Long,
        val error: String,
        val errorCode: String? = null,
        val retryable: Boolean = false,
        val agentId: String? = null,
    ) : TaskResult

    data class Cancelled(
        val taskId: String,
        val duration: Long,
        val reason: String,
    ) : TaskResult
}

data class Artifact(
    val type: ArtifactType,
    val path: String,
    val description: String? = null,
)

enum class ArtifactType {
    FILE, COMMIT, REPORT, LOG, OTHER
}

/**
 * 任务查询过滤器
 */
data class TaskFilter(
    val states: Set<TaskState>? = null,
    val priorities: Set<TaskPriority>? = null,
    val tags: Set<String>? = null,
    val assignedAgent: String? = null,
    val workflowId: String? = null,
    val createdAfter: Instant? = null,
    val createdBefore: Instant? = null,
)
```

### everflow-task 事件

```kotlin
package com.everflow.task.event

/** 任务状态变更事件 */
data class TaskStateChangedEvent(
    val taskId: String,
    val fromState: TaskState,
    val toState: TaskState,
    val reason: String? = null,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 任务分配事件 */
data class TaskAssignedEvent(
    val taskId: String,
    val agentId: String,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
```

### everflow-agent 值对象

```kotlin
package com.everflow.agent.spec

/**
 * Agent 角色枚举
 */
enum class AgentRole {
    COORDINATOR,
    SPECIALIST,
    ADVISOR,
    EXECUTOR,
}

/**
 * Agent 状态枚举
 */
enum class AgentState {
    IDLE,
    EXECUTING,
    COMPLETED,
    FAILED,
    CANCELLED,
    WAITING_TOOL,
    WAITING_APPROVAL,
}

/**
 * Agent 规格定义 — 值对象
 */
data class AgentSpec(
    val name: String,
    val displayName: String,
    val role: AgentRole,
    val model: String,
    val temperature: Double = 0.1,
    val maxTokens: Int = 4096,
    val thinking: ThinkingConfig? = null,
    val systemPrompt: String,
    val toolPolicy: ToolPolicy = ToolPolicy(),
    val timeout: Long = 0L,
    val delegateTargets: Set<String> = emptySet(),
) {
    init {
        require(name.isNotBlank()) { "Agent name must not be blank" }
        require(systemPrompt.isNotBlank()) { "systemPrompt must not be blank" }
        require(temperature in 0.0..2.0) { "temperature must be in [0.0, 2.0]" }
        require(maxTokens > 0) { "maxTokens must be positive" }
        require(timeout >= 0) { "timeout must be non-negative" }
    }
}
```

```kotlin
package com.everflow.agent.model

/**
 * Agent 执行上下文 — 值对象
 */
data class AgentContext(
    val sessionId: String,
    val parentSessionId: String? = null,
    val memory: Map<String, String> = emptyMap(),
    val wisdom: List<String> = emptyList(),
    val variables: Map<String, String> = emptyMap(),
)

/**
 * Agent 执行结果 — 密封接口
 */
sealed interface AgentResult {
    data class Success(
        val content: String,
        val toolCalls: List<ToolCall> = emptyList(),
        val usage: TokenUsage = TokenUsage.ZERO,
        val learnings: List<String> = emptyList(),
    ) : AgentResult

    data class Error(
        val message: String,
        val code: String? = null,
        val retryable: Boolean = false,
        val cause: Throwable? = null,
    ) : AgentResult
}

/**
 * Agent 流式数据块 — 值对象
 */
data class AgentChunk(
    val content: String? = null,
    val toolCalls: List<ToolCall>? = null,
    val done: Boolean = false,
)

/**
 * 会话状态枚举
 */
enum class SessionState {
    CREATED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
    TIMEOUT,
    WAITING,
}

/**
 * 会话结果 — 值对象
 */
data class SessionResult(
    val sessionId: String,
    val state: SessionState,
    val output: String? = null,
    val learnings: List<String> = emptyList(),
    val duration: Long = 0L,
    val tokenUsage: TokenUsage = TokenUsage.ZERO,
    val error: String? = null,
)

/**
 * 会话选项 — 值对象
 */
data class SessionOptions(
    val timeout: Long = 1_800_000L,
    val keepHistory: Boolean = true,
    val wisdomEnabled: Boolean = true,
)
```

```kotlin
package com.everflow.agent.delegate

/**
 * 委托任务定义 — 值对象
 */
data class DelegateTask(
    val targetAgent: String,
    val prompt: String,
    val category: String? = null,
    val background: Boolean = false,
    val timeout: Long? = null,
    val context: String? = null,
) {
    init {
        require(targetAgent.isNotBlank()) { "targetAgent must not be blank" }
        require(prompt.isNotBlank()) { "prompt must not be blank" }
    }
}

/**
 * 委托状态枚举
 */
enum class DelegateStatus {
    COMPLETED,
    FAILED,
    TIMEOUT,
    CANCELLED,
}

/**
 * 委托结果 — 值对象
 */
data class DelegateResult(
    val taskId: String,
    val sessionId: String,
    val status: DelegateStatus,
    val output: String? = null,
    val learnings: List<String> = emptyList(),
    val duration: Long = 0L,
    val error: String? = null,
)
```

## Correctness Properties

### Property 1: TaskState 合法转换完整性

*For any* TaskState `from` and TaskState `to`, `canTransition(from, to)` SHALL return true if and only if the pair is in the defined legal transitions set. All other pairs SHALL return false.

**Validates: Requirements 5.1, 5.2, 5.3**

### Property 2: TaskStateMachine 终态不可转换

*For any* terminal state (COMPLETED, CANCELLED), `getNextStates(state)` SHALL return an empty set. *For any* non-terminal state, `getNextStates(state)` SHALL return a non-empty set.

**Validates: Requirements 5.8, 5.10**

### Property 3: TaskStateMachine 转换副作用 — startedAt

*For any* Task in a state that can transition to RUNNING, after `transition(task, RUNNING)`, the resulting Task SHALL have a non-null `startedAt`.

**Validates: Requirements 5.6**

### Property 4: TaskStateMachine 转换副作用 — completedAt

*For any* Task in RUNNING state, after transitioning to COMPLETED, FAILED, CANCELLED, or TIMED_OUT, the resulting Task SHALL have a non-null `completedAt`.

**Validates: Requirements 5.7**

### Property 5: TaskStateMachine 非法转换抛异常

*For any* Task and *for any* illegal target state, `transition(task, toState)` SHALL throw IllegalStateException.

**Validates: Requirements 5.5**

### Property 6: TaskDefinition 拒绝非法参数

*For any* blank name, constructing a TaskDefinition SHALL throw IllegalArgumentException. *For any* timeout <= 0 or maxRetries < 0, construction SHALL throw IllegalArgumentException.

**Validates: Requirements 3.1**

### Property 7: TaskDefinition.createTask 产生 PENDING 状态

*For any* valid TaskDefinition, `createTask()` SHALL produce a Task with state == PENDING, non-blank id, and non-null createdAt.

**Validates: Requirements 3.4**

### Property 8: PriorityTaskQueue 优先级排序

*For any* set of tasks with different priorities, dequeuing all tasks SHALL produce them in priority descending order (CRITICAL first). *For any* tasks with the same priority, dequeuing SHALL produce them in createdAt ascending order (older first).

**Validates: Requirements 7.2, 7.3**

### Property 9: PriorityTaskQueue 空队列返回 null

*For any* empty PriorityTaskQueue, `dequeue()` SHALL return null and `peek()` SHALL return null.

**Validates: Requirements 7.4**

### Property 10: DependencyGraph 无环检测

*For any* DAG (directed acyclic graph), `hasCycle()` SHALL return false. *For any* graph with at least one cycle, `hasCycle()` SHALL return true.

**Validates: Requirements 8.3, 8.4**

### Property 11: DependencyGraph 拓扑排序有效性

*For any* DAG, `topologicalSort()` SHALL return a list where for every edge (A→B), A appears before B in the list.

**Validates: Requirements 8.5**

### Property 12: DependencyGraph 并行分组正确性

*For any* DAG, `getParallelGroups()` SHALL return groups where: (1) tasks in the same group have no dependencies on each other, (2) all tasks in group N have all their dependencies satisfied by groups 0..N-1, (3) the union of all groups equals the set of all tasks.

**Validates: Requirements 8.7**

### Property 13: CancellationToken 父子传播

*For any* root token with N child tokens, cancelling the root SHALL cause all children to report `isCancelled() == true`. Cancelling a child SHALL NOT affect the parent or siblings.

**Validates: Requirements 9.3, 9.4**

### Property 14: CancellationToken 监听器回调

*For any* CancellationToken, adding a listener to an already-cancelled token SHALL invoke the listener immediately. Adding a listener to a non-cancelled token and then cancelling SHALL invoke the listener exactly once.

**Validates: Requirements 9.8, 9.9**

### Property 15: AgentSpec 拒绝非法参数

*For any* blank name or blank systemPrompt, constructing an AgentSpec SHALL throw IllegalArgumentException. *For any* temperature outside [0.0, 2.0] or maxTokens <= 0, construction SHALL throw IllegalArgumentException.

**Validates: Requirements 11.2**

### Property 16: AgentFactory 注册后可检索

*For any* AgentSpec, registering it with AgentFactory then calling getSpec with the same name SHALL return the same spec.

**Validates: Requirements 13.3**

### Property 17: AgentFactory 获取不存在的规格返回 null

*For any* name that has not been registered, calling getSpec SHALL return null.

**Validates: Requirements 13.1**

### Property 18: BuiltinAgents 完整性

THE BuiltinAgents.getAll() SHALL return exactly 6 specs. *For each* spec, name, displayName, systemPrompt SHALL be non-blank, and role SHALL be one of the 4 AgentRole values.

**Validates: Requirements 17.1, 17.2**

### Property 19: DelegateTask 拒绝非法参数

*For any* blank targetAgent or blank prompt, constructing a DelegateTask SHALL throw IllegalArgumentException.

**Validates: Requirements 16.1**

### Property 20: TaskManager 创建无依赖任务自动入队

*For any* TaskDefinition with empty dependencies, after `create(definition)`, the task SHALL be in QUEUED state (or enqueued to the queue).

**Validates: Requirements 6.2**

### Property 21: TaskManager 完成任务触发依赖检查

*For any* task A that is a dependency of task B, after completing A with Success, if all of B's dependencies are COMPLETED, B SHALL be enqueued.

**Validates: Requirements 6.5**

## Error Handling

### everflow-task 异常

- `IllegalStateException` — 非法状态转换时抛出
- `IllegalArgumentException` — TaskDefinition 参数校验失败时抛出
- `TaskCancelledException` — 任务被取消时抛出（继承 EverflowException，使用 ErrorCode.TASK_CANCELLED）

```kotlin
class TaskCancelledException(
    val taskId: String,
    val reason: CancellationReason,
) : EverflowException(
    ErrorCode.TASK_CANCELLED,
    "Task cancelled: $taskId, reason: $reason",
    metadata = mapOf("taskId" to taskId),
)
```

### everflow-agent 异常

- `NotFoundException` — Agent 规格不存在时抛出（复用 core 的 NotFoundException）
- `AgentResult.Error` — Agent 执行失败时返回，不抛异常
- `DelegateResult` with status FAILED — 委托失败时返回

## Testing Strategy

### 测试框架

- **Kotest 5.9.1** — FunSpec 风格，中文测试名
- **Kotest Property Testing** — `kotest-property` 用于属性测试
- **kotlinx-coroutines-test** — 用于测试协程
- **MockK** — 用于 mock 接口（如 LlmProvider、ToolExecutor、EventBus）

### 双轨测试策略

**单元测试（Unit Tests）**：验证具体示例、边界条件、错误场景
**属性测试（Property-Based Tests）**：使用 `arbitrary { }` DSL（不使用 `Arb.xxx().filter {}`），每个属性至少 100 次迭代

### 测试文件规划

| 模块 | 测试文件 | 覆盖内容 | 测试类型 |
|------|---------|---------|---------|
| everflow-task | `model/TaskModelsTest.kt` | TaskState、TaskPriority、TaskDefinition、Task、TaskResult 值对象 | 单元 + 属性 |
| everflow-task | `state/TaskStateMachineTest.kt` | 所有合法/非法转换、终态、副作用 | 单元 + 属性 |
| everflow-task | `queue/PriorityTaskQueueTest.kt` | 优先级排序、入队出队、空队列 | 单元 + 属性 |
| everflow-task | `dependency/DependencyGraphTest.kt` | 环检测、拓扑排序、并行分组 | 单元 + 属性 |
| everflow-task | `cancel/CancellationTokenTest.kt` | 父子传播、监听器、throwIfCancelled | 单元 + 属性 |
| everflow-task | `api/DefaultTaskManagerTest.kt` | 创建/完成/取消/重试/依赖检查 | 单元 |
| everflow-agent | `spec/AgentSpecTest.kt` | AgentSpec、AgentRole 值对象校验 | 单元 + 属性 |
| everflow-agent | `model/AgentModelsTest.kt` | AgentContext、AgentResult、SessionResult 等 | 单元 |
| everflow-agent | `builtin/BuiltinAgentsTest.kt` | 内置 Agent 规格完整性 | 单元 + 属性 |
| everflow-agent | `executor/AgentLoopTest.kt` | Agent 循环、工具调用、Hook 集成 | 单元 |
| everflow-agent | `delegate/DelegationServiceTest.kt` | 委托权限、执行、并行委托 | 单元 |
| everflow-agent | `hook/AgentHooksTest.kt` | TodoEnforcer、SafetyHook | 单元 |
| everflow-agent | `session/DefaultSessionManagerTest.kt` | 会话创建/spawn/await/close | 单元 |
