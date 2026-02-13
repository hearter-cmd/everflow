# Requirements Document

## Introduction

Everflow Phase 3: 编排与调度。本阶段新增 3 个 Gradle 模块（`everflow-workflow`、`everflow-scheduler`、`everflow-channel`），建立 DAG 工作流引擎、Cron 调度系统和多通道通信基础设施。

本需求聚焦 P0 优先级：工作流模块的完整 DAG 构建/验证/执行引擎、调度模块的 Cron 表达式解析与调度器核心、通道模块的通道接口与消息路由。不包含分布式工作流特性、真实平台通道实现（Discord/Telegram/Slack）、DM 配对系统、聊天命令、Gateway/WebSocket 服务器等，这些留待后续阶段。

注意：Phase 2（everflow-task、everflow-agent）尚未实现。Phase 3 依赖 Phase 2 接口，测试中使用 mock/stub 实现。

所有代码遵循项目三条铁律：DDD 架构、编码规范（KDoc、命名、线程安全、防御性编程）、正确的设计模式。不依赖任何框架（无 Spring 依赖），纯 Kotlin 实现。

## Glossary

- **WorkflowDefinition**: 工作流定义值对象，包含名称、步骤列表、变量、输入定义、超时、失败策略
- **StepDefinition**: 步骤定义值对象，包含 ID、名称、Agent、任务、依赖、条件、超时、重试、输出变量
- **InputDefinition**: 输入定义值对象，包含名称、类型、描述、是否必填、默认值
- **FailureStrategy**: 失败策略枚举（STOP、CONTINUE、RETRY、ROLLBACK）
- **WorkflowState**: 工作流状态枚举（CREATED、PENDING、RUNNING、PAUSED、COMPLETED、FAILED、CANCELLED）
- **StepState**: 步骤状态枚举（PENDING、READY、RUNNING、COMPLETED、FAILED、SKIPPED、CANCELLED）
- **WorkflowResult**: 工作流执行结果值对象
- **StepResult**: 步骤执行结果值对象
- **WorkflowStatus**: 工作流运行时状态值对象
- **DAG**: 有向无环图，管理步骤间的依赖关系
- **DAGBuilder**: DAG 构建器，链式 API 构建 DAG
- **DAGValidator**: DAG 验证器，验证图的合法性
- **ValidationResult**: 验证结果密封接口（Valid、Invalid）
- **WorkflowEngine**: 工作流引擎接口，执行工作流定义
- **WorkflowExecutor**: 工作流执行器，按 DAG 分组顺序执行步骤
- **ConditionEvaluator**: 条件求值器，解析简单条件表达式
- **VariableInterpolator**: 变量插值器，替换 ${xxx} 占位符
- **WorkflowParser**: 工作流解析器接口，从 YAML/JSON 解析工作流定义
- **YamlWorkflowParser**: YAML 工作流解析器实现
- **Scheduler**: 调度器接口，管理定时任务的调度与执行
- **ScheduledJob**: 定时任务值对象
- **JobType**: 任务类型枚举（WORKFLOW、AGENT_TASK、HEARTBEAT、CUSTOM）
- **JobState**: 任务状态枚举（IDLE、SCHEDULED、RUNNING、PAUSED、DISABLED）
- **JobConfig**: 任务配置值对象
- **JobResult**: 任务执行结果值对象
- **Trigger**: 触发器接口，计算下次触发时间
- **CronTrigger**: Cron 触发器，基于 Cron 表达式
- **IntervalTrigger**: 间隔触发器，固定间隔触发
- **OnceTrigger**: 一次性触发器
- **EventTrigger**: 事件触发器，匹配特定事件
- **CronExpression**: Cron 表达式解析器，支持 5 字段和 6 字段格式
- **DefaultScheduler**: 默认调度器实现，基于 tick 轮询
- **Channel**: 通道接口，定义消息收发能力
- **ChannelType**: 通道类型枚举
- **OutgoingMessage**: 发送消息值对象
- **IncomingMessage**: 接收消息值对象
- **Sender**: 发送者值对象
- **MessageFormat**: 消息格式枚举（PLAIN、MARKDOWN、HTML）
- **Attachment**: 附件值对象
- **Embed**: 嵌入内容值对象
- **SendResult**: 发送结果密封接口（Success、Failure）
- **ChannelManager**: 通道管理器，管理多通道的注册、发送、广播
- **MessageRouter**: 消息路由器，基于规则分发消息
- **RoutingRule**: 路由规则值对象
- **MessageFilters**: 消息过滤器工具集
- **MessageFormatter**: 消息格式化器接口
- **MessageChunker**: 消息分块器，按平台限制拆分长消息
- **InMemoryChannel**: 内存通道实现，用于测试

## Requirements

### Requirement 1: Gradle 模块结构与构建配置

**User Story:** 作为开发者，我需要 3 个新 Gradle 模块，使 Phase 3 代码按限界上下文组织并正确构建。

#### Acceptance Criteria

1. THE Build_System SHALL include 3 new modules in settings.gradle.kts: everflow-workflow, everflow-scheduler, everflow-channel
2. WHEN everflow-workflow module is built, THE Build_System SHALL resolve dependencies on everflow-core, everflow-task (api), everflow-agent (api), kotlinx-serialization, and kaml
3. WHEN everflow-scheduler module is built, THE Build_System SHALL resolve dependencies on everflow-core, everflow-task (api), and everflow-workflow (api)
4. WHEN everflow-channel module is built, THE Build_System SHALL resolve dependencies on everflow-core
5. WHEN any module's tests are executed, THE Build_System SHALL provide kotest-runner, kotest-assertions, kotest-property, mockk, and coroutines-test as test dependencies

### Requirement 2: 工作流定义模型（everflow-workflow 核心模型）

**User Story:** 作为开发者，我需要完整的工作流定义模型，使工作流可被声明式配置和管理。

#### Acceptance Criteria

1. THE WorkflowDefinition data class SHALL contain fields: name (String), description (String), version (String, default "1.0"), steps (List<StepDefinition>), variables (Map<String, String>), inputs (List<InputDefinition>), timeout (Long, default 3600000), onFailure (FailureStrategy, default STOP), with init validation requiring name to be non-blank and steps to be non-empty
2. THE StepDefinition data class SHALL contain fields: id (String), name (String), agent (String), task (String), dependsOn (List<String>), condition (String?), timeout (Long, default 300000), retries (Int, default 0), outputVar (String?), optional (Boolean, default false), with init validation requiring id and name to be non-blank
3. THE InputDefinition data class SHALL contain fields: name (String), type (String, default "string"), description (String), required (Boolean, default true), default (String?)
4. THE FailureStrategy enum SHALL define exactly 4 values: STOP, CONTINUE, RETRY, ROLLBACK

### Requirement 3: 工作流状态与结果模型

**User Story:** 作为开发者，我需要工作流状态和结果模型，使工作流执行过程可被精确跟踪。

#### Acceptance Criteria

1. THE WorkflowState enum SHALL define exactly 7 values: CREATED, PENDING, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED
2. THE StepState enum SHALL define exactly 7 values: PENDING, READY, RUNNING, COMPLETED, FAILED, SKIPPED, CANCELLED
3. THE WorkflowResult data class SHALL contain fields: workflowId (String), success (Boolean), stepResults (Map<String, StepResult>), outputs (Map<String, String>), duration (Long), error (String?)
4. THE StepResult data class SHALL contain fields: stepId (String), success (Boolean), output (String?), error (String?), duration (Long), agentId (String?)
5. THE WorkflowStatus data class SHALL contain fields: workflowId (String), state (WorkflowState), currentSteps (Set<String>), completedSteps (Set<String>), failedSteps (Set<String>), progress (Double)

### Requirement 4: DAG 构建与验证

**User Story:** 作为开发者，我需要 DAG 构建器和验证器，使工作流步骤间的依赖关系可被正确建模和验证。

#### Acceptance Criteria

1. THE DAG data class SHALL contain nodes (Set<String>) and edges (Map<String, Set<String>>), and provide functions: getStartNodes(), getDependencies(nodeId), getDependents(nodeId), getParallelGroups(), topologicalSort()
2. THE DAGBuilder SHALL support addStep(stepId, dependsOn) with fluent API and build() that returns a validated DAG
3. WHEN DAGBuilder.build() is called with steps referencing non-existent dependencies, THE DAGBuilder SHALL throw IllegalArgumentException
4. WHEN DAGBuilder.build() is called with steps forming a cycle, THE DAGBuilder SHALL throw IllegalArgumentException
5. THE DAGValidator SHALL validate a DAG and return ValidationResult (Valid or Invalid with error list)
6. THE DAGValidator SHALL detect: missing start nodes, cycles, and isolated nodes (nodes with no edges in a multi-node graph that are not start nodes)
7. WHEN topologicalSort() is called on a valid DAG, THE DAG SHALL return a list where for every edge (A→B), A appears before B
8. WHEN getParallelGroups() is called, THE DAG SHALL return groups where tasks in the same group have no dependencies on each other, and groups are ordered by dependency depth
9. WHEN getStartNodes() is called, THE DAG SHALL return all nodes with no incoming edges

### Requirement 5: 工作流引擎

**User Story:** 作为开发者，我需要工作流引擎来执行工作流定义，支持并行/串行执行、条件评估和变量插值。

#### Acceptance Criteria

1. THE WorkflowEngine interface SHALL define functions: execute(definition, inputs) → WorkflowResult, getStatus(workflowId) → WorkflowStatus?, pause(workflowId), resume(workflowId), cancel(workflowId), events() → Flow<Event>
2. THE WorkflowEngine SHALL implement the Lifecycle interface for start/stop management
3. WHEN execute is called, THE WorkflowExecutor SHALL build a DAG from the workflow steps, then execute groups in topological order, running steps within the same group in parallel
4. WHEN a step has a condition, THE WorkflowExecutor SHALL evaluate the condition using ConditionEvaluator and skip the step if the condition evaluates to false
5. WHEN a step completes successfully with an outputVar, THE WorkflowExecutor SHALL store the step output in the variable pool under the outputVar name
6. WHEN a step fails and the workflow's onFailure is STOP, THE WorkflowExecutor SHALL cancel remaining steps and mark the workflow as FAILED
7. WHEN a step fails and the workflow's onFailure is CONTINUE, THE WorkflowExecutor SHALL skip dependent steps and continue with independent steps
8. WHEN execute is called, THE WorkflowEngine SHALL publish WorkflowStartedEvent at the beginning and WorkflowCompletedEvent at the end
9. WHEN a step starts execution, THE WorkflowEngine SHALL publish StepStartedEvent
10. WHEN a step completes or fails, THE WorkflowEngine SHALL publish StepCompletedEvent or StepFailedEvent

### Requirement 6: 条件求值器

**User Story:** 作为开发者，我需要条件求值器来评估步骤执行条件，使工作流可以根据运行时变量动态决定步骤执行。

#### Acceptance Criteria

1. THE ConditionEvaluator SHALL support expressions in the format: ${variable} == "value" and ${variable} != "value"
2. WHEN evaluate(condition, variables) is called with a condition that evaluates to true, THE ConditionEvaluator SHALL return true
3. WHEN evaluate(condition, variables) is called with a condition that evaluates to false, THE ConditionEvaluator SHALL return false
4. WHEN evaluate is called with a condition referencing an undefined variable, THE ConditionEvaluator SHALL return false

### Requirement 7: 变量插值器

**User Story:** 作为开发者，我需要变量插值器来替换模板中的占位符，使工作流步骤可以引用其他步骤的输出。

#### Acceptance Criteria

1. THE VariableInterpolator SHALL scan input strings for ${xxx} placeholders and replace them with corresponding values from the variable pool
2. WHEN a placeholder references an existing variable, THE VariableInterpolator SHALL replace the placeholder with the variable value
3. WHEN a placeholder references a non-existent variable, THE VariableInterpolator SHALL leave the placeholder unchanged
4. WHEN the input string contains no placeholders, THE VariableInterpolator SHALL return the input string unchanged

### Requirement 8: 工作流 YAML 解析

**User Story:** 作为开发者，我需要从 YAML 文件解析工作流定义，使工作流可以用声明式配置文件定义。

#### Acceptance Criteria

1. THE WorkflowParser interface SHALL define a function: parse(content: String) → WorkflowDefinition
2. THE YamlWorkflowParser SHALL parse valid YAML content into a WorkflowDefinition with all fields correctly mapped
3. WHEN invalid YAML content is provided, THE YamlWorkflowParser SHALL throw a descriptive parse exception
4. THE WorkflowPrinter SHALL format a WorkflowDefinition back into valid YAML content
5. FOR ALL valid WorkflowDefinition objects, parsing the printed YAML content SHALL produce an equivalent WorkflowDefinition (round-trip property)

### Requirement 9: 工作流事件

**User Story:** 作为开发者，我需要工作流事件通过 EventBus 发布，使系统各组件可以解耦监听工作流执行状态。

#### Acceptance Criteria

1. THE StepStartedEvent SHALL contain fields: workflowId, stepId, stepName
2. THE StepCompletedEvent SHALL contain fields: workflowId, stepId, stepName, success, duration
3. THE StepFailedEvent SHALL contain fields: workflowId, stepId, stepName, error
4. ALL workflow events SHALL extend BaseEvent and be publishable via EventBus

### Requirement 10: 触发器模型（everflow-scheduler 核心模型）

**User Story:** 作为开发者，我需要触发器抽象来定义不同的调度策略，使定时任务可以灵活配置触发方式。

#### Acceptance Criteria

1. THE Trigger interface SHALL define functions: getNextFireTime(after: Instant, timezone: TimeZone) → Instant? and shouldFire(now: Instant) → Boolean
2. THE CronTrigger data class SHALL contain fields: expression (CronExpression), timezone (TimeZone, default UTC), and implement Trigger by delegating to CronExpression
3. THE IntervalTrigger data class SHALL contain fields: intervalMs (Long), startAt (Instant?), endAt (Instant?), and implement Trigger by calculating next fire time based on interval
4. THE OnceTrigger data class SHALL contain fields: fireAt (Instant), and implement Trigger by returning fireAt if after < fireAt, null otherwise
5. THE EventTrigger data class SHALL contain fields: eventType (String), filter (Map<String, String>), and provide a matches(event: Event) function

### Requirement 11: CronExpression 解析器

**User Story:** 作为开发者，我需要 Cron 表达式解析器来解析和计算 Cron 调度时间，使定时任务可以使用标准 Cron 语法配置。

#### Acceptance Criteria

1. THE CronExpression SHALL support 5-field format (minute hour dayOfMonth month dayOfWeek) and 6-field format (second minute hour dayOfMonth month dayOfWeek)
2. THE CronExpression SHALL support special characters: * (any), ? (any for day fields), - (range), comma (list), / (step)
3. WHEN CronExpression.parse(expression) is called with a valid expression, THE CronExpression SHALL return a parsed CronExpression instance
4. WHEN CronExpression.parse(expression) is called with an invalid expression, THE CronExpression SHALL throw IllegalArgumentException with a descriptive message
5. WHEN nextFireTime(after, timezone) is called, THE CronExpression SHALL return the next matching timestamp after the given time, or null if no match exists within a reasonable search window
6. THE CronExpression SHALL correctly handle: "0 * * * *" (every hour), "*/5 * * * *" (every 5 minutes), "0 9 * * 1-5" (weekdays at 9am), "0 0 1 * *" (first of month)

### Requirement 12: 定时任务模型

**User Story:** 作为开发者，我需要定时任务模型来描述调度任务的完整配置和状态。

#### Acceptance Criteria

1. THE ScheduledJob data class SHALL contain fields: id (String), name (String), description (String), trigger (Trigger), jobType (JobType), config (JobConfig), enabled (Boolean, default true), state (JobState, default IDLE), lastExecutedAt (Instant?), nextExecuteAt (Instant?), executionCount (Int, default 0), failureCount (Int, default 0), with init validation requiring name to be non-blank
2. THE JobType enum SHALL define exactly 4 values: WORKFLOW, AGENT_TASK, HEARTBEAT, CUSTOM
3. THE JobState enum SHALL define exactly 5 values: IDLE, SCHEDULED, RUNNING, PAUSED, DISABLED
4. THE JobConfig data class SHALL contain fields: workflowName (String?), agentName (String?), task (String?), inputs (Map<String, String>), timeout (Long, default 300000), retryOnFailure (Boolean, default false), retryDelay (Long, default 60000)
5. THE JobResult data class SHALL contain fields: jobId (String), success (Boolean), output (String?), error (String?), duration (Long), triggeredAt (Instant), completedAt (Instant)

### Requirement 13: 调度器

**User Story:** 作为开发者，我需要调度器来管理定时任务的注册、触发和执行，使系统可以按计划自动执行工作流和任务。

#### Acceptance Criteria

1. THE Scheduler interface SHALL extend Lifecycle and define functions: schedule(job: ScheduledJob) → String, cancel(jobId: String), trigger(jobId: String), pause(jobId: String), resume(jobId: String), getJob(jobId: String) → ScheduledJob?, listJobs() → List<ScheduledJob>, events() → Flow<Event>
2. THE DefaultScheduler SHALL use tick-based polling with configurable interval (default 1000ms) to check for due jobs
3. WHEN a job's trigger.shouldFire(now) returns true, THE DefaultScheduler SHALL execute the job asynchronously and update lastExecutedAt, nextExecuteAt, and executionCount
4. WHEN a job execution fails, THE DefaultScheduler SHALL increment failureCount and publish JobFailedEvent
5. WHEN schedule(job) is called, THE DefaultScheduler SHALL store the job, calculate nextExecuteAt, and publish JobScheduledEvent
6. WHEN cancel(jobId) is called, THE DefaultScheduler SHALL remove the job and publish JobCancelledEvent
7. WHEN pause(jobId) is called, THE DefaultScheduler SHALL set the job state to PAUSED
8. WHEN resume(jobId) is called on a PAUSED job, THE DefaultScheduler SHALL set the job state to SCHEDULED and recalculate nextExecuteAt

### Requirement 14: 调度器事件

**User Story:** 作为开发者，我需要调度器事件通过 EventBus 发布，使系统各组件可以解耦监听调度状态变化。

#### Acceptance Criteria

1. THE JobScheduledEvent SHALL contain fields: jobId, jobName, nextExecuteAt
2. THE JobStartedEvent SHALL contain fields: jobId, jobName, triggeredAt
3. THE JobCompletedEvent SHALL contain fields: jobId, jobName, success, duration
4. THE JobFailedEvent SHALL contain fields: jobId, jobName, error
5. THE JobCancelledEvent SHALL contain fields: jobId, jobName
6. ALL scheduler events SHALL extend BaseEvent and be publishable via EventBus

### Requirement 15: 通道接口与消息模型（everflow-channel 核心）

**User Story:** 作为开发者，我需要通道抽象和消息模型，使系统可以通过统一接口与不同通信平台交互。

#### Acceptance Criteria

1. THE Channel interface SHALL extend Lifecycle and define properties: name (String), type (ChannelType), isConnected (Boolean), and functions: send(message: OutgoingMessage) → SendResult, sendTo(target: String, message: OutgoingMessage) → SendResult, receive() → Flow<IncomingMessage>, react(messageId: String, emoji: String), edit(messageId: String, newContent: String), delete(messageId: String)
2. THE ChannelType enum SHALL define values: DISCORD, TELEGRAM, SLACK, WHATSAPP, HTTP, WEBHOOK, CONSOLE, WEBSOCKET, CUSTOM
3. THE OutgoingMessage data class SHALL contain fields: content (String), format (MessageFormat, default PLAIN), replyTo (String?), attachments (List<Attachment>), embeds (List<Embed>), metadata (Map<String, String>)
4. THE IncomingMessage data class SHALL contain fields: id (String), channel (String), sender (Sender), content (String), isPrivate (Boolean), isMentioned (Boolean), replyTo (String?), attachments (List<Attachment>), timestamp (Instant), raw (Any?)
5. THE Sender data class SHALL contain fields: id (String), name (String), displayName (String?), isBot (Boolean, default false), avatar (String?)
6. THE MessageFormat enum SHALL define exactly 3 values: PLAIN, MARKDOWN, HTML
7. THE Attachment data class SHALL contain fields: type (AttachmentType), name (String), url (String?), data (ByteArray?), mimeType (String?)
8. THE AttachmentType enum SHALL define exactly 4 values: IMAGE, FILE, AUDIO, VIDEO
9. THE Embed data class SHALL contain fields: title (String?), description (String?), url (String?), color (Int?), fields (List<EmbedField>), thumbnail (String?), image (String?), footer (String?), timestamp (Instant?)
10. THE EmbedField data class SHALL contain fields: name (String), value (String), inline (Boolean, default false)
11. THE SendResult sealed interface SHALL define exactly 2 subtypes: Success (data class with messageId: String, timestamp: Instant) and Failure (data class with error: String, code: String?, retryable: Boolean)

### Requirement 16: 通道管理器

**User Story:** 作为开发者，我需要通道管理器来统一管理多个通道的注册、发送和广播。

#### Acceptance Criteria

1. THE ChannelManager SHALL implement Lifecycle and define functions: register(channel: Channel), get(name: String) → Channel?, list() → List<Channel>, send(channelName: String, message: OutgoingMessage) → SendResult, broadcast(message: OutgoingMessage) → Map<String, SendResult>, receiveAll() → Flow<IncomingMessage>
2. WHEN register(channel) is called, THE ChannelManager SHALL store the channel and make it retrievable by name
3. WHEN get(name) is called with an unregistered name, THE ChannelManager SHALL return null
4. WHEN send(channelName, message) is called with a registered channel, THE ChannelManager SHALL delegate to the channel's send function
5. WHEN broadcast(message) is called, THE ChannelManager SHALL send the message to all registered channels and return a map of channel name to SendResult
6. WHEN receiveAll() is called, THE ChannelManager SHALL merge the receive flows of all registered channels

### Requirement 17: 消息路由器

**User Story:** 作为开发者，我需要消息路由器来根据规则自动分发接收到的消息，使消息处理逻辑可被声明式配置。

#### Acceptance Criteria

1. THE MessageRouter SHALL define functions: addRule(rule: RoutingRule), removeRule(name: String), start(channelManager: ChannelManager), stop()
2. THE RoutingRule data class SHALL contain fields: name (String), condition (predicate on IncomingMessage), handler (suspend function on IncomingMessage)
3. WHEN a message is received and matches a rule's condition, THE MessageRouter SHALL invoke the rule's handler
4. WHEN a message matches multiple rules, THE MessageRouter SHALL invoke all matching rules' handlers

### Requirement 18: 消息过滤器

**User Story:** 作为开发者，我需要预定义的消息过滤器，使路由规则可以方便地过滤消息。

#### Acceptance Criteria

1. THE MessageFilters object SHALL provide filter functions: privateOnly() → predicate, mentionedOnly() → predicate, channel(name: String) → predicate, fromUser(id: String) → predicate, contains(keyword: String) → predicate, startsWith(prefix: String) → predicate
2. WHEN privateOnly() filter is applied, THE filter SHALL return true only for messages with isPrivate == true
3. WHEN contains(keyword) filter is applied, THE filter SHALL return true only for messages whose content contains the keyword (case-insensitive)

### Requirement 19: 消息格式化与分块

**User Story:** 作为开发者，我需要消息格式化器和分块器，使长消息可以按平台限制正确拆分和格式化。

#### Acceptance Criteria

1. THE MessageFormatter interface SHALL define a function: format(message: OutgoingMessage, channelType: ChannelType) → String
2. THE MessageChunker SHALL define a function: chunk(content: String, channelType: ChannelType) → List<String>
3. WHEN chunk is called with content exceeding the platform limit, THE MessageChunker SHALL split the content into chunks each within the platform limit
4. WHEN chunk is called with content within the platform limit, THE MessageChunker SHALL return a single-element list containing the original content
5. THE MessageChunker SHALL respect platform-specific limits: Discord (2000 chars), Telegram (4096 chars), Slack (40000 chars), default (4096 chars)

### Requirement 20: 内存通道（测试用）

**User Story:** 作为开发者，我需要内存通道实现用于测试，使通道相关功能可以在无外部依赖的情况下被验证。

#### Acceptance Criteria

1. THE InMemoryChannel SHALL implement Channel interface with type CUSTOM
2. THE InMemoryChannel SHALL store sent messages in an internal list accessible via getSentMessages()
3. THE InMemoryChannel SHALL support inject(message: IncomingMessage) to simulate incoming messages
4. WHEN send is called, THE InMemoryChannel SHALL add the message to the sent list and return SendResult.Success
5. WHEN receive() is called, THE InMemoryChannel SHALL return a Flow that emits injected messages

### Requirement 21: 通道事件

**User Story:** 作为开发者，我需要通道事件通过 EventBus 发布，使系统各组件可以解耦监听通道状态变化。

#### Acceptance Criteria

1. THE MessageReceivedEvent SHALL contain fields: channelName, messageId, senderId, content
2. THE MessageSentEvent SHALL contain fields: channelName, messageId, content
3. THE ChannelConnectedEvent SHALL contain fields: channelName, channelType
4. THE ChannelDisconnectedEvent SHALL contain fields: channelName, channelType, reason
5. ALL channel events SHALL extend BaseEvent and be publishable via EventBus
