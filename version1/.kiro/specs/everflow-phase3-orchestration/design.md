# Design Document: Everflow Phase 3 — 编排与调度

## Overview

本设计文档覆盖 Everflow Phase 3 的 3 个新 Gradle 模块的核心接口、数据模型和基础实现。聚焦 P0 优先级：`everflow-workflow` 的 DAG 工作流引擎（定义、构建、验证、执行、条件求值、变量插值、YAML 解析），`everflow-scheduler` 的 Cron 调度系统（触发器、CronExpression 解析、调度器），`everflow-channel` 的多通道通信（通道接口、消息模型、管理器、路由器、过滤器、分块器）。

注意：Phase 2（everflow-task、everflow-agent）尚未实现。Phase 3 依赖 Phase 2 接口，测试中使用 mock/stub 实现。

### 模块依赖关系

```mermaid
graph TD
    A[everflow-core] --> F[everflow-workflow]
    T[everflow-task] --> F
    AG[everflow-agent] --> F
    A --> G[everflow-scheduler]
    T --> G
    F --> G
    A --> H[everflow-channel]
```

### 设计原则

- **DDD 架构**：每个模块对应一个限界上下文，包内按 api/model/impl 组织
- **框架无关**：主代码零框架依赖，纯 Kotlin + kotlinx 生态
- **接口驱动**：所有核心能力通过接口定义，实现可替换
- **值对象不可变**：所有 data class 使用 val，init 块做防御性校验
- **线程安全**：共享可变状态使用 ConcurrentHashMap、@Volatile、@Synchronized
- **Mock 隔离**：Phase 2 接口在测试中通过 MockK 模拟，不依赖真实实现

## Architecture

### 模块结构

```
version1/
├── everflow-core/          # Phase 0（已完成）
├── everflow-llm/           # Phase 1（已完成）
├── everflow-tools/         # Phase 1（已完成）
├── everflow-skill/         # Phase 1（已完成）
├── everflow-memory/        # Phase 1（已完成）
├── everflow-task/          # Phase 2（规格已创建，未实现）
├── everflow-agent/         # Phase 2（规格已创建，未实现）
├── everflow-workflow/      # DAG 工作流引擎
│   └── src/main/kotlin/com/everflow/workflow/
│       ├── api/            # WorkflowEngine, WorkflowParser 接口
│       ├── model/          # WorkflowDefinition, StepDefinition, WorkflowState 等
│       ├── dag/            # DAG, DAGBuilder, DAGValidator
│       ├── engine/         # DefaultWorkflowEngine, WorkflowExecutor
│       ├── eval/           # ConditionEvaluator, VariableInterpolator
│       ├── parser/         # YamlWorkflowParser, WorkflowPrinter
│       └── event/          # StepStartedEvent, StepCompletedEvent 等
├── everflow-scheduler/     # Cron 调度系统
│   └── src/main/kotlin/com/everflow/scheduler/
│       ├── api/            # Scheduler 接口
│       ├── model/          # ScheduledJob, JobType, JobState, JobConfig, JobResult
│       ├── trigger/        # Trigger, CronTrigger, IntervalTrigger, OnceTrigger, EventTrigger
│       ├── cron/           # CronExpression 解析器
│       ├── impl/           # DefaultScheduler 实现
│       └── event/          # JobScheduledEvent, JobStartedEvent 等
└── everflow-channel/       # 多通道通信
    └── src/main/kotlin/com/everflow/channel/
        ├── api/            # Channel, ChannelManager 接口
        ├── model/          # OutgoingMessage, IncomingMessage, Sender, Embed 等
        ├── router/         # MessageRouter, RoutingRule
        ├── filter/         # MessageFilters
        ├── format/         # MessageFormatter, MessageChunker
        ├── memory/         # InMemoryChannel 测试实现
        └── event/          # MessageReceivedEvent, MessageSentEvent 等
```

## Components and Interfaces

### Module: everflow-workflow

#### DAG

```kotlin
package com.everflow.workflow.dag

/**
 * 有向无环图 — 工作流步骤依赖关系
 *
 * 不可变值对象，由 DAGBuilder 构建。
 * 提供拓扑排序、并行分组、起始节点查询等操作。
 */
data class DAG(
    val nodes: Set<String>,
    val edges: Map<String, Set<String>>,  // nodeId → dependsOn
) {
    fun getStartNodes(): Set<String>
    fun getDependencies(nodeId: String): Set<String>
    fun getDependents(nodeId: String): Set<String>
    fun topologicalSort(): List<String>
    fun getParallelGroups(): List<Set<String>>
}
```

#### DAGBuilder

```kotlin
package com.everflow.workflow.dag

/**
 * DAG 构建器 — 链式 API
 *
 * 构建时验证：依赖存在性、无环。
 */
class DAGBuilder {
    fun addStep(stepId: String, dependsOn: List<String> = emptyList()): DAGBuilder
    fun fromSteps(steps: List<StepDefinition>): DAGBuilder
    fun build(): DAG

    companion object {
        fun create(): DAGBuilder = DAGBuilder()
    }
}
```

#### DAGValidator

```kotlin
package com.everflow.workflow.dag

/**
 * DAG 验证器
 *
 * 验证规则：至少一个起始节点、无环、无孤立节点。
 */
object DAGValidator {
    fun validate(dag: DAG): ValidationResult
}

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val errors: List<String>) : ValidationResult
}
```

#### WorkflowEngine

```kotlin
package com.everflow.workflow.api

/**
 * 工作流引擎接口 — 端口
 */
interface WorkflowEngine : Lifecycle {
    suspend fun execute(definition: WorkflowDefinition, inputs: Map<String, String> = emptyMap()): WorkflowResult
    fun getStatus(workflowId: String): WorkflowStatus?
    suspend fun pause(workflowId: String)
    suspend fun resume(workflowId: String)
    suspend fun cancel(workflowId: String)
    fun events(): Flow<Event>
}
```

#### WorkflowExecutor

```kotlin
package com.everflow.workflow.engine

/**
 * 工作流执行器 — 核心执行逻辑
 *
 * 伪代码：
 * 1. 从 WorkflowDefinition 构建 DAG
 * 2. 获取并行分组
 * 3. 按组顺序执行：
 *    a. 对组内每个步骤并行执行
 *    b. 评估条件（ConditionEvaluator）
 *    c. 插值变量（VariableInterpolator）
 *    d. 通过 SessionManager 创建 Agent 会话执行任务
 *    e. 收集结果，存储 outputVar
 * 4. 根据 FailureStrategy 处理失败
 * 5. 发布事件
 */
class WorkflowExecutor(
    private val sessionManager: SessionManager,
    private val eventBus: EventBus,
    private val conditionEvaluator: ConditionEvaluator,
    private val variableInterpolator: VariableInterpolator,
)
```

#### ConditionEvaluator

```kotlin
package com.everflow.workflow.eval

/**
 * 条件求值器
 *
 * 支持简单条件表达式：${variable} == "value" 和 ${variable} != "value"
 * 未定义变量视为条件不满足（返回 false）。
 */
object ConditionEvaluator {
    fun evaluate(condition: String, variables: Map<String, String>): Boolean
}
```

#### VariableInterpolator

```kotlin
package com.everflow.workflow.eval

/**
 * 变量插值器
 *
 * 扫描 ${xxx} 占位符，从变量池替换。未定义变量保留原始占位符不变。
 */
object VariableInterpolator {
    fun interpolate(template: String, variables: Map<String, String>): String
}
```

#### WorkflowParser

```kotlin
package com.everflow.workflow.api

interface WorkflowParser {
    fun parse(content: String): WorkflowDefinition
}

interface WorkflowPrinter {
    fun print(definition: WorkflowDefinition): String
}
```

#### YamlWorkflowParser

```kotlin
package com.everflow.workflow.parser

/**
 * YAML 工作流解析器 — 使用 kaml 库
 * 同时实现 WorkflowParser 和 WorkflowPrinter。
 */
class YamlWorkflowParser : WorkflowParser, WorkflowPrinter {
    override fun parse(content: String): WorkflowDefinition
    override fun print(definition: WorkflowDefinition): String
}
```

### Module: everflow-scheduler

#### Trigger 层级

```kotlin
package com.everflow.scheduler.trigger

interface Trigger {
    fun getNextFireTime(after: Instant, timezone: TimeZone = TimeZone.UTC): Instant?
    fun shouldFire(now: Instant): Boolean
}

data class CronTrigger(
    val expression: CronExpression,
    val timezone: TimeZone = TimeZone.UTC,
) : Trigger {
    override fun getNextFireTime(after: Instant, timezone: TimeZone): Instant? =
        expression.nextFireTime(after, timezone)
    override fun shouldFire(now: Instant): Boolean =
        expression.matches(now, timezone)
}

data class IntervalTrigger(
    val intervalMs: Long,
    val startAt: Instant? = null,
    val endAt: Instant? = null,
) : Trigger {
    init { require(intervalMs > 0) { "intervalMs must be positive" } }
    override fun getNextFireTime(after: Instant, timezone: TimeZone): Instant?
    override fun shouldFire(now: Instant): Boolean
}

data class OnceTrigger(val fireAt: Instant) : Trigger {
    override fun getNextFireTime(after: Instant, timezone: TimeZone): Instant? =
        if (after < fireAt) fireAt else null
    override fun shouldFire(now: Instant): Boolean = now >= fireAt
}

data class EventTrigger(
    val eventType: String,
    val filter: Map<String, String> = emptyMap(),
) : Trigger {
    override fun getNextFireTime(after: Instant, timezone: TimeZone): Instant? = null
    override fun shouldFire(now: Instant): Boolean = false
    fun matches(event: Event): Boolean
}
```

#### CronExpression

```kotlin
package com.everflow.scheduler.cron

/**
 * Cron 表达式解析器
 *
 * 支持 5 字段（minute hour dayOfMonth month dayOfWeek）和
 * 6 字段（second minute hour dayOfMonth month dayOfWeek）格式。
 * 特殊字符：* ? - , /
 */
class CronExpression private constructor(
    val second: CronField,
    val minute: CronField,
    val hour: CronField,
    val dayOfMonth: CronField,
    val month: CronField,
    val dayOfWeek: CronField,
) {
    companion object {
        fun parse(expression: String): CronExpression
    }
    fun nextFireTime(after: Instant, timezone: TimeZone = TimeZone.UTC): Instant?
    fun matches(instant: Instant, timezone: TimeZone = TimeZone.UTC): Boolean
}

data class CronField(val values: Set<Int>) {
    fun matches(value: Int): Boolean = values.contains(value)
    companion object {
        fun parse(field: String, min: Int, max: Int): CronField
    }
}
```

#### Scheduler

```kotlin
package com.everflow.scheduler.api

interface Scheduler : Lifecycle {
    suspend fun schedule(job: ScheduledJob): String
    suspend fun cancel(jobId: String)
    suspend fun trigger(jobId: String)
    suspend fun pause(jobId: String)
    suspend fun resume(jobId: String)
    fun getJob(jobId: String): ScheduledJob?
    fun listJobs(): List<ScheduledJob>
    fun events(): Flow<Event>
}
```

#### DefaultScheduler

```kotlin
package com.everflow.scheduler.impl

/**
 * 默认调度器 — 基于 tick 轮询
 *
 * 以 tickInterval 间隔检查所有任务，对到期任务异步执行。
 * 线程安全：使用 ConcurrentHashMap 存储任务。
 */
class DefaultScheduler(
    private val eventBus: EventBus,
    private val workflowEngine: WorkflowEngine? = null,
    private val tickInterval: Long = 1000L,
) : AbstractLifecycle(), Scheduler
```

### Module: everflow-channel

#### Channel

```kotlin
package com.everflow.channel.api

interface Channel : Lifecycle {
    val name: String
    val type: ChannelType
    val isConnected: Boolean
    suspend fun send(message: OutgoingMessage): SendResult
    suspend fun sendTo(target: String, message: OutgoingMessage): SendResult
    fun receive(): Flow<IncomingMessage>
    suspend fun react(messageId: String, emoji: String)
    suspend fun edit(messageId: String, newContent: String)
    suspend fun delete(messageId: String)
}
```

#### ChannelManager

```kotlin
package com.everflow.channel.api

interface ChannelManager : Lifecycle {
    fun register(channel: Channel)
    fun get(name: String): Channel?
    fun list(): List<Channel>
    suspend fun send(channelName: String, message: OutgoingMessage): SendResult
    suspend fun broadcast(message: OutgoingMessage): Map<String, SendResult>
    fun receiveAll(): Flow<IncomingMessage>
}
```

#### MessageRouter

```kotlin
package com.everflow.channel.router

class MessageRouter {
    fun addRule(rule: RoutingRule)
    fun removeRule(name: String)
    suspend fun start(channelManager: ChannelManager)
    fun stop()
}

data class RoutingRule(
    val name: String,
    val condition: (IncomingMessage) -> Boolean,
    val handler: suspend (IncomingMessage) -> Unit,
)
```

#### MessageFilters

```kotlin
package com.everflow.channel.filter

object MessageFilters {
    fun privateOnly(): (IncomingMessage) -> Boolean
    fun mentionedOnly(): (IncomingMessage) -> Boolean
    fun channel(name: String): (IncomingMessage) -> Boolean
    fun fromUser(id: String): (IncomingMessage) -> Boolean
    fun contains(keyword: String): (IncomingMessage) -> Boolean
    fun startsWith(prefix: String): (IncomingMessage) -> Boolean
}
```

#### MessageFormatter & MessageChunker

```kotlin
package com.everflow.channel.format

interface MessageFormatter {
    fun format(message: OutgoingMessage, channelType: ChannelType): String
}

object MessageChunker {
    fun getLimit(channelType: ChannelType): Int
    fun chunk(content: String, channelType: ChannelType): List<String>
}
```

#### InMemoryChannel

```kotlin
package com.everflow.channel.memory

class InMemoryChannel(
    override val name: String = "memory",
) : AbstractLifecycle(), Channel {
    override val type: ChannelType = ChannelType.CUSTOM
    override val isConnected: Boolean get() = isRunning()
    fun getSentMessages(): List<OutgoingMessage>
    suspend fun inject(message: IncomingMessage)
}
```

## Data Models

### everflow-workflow 值对象

```kotlin
package com.everflow.workflow.model

enum class WorkflowState {
    CREATED, PENDING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED
}

enum class StepState {
    PENDING, READY, RUNNING, COMPLETED, FAILED, SKIPPED, CANCELLED
}

enum class FailureStrategy {
    STOP, CONTINUE, RETRY, ROLLBACK
}

@Serializable
data class WorkflowDefinition(
    val name: String,
    val description: String = "",
    val version: String = "1.0",
    val steps: List<StepDefinition>,
    val variables: Map<String, String> = emptyMap(),
    val inputs: List<InputDefinition> = emptyList(),
    val timeout: Long = 3_600_000L,
    val onFailure: FailureStrategy = FailureStrategy.STOP,
) {
    init {
        require(name.isNotBlank()) { "Workflow name must not be blank" }
        require(steps.isNotEmpty()) { "Workflow must have at least one step" }
        require(timeout > 0) { "timeout must be positive" }
    }
}

@Serializable
data class StepDefinition(
    val id: String,
    val name: String,
    val agent: String = "",
    val task: String = "",
    val dependsOn: List<String> = emptyList(),
    val condition: String? = null,
    val timeout: Long = 300_000L,
    val retries: Int = 0,
    val outputVar: String? = null,
    val optional: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "Step id must not be blank" }
        require(name.isNotBlank()) { "Step name must not be blank" }
        require(timeout > 0) { "timeout must be positive" }
        require(retries >= 0) { "retries must be non-negative" }
    }
}

@Serializable
data class InputDefinition(
    val name: String,
    val type: String = "string",
    val description: String = "",
    val required: Boolean = true,
    val default: String? = null,
)

data class WorkflowResult(
    val workflowId: String,
    val success: Boolean,
    val stepResults: Map<String, StepResult> = emptyMap(),
    val outputs: Map<String, String> = emptyMap(),
    val duration: Long = 0L,
    val error: String? = null,
)

data class StepResult(
    val stepId: String,
    val success: Boolean,
    val output: String? = null,
    val error: String? = null,
    val duration: Long = 0L,
    val agentId: String? = null,
)

data class WorkflowStatus(
    val workflowId: String,
    val state: WorkflowState,
    val currentSteps: Set<String> = emptySet(),
    val completedSteps: Set<String> = emptySet(),
    val failedSteps: Set<String> = emptySet(),
    val progress: Double = 0.0,
)
```

### everflow-workflow 事件

```kotlin
package com.everflow.workflow.event

data class StepStartedEvent(
    val workflowId: String, val stepId: String, val stepName: String,
    override val source: String = "workflow",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class StepCompletedEvent(
    val workflowId: String, val stepId: String, val stepName: String,
    val success: Boolean, val duration: Long,
    override val source: String = "workflow",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class StepFailedEvent(
    val workflowId: String, val stepId: String, val stepName: String, val error: String,
    override val source: String = "workflow",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
```

### everflow-scheduler 值对象

```kotlin
package com.everflow.scheduler.model

enum class JobType { WORKFLOW, AGENT_TASK, HEARTBEAT, CUSTOM }

enum class JobState { IDLE, SCHEDULED, RUNNING, PAUSED, DISABLED }

data class ScheduledJob(
    val id: String, val name: String, val description: String = "",
    val trigger: Trigger, val jobType: JobType,
    val config: JobConfig = JobConfig(),
    val enabled: Boolean = true, val state: JobState = JobState.IDLE,
    val lastExecutedAt: Instant? = null, val nextExecuteAt: Instant? = null,
    val executionCount: Int = 0, val failureCount: Int = 0,
) {
    init {
        require(name.isNotBlank()) { "Job name must not be blank" }
        require(executionCount >= 0) { "executionCount must be non-negative" }
        require(failureCount >= 0) { "failureCount must be non-negative" }
    }
}

data class JobConfig(
    val workflowName: String? = null, val agentName: String? = null,
    val task: String? = null, val inputs: Map<String, String> = emptyMap(),
    val timeout: Long = 300_000L, val retryOnFailure: Boolean = false,
    val retryDelay: Long = 60_000L,
)

data class JobResult(
    val jobId: String, val success: Boolean,
    val output: String? = null, val error: String? = null,
    val duration: Long = 0L, val triggeredAt: Instant, val completedAt: Instant,
)
```

### everflow-scheduler 事件

```kotlin
package com.everflow.scheduler.event

data class JobScheduledEvent(
    val jobId: String, val jobName: String, val nextExecuteAt: Instant?,
    override val source: String = "scheduler",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class JobStartedEvent(
    val jobId: String, val jobName: String, val triggeredAt: Instant,
    override val source: String = "scheduler",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class JobCompletedEvent(
    val jobId: String, val jobName: String, val success: Boolean, val duration: Long,
    override val source: String = "scheduler",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class JobFailedEvent(
    val jobId: String, val jobName: String, val error: String,
    override val source: String = "scheduler",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class JobCancelledEvent(
    val jobId: String, val jobName: String,
    override val source: String = "scheduler",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
```

### everflow-channel 值对象

```kotlin
package com.everflow.channel.model

enum class ChannelType {
    DISCORD, TELEGRAM, SLACK, WHATSAPP, HTTP, WEBHOOK, CONSOLE, WEBSOCKET, CUSTOM
}

enum class MessageFormat { PLAIN, MARKDOWN, HTML }

enum class AttachmentType { IMAGE, FILE, AUDIO, VIDEO }

data class OutgoingMessage(
    val content: String,
    val format: MessageFormat = MessageFormat.PLAIN,
    val replyTo: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val embeds: List<Embed> = emptyList(),
    val metadata: Map<String, String> = emptyMap(),
)

data class IncomingMessage(
    val id: String, val channel: String, val sender: Sender,
    val content: String, val isPrivate: Boolean = false,
    val isMentioned: Boolean = false, val replyTo: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val timestamp: Instant = Instant.now(), val raw: Any? = null,
)

data class Sender(
    val id: String, val name: String, val displayName: String? = null,
    val isBot: Boolean = false, val avatar: String? = null,
)

data class Attachment(
    val type: AttachmentType, val name: String,
    val url: String? = null, val data: ByteArray? = null, val mimeType: String? = null,
)

data class Embed(
    val title: String? = null, val description: String? = null,
    val url: String? = null, val color: Int? = null,
    val fields: List<EmbedField> = emptyList(),
    val thumbnail: String? = null, val image: String? = null,
    val footer: String? = null, val timestamp: Instant? = null,
)

data class EmbedField(val name: String, val value: String, val inline: Boolean = false)

sealed interface SendResult {
    data class Success(val messageId: String, val timestamp: Instant) : SendResult
    data class Failure(val error: String, val code: String? = null, val retryable: Boolean = false) : SendResult
}
```

### everflow-channel 事件

```kotlin
package com.everflow.channel.event

data class MessageReceivedEvent(
    val channelName: String, val messageId: String, val senderId: String, val content: String,
    override val source: String = "channel",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class MessageSentEvent(
    val channelName: String, val messageId: String, val content: String,
    override val source: String = "channel",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class ChannelConnectedEvent(
    val channelName: String, val channelType: ChannelType,
    override val source: String = "channel",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class ChannelDisconnectedEvent(
    val channelName: String, val channelType: ChannelType, val reason: String? = null,
    override val source: String = "channel",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
```

## Correctness Properties

*正确性属性是系统在所有合法执行中应保持的特征或行为——本质上是关于系统应做什么的形式化陈述。属性是人类可读规格与机器可验证正确性保证之间的桥梁。*

### Property 1: 工作流定义模型拒绝非法参数

*For any* blank name, constructing a WorkflowDefinition SHALL throw IllegalArgumentException. *For any* empty steps list, construction SHALL throw. *For any* StepDefinition with blank id or blank name, construction SHALL throw. *For any* valid parameters, construction SHALL succeed.

**Validates: Requirements 2.1, 2.2**

### Property 2: DAG 环检测正确性

*For any* directed graph constructed via DAGBuilder, if the graph contains a cycle, build() SHALL throw IllegalArgumentException. *For any* directed acyclic graph, build() SHALL succeed and DAGValidator.validate() SHALL return Valid.

**Validates: Requirements 4.4, 4.6**

### Property 3: DAG 拓扑排序有效性

*For any* valid DAG, topologicalSort() SHALL return a list where for every edge (A→B), A appears before B in the list. The list SHALL contain exactly all nodes in the DAG.

**Validates: Requirements 4.7**

### Property 4: DAG 并行分组正确性

*For any* valid DAG, getParallelGroups() SHALL return groups where: (1) tasks in the same group have no dependencies on each other, (2) all tasks in group N have all their dependencies satisfied by groups 0..N-1, (3) the union of all groups equals the set of all nodes.

**Validates: Requirements 4.8**

### Property 5: DAG 起始节点正确性

*For any* valid DAG, getStartNodes() SHALL return exactly the set of nodes with no incoming edges. The start nodes SHALL always be a subset of the first parallel group.

**Validates: Requirements 4.9**

### Property 6: 工作流执行遵循 DAG 顺序

*For any* valid WorkflowDefinition, when executed by WorkflowExecutor, every step SHALL start only after all its dependencies have completed. Steps in the same parallel group SHALL be eligible for concurrent execution.

**Validates: Requirements 5.3**

### Property 7: ConditionEvaluator 正确性

*For any* variable name, value, and comparison operator (== or !=), ConditionEvaluator.evaluate() SHALL return true when the variable exists and the comparison holds, and false otherwise. *For any* condition referencing an undefined variable, evaluate SHALL return false.

**Validates: Requirements 6.1, 6.2, 6.3, 6.4**

### Property 8: VariableInterpolator 完整性

*For any* template string and variable map, VariableInterpolator.interpolate() SHALL replace all ${key} placeholders where key exists in the map with the corresponding value, and leave all ${key} placeholders where key does not exist unchanged. The number of remaining unreplaced placeholders SHALL equal the number of referenced keys not in the map.

**Validates: Requirements 7.1, 7.2, 7.3**

### Property 9: WorkflowDefinition YAML 解析往返一致性

*For any* valid WorkflowDefinition, printing to YAML then parsing back SHALL produce an equivalent WorkflowDefinition object.

**Validates: Requirements 8.5**

### Property 10: IntervalTrigger nextFireTime 正确性

*For any* IntervalTrigger with positive intervalMs and *for any* "after" timestamp within the valid range, getNextFireTime() SHALL return a timestamp that is: (1) strictly after "after", (2) aligned to the interval from startAt (or epoch if startAt is null), (3) before endAt if endAt is specified.

**Validates: Requirements 10.3**

### Property 11: OnceTrigger nextFireTime 正确性

*For any* OnceTrigger with fireAt and *for any* "after" timestamp, getNextFireTime() SHALL return fireAt if after < fireAt, and null if after >= fireAt.

**Validates: Requirements 10.4**

### Property 12: CronExpression nextFireTime 有效性

*For any* valid CronExpression and *for any* "after" timestamp, if nextFireTime() returns a non-null result, that result SHALL: (1) be strictly after "after", (2) match the cron expression's field constraints (second, minute, hour, dayOfMonth, month, dayOfWeek).

**Validates: Requirements 11.5**

### Property 13: ScheduledJob 验证

*For any* blank name, constructing a ScheduledJob SHALL throw IllegalArgumentException. *For any* negative executionCount or failureCount, construction SHALL throw.

**Validates: Requirements 12.1**

### Property 14: ChannelManager 注册/获取一致性

*For any* Channel, after registering it with ChannelManager, get(channel.name) SHALL return the same channel. *For any* name not registered, get(name) SHALL return null. list() SHALL return all registered channels.

**Validates: Requirements 16.2, 16.3**

### Property 15: MessageRouter 规则匹配

*For any* set of RoutingRules and *for any* IncomingMessage, the MessageRouter SHALL invoke the handler of every rule whose condition returns true for that message, and SHALL NOT invoke handlers of rules whose condition returns false.

**Validates: Requirements 17.3, 17.4**

### Property 16: MessageFilters 正确性

*For any* IncomingMessage, privateOnly() SHALL return true iff isPrivate == true. mentionedOnly() SHALL return true iff isMentioned == true. channel(name) SHALL return true iff message.channel == name. fromUser(id) SHALL return true iff message.sender.id == id. contains(keyword) SHALL return true iff message.content contains keyword (case-insensitive). startsWith(prefix) SHALL return true iff message.content starts with prefix.

**Validates: Requirements 18.1, 18.2, 18.3**

### Property 17: MessageChunker 遵循平台限制

*For any* content string and *for any* ChannelType, MessageChunker.chunk() SHALL return a list where: (1) each chunk's length is within the platform limit, (2) concatenating all chunks equals the original content, (3) if the original content is within the limit, the list has exactly one element.

**Validates: Requirements 19.3, 19.4, 19.5**

### Property 18: InMemoryChannel 发送/接收一致性

*For any* sequence of send() calls on InMemoryChannel, getSentMessages() SHALL return all sent messages in order. *For any* sequence of inject() calls, receive() flow SHALL emit all injected messages.

**Validates: Requirements 20.2, 20.3, 20.4, 20.5**

## Error Handling

### everflow-workflow 异常

- `IllegalArgumentException` — WorkflowDefinition/StepDefinition 参数校验失败、DAG 构建失败（环检测、依赖不存在）
- `IllegalStateException` — 工作流状态转换非法
- `WorkflowException` — 工作流执行失败（继承 EverflowException）

```kotlin
class WorkflowException(
    val workflowId: String,
    message: String,
    cause: Throwable? = null,
) : EverflowException(
    ErrorCode.WORKFLOW_ERROR,
    message,
    cause,
    metadata = mapOf("workflowId" to workflowId),
)
```

### everflow-scheduler 异常

- `IllegalArgumentException` — CronExpression 解析失败、ScheduledJob 参数校验失败
- `NotFoundException` — 调度任务不存在

### everflow-channel 异常

- `SendResult.Failure` — 消息发送失败时返回，不抛异常
- `NotFoundException` — 通道不存在

## Testing Strategy

### 测试框架

- **Kotest 5.9.1** — FunSpec 风格，中文测试名
- **Kotest Property Testing** — `kotest-property` 用于属性测试
- **kotlinx-coroutines-test** — 用于测试协程
- **MockK** — 用于 mock Phase 2 接口（SessionManager、Agent 等）

### 双轨测试策略

**单元测试（Unit Tests）**：验证具体示例、边界条件、错误场景
**属性测试（Property-Based Tests）**：使用 `arbitrary { }` DSL（不使用 `Arb.xxx().filter {}`），每个属性至少 100 次迭代

### 测试文件规划

| 模块 | 测试文件 | 覆盖内容 | 测试类型 |
|------|---------|---------|---------|
| everflow-workflow | `model/WorkflowModelsTest.kt` | WorkflowDefinition、StepDefinition、InputDefinition 值对象 | 单元 + 属性 |
| everflow-workflow | `dag/DAGBuilderTest.kt` | DAG 构建、验证、拓扑排序、并行分组 | 单元 + 属性 |
| everflow-workflow | `eval/ConditionEvaluatorTest.kt` | 条件求值、变量插值 | 单元 + 属性 |
| everflow-workflow | `parser/YamlWorkflowParserTest.kt` | YAML 解析、打印、往返一致性 | 单元 + 属性 |
| everflow-workflow | `engine/WorkflowExecutorTest.kt` | 工作流执行、失败策略、事件发布 | 单元 |
| everflow-scheduler | `model/SchedulerModelsTest.kt` | ScheduledJob、JobConfig、JobResult 值对象 | 单元 + 属性 |
| everflow-scheduler | `trigger/TriggerTest.kt` | CronTrigger、IntervalTrigger、OnceTrigger、EventTrigger | 单元 + 属性 |
| everflow-scheduler | `cron/CronExpressionTest.kt` | Cron 表达式解析、nextFireTime 计算 | 单元 + 属性 |
| everflow-scheduler | `impl/DefaultSchedulerTest.kt` | 调度器注册/取消/暂停/恢复/触发 | 单元 |
| everflow-channel | `model/ChannelModelsTest.kt` | OutgoingMessage、IncomingMessage、Sender 等值对象 | 单元 |
| everflow-channel | `memory/InMemoryChannelTest.kt` | 内存通道发送/接收/注入 | 单元 + 属性 |
| everflow-channel | `api/DefaultChannelManagerTest.kt` | 通道注册/获取/发送/广播 | 单元 + 属性 |
| everflow-channel | `router/MessageRouterTest.kt` | 路由规则匹配、多规则处理 | 单元 + 属性 |
| everflow-channel | `filter/MessageFiltersTest.kt` | 各过滤器正确性 | 单元 + 属性 |
| everflow-channel | `format/MessageChunkerTest.kt` | 消息分块、平台限制 | 单元 + 属性 |
