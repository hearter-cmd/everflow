# Requirements Document

## Introduction

Everflow Phase 2: Agent系统。本阶段新增 2 个 Gradle 模块（`everflow-task`、`everflow-agent`），建立任务状态机、任务管理、依赖图、取消传播机制，以及 Agent 规格定义、工厂、会话管理、执行引擎、委托服务和内置 Agent 注册。

本需求聚焦 P0 优先级：任务模块的完整状态机与管理器、Agent 模块的核心接口与执行引擎。不包含分布式特性（主节点规划、跨机器通信）、LSP 工具集成、AST-Grep、上下文注入系统等，这些留待后续阶段。

所有代码遵循项目三条铁律：DDD 架构、编码规范（KDoc、命名、线程安全、防御性编程）、正确的设计模式。不依赖任何框架（无 Spring 依赖），纯 Kotlin 实现。

## Glossary

- **Task**: 任务实体，包含 ID、名称、状态、优先级、依赖关系等
- **TaskState**: 任务状态枚举（9 种状态：PENDING、QUEUED、ASSIGNED、RUNNING、WAITING_DEPENDENCY、PAUSED、COMPLETED、FAILED、TIMED_OUT、CANCELLED）
- **TaskPriority**: 任务优先级枚举（6 级：LOWEST、LOW、NORMAL、HIGH、HIGHEST、CRITICAL）
- **TaskDefinition**: 任务定义值对象，用于创建任务实例的输入模型
- **TaskMetadata**: 任务元数据值对象，包含超时、重试、标签等
- **TaskResult**: 任务结果密封接口（Success、Failure、Cancelled）
- **TaskStateMachine**: 任务状态机，管理合法状态转换
- **TaskManager**: 任务管理器，管理任务的创建、状态更新、完成、取消、重试
- **TaskQueue**: 任务队列接口
- **PriorityTaskQueue**: 优先级任务队列实现
- **DependencyGraph**: 依赖图，支持环检测、拓扑排序、并行分组
- **TaskFilter**: 任务查询过滤器
- **TaskEvent**: 任务事件（TaskCreatedEvent、TaskStateChangedEvent、TaskAssignedEvent、TaskCompletedEvent）
- **CancellationToken**: 取消令牌，支持父子传播
- **CancellationReason**: 取消原因枚举
- **Agent**: Agent 核心接口，执行任务并返回结果
- **AgentSpec**: Agent 规格定义值对象，声明式配置
- **AgentRole**: Agent 角色枚举（COORDINATOR、SPECIALIST、ADVISOR、EXECUTOR）
- **AgentState**: Agent 状态枚举
- **AgentContext**: Agent 执行上下文值对象
- **AgentResult**: Agent 执行结果密封接口（Success、Error）
- **AgentFactory**: Agent 工厂接口，根据规格创建 Agent 实例
- **AgentSession**: Agent 会话接口
- **SessionManager**: 会话管理器，管理会话的创建、执行、等待、关闭
- **SessionState**: 会话状态枚举
- **SessionResult**: 会话结果值对象
- **SessionOptions**: 会话选项值对象
- **AgentExecutor**: Agent 执行引擎接口
- **AgentLoop**: Agent 循环实现（LLM 调用 → 工具执行 → 再调用）
- **DelegationService**: 委托服务，允许 Agent 将子任务分配给另一个 Agent
- **DelegateTask**: 委托任务定义值对象
- **DelegateResult**: 委托结果值对象
- **BuiltinAgents**: 内置 Agent 规格集合（sisyphus、oracle、developer、researcher、tester、reporter）
- **ToolPolicy**: 工具权限策略值对象（Agent 级别）

## Requirements

### Requirement 1: Gradle 模块结构与构建配置

**User Story:** 作为开发者，我需要 2 个新 Gradle 模块，使 Phase 2 代码按限界上下文组织并正确构建。

#### Acceptance Criteria

1. THE Build_System SHALL include 2 new modules in settings.gradle.kts: everflow-task, everflow-agent
2. WHEN everflow-task module is built, THE Build_System SHALL resolve dependencies on everflow-core
3. WHEN everflow-agent module is built, THE Build_System SHALL resolve dependencies on everflow-core, everflow-llm, everflow-tools, everflow-memory, everflow-task
4. WHEN any module's tests are executed, THE Build_System SHALL provide kotest-runner, kotest-assertions, kotest-property, mockk, and coroutines-test as test dependencies

### Requirement 2: 任务状态与优先级模型（everflow-task 核心模型）

**User Story:** 作为开发者，我需要完整的任务状态和优先级定义，使任务生命周期可被精确管理。

#### Acceptance Criteria

1. THE TaskState enum SHALL define exactly 10 values: PENDING, QUEUED, ASSIGNED, RUNNING, WAITING_DEPENDENCY, PAUSED, COMPLETED, FAILED, CANCELLED, TIMED_OUT
2. THE TaskPriority enum SHALL define exactly 6 values with numeric levels: LOWEST(1), LOW(2), NORMAL(3), HIGH(4), HIGHEST(5), CRITICAL(6)
3. THE TaskPriority SHALL implement Comparable, ordering by level ascending (LOWEST < CRITICAL)

### Requirement 3: 任务定义与实体模型

**User Story:** 作为开发者，我需要任务定义和实体模型，使任务可被创建、跟踪和管理。

#### Acceptance Criteria

1. THE TaskDefinition SHALL contain fields: name (String), description (String), priority (TaskPriority, default NORMAL), requiredCapabilities (Set<String>), dependencies (Set<String>), timeout (Long, default 1800000), maxRetries (Int, default 0), metadata (Map<String, String>), tags (Set<String>), with init validation requiring name to be non-blank
2. THE Task data class SHALL contain fields: id (String), name (String), description (String), state (TaskState), priority (TaskPriority), createdAt (Instant), startedAt (Instant?), completedAt (Instant?), metadata (TaskMetadata), dependencies (Set<String>), requiredCapabilities (Set<String>)
3. THE TaskMetadata SHALL contain fields: timeout (Long), maxRetries (Int), retryCount (Int), customData (Map<String, String>), tags (Set<String>), assignedAgent (String?), workflowId (String?), parentTaskId (String?)
4. WHEN TaskDefinition.createTask() is called, THE TaskDefinition SHALL produce a Task with state PENDING, auto-generated ID, and current timestamp as createdAt

### Requirement 4: 任务结果模型

**User Story:** 作为开发者，我需要结构化的任务结果类型，使任务完成状态可被精确表达。

#### Acceptance Criteria

1. THE TaskResult sealed interface SHALL define exactly 3 subtypes: Success (data class with taskId, duration, output, agentId, artifacts), Failure (data class with taskId, duration, error, errorCode, retryable, agentId), Cancelled (data class with taskId, duration, reason)
2. THE Artifact data class SHALL contain fields: type (ArtifactType enum: FILE, COMMIT, REPORT, LOG, OTHER), path (String), description (String?)

### Requirement 5: 任务状态机

**User Story:** 作为开发者，我需要一个严格的任务状态机，确保所有状态转换合法且副作用正确执行。

#### Acceptance Criteria

1. THE TaskStateMachine SHALL define the following legal transitions: PENDING→{QUEUED, CANCELLED}, QUEUED→{ASSIGNED, CANCELLED}, ASSIGNED→{RUNNING, QUEUED, CANCELLED}, RUNNING→{COMPLETED, FAILED, PAUSED, TIMED_OUT, CANCELLED}, PAUSED→{RUNNING, CANCELLED}, FAILED→{QUEUED}, TIMED_OUT→{QUEUED}, COMPLETED→{}, CANCELLED→{}
2. WHEN canTransition(from, to) is called with a legal transition, THE TaskStateMachine SHALL return true
3. WHEN canTransition(from, to) is called with an illegal transition, THE TaskStateMachine SHALL return false
4. WHEN transition(task, toState) is called with a legal transition, THE TaskStateMachine SHALL return a new Task with the updated state
5. WHEN transition(task, toState) is called with an illegal transition, THE TaskStateMachine SHALL throw IllegalStateException
6. WHEN transition moves a task to RUNNING, THE TaskStateMachine SHALL set startedAt to current timestamp
7. WHEN transition moves a task to COMPLETED, FAILED, CANCELLED, or TIMED_OUT, THE TaskStateMachine SHALL set completedAt to current timestamp
8. THE TaskStateMachine SHALL correctly identify terminal states: COMPLETED and CANCELLED
9. THE TaskStateMachine SHALL correctly identify retryable states: FAILED and TIMED_OUT
10. WHEN getNextStates(current) is called, THE TaskStateMachine SHALL return the set of all legal target states from current

### Requirement 6: 任务管理器

**User Story:** 作为开发者，我需要一个任务管理器来统一管理任务的创建、状态更新、完成、取消和重试。

#### Acceptance Criteria

1. THE TaskManager SHALL implement the Lifecycle interface for start/stop management
2. WHEN create(definition) is called, THE TaskManager SHALL create a Task, store it, publish TaskCreatedEvent, and if the task has no dependencies, automatically enqueue it
3. WHEN create(definition) is called with dependencies, THE TaskManager SHALL create a Task in PENDING state without enqueuing
4. WHEN updateState(taskId, state) is called, THE TaskManager SHALL use TaskStateMachine to validate and execute the transition, then publish TaskStateChangedEvent
5. WHEN complete(taskId, result) is called with Success, THE TaskManager SHALL transition to COMPLETED and check dependents (enqueue tasks whose all dependencies are now COMPLETED)
6. WHEN complete(taskId, result) is called with Failure, THE TaskManager SHALL transition to FAILED
7. WHEN cancel(taskId, reason) is called, THE TaskManager SHALL transition to CANCELLED
8. WHEN retry(taskId) is called on a FAILED or TIMED_OUT task with retryCount < maxRetries, THE TaskManager SHALL increment retryCount and re-enqueue the task
9. WHEN retry(taskId) is called on a task that cannot be retried, THE TaskManager SHALL throw IllegalStateException
10. WHEN query(filter) is called, THE TaskManager SHALL return tasks matching the filter criteria

### Requirement 7: 优先级任务队列

**User Story:** 作为开发者，我需要一个优先级任务队列，使高优先级任务优先被处理。

#### Acceptance Criteria

1. THE TaskQueue interface SHALL define functions: enqueue(task), dequeue(): Task?, peek(): Task?, size(): Int, isEmpty(): Boolean
2. THE PriorityTaskQueue SHALL order tasks by priority descending (CRITICAL first), then by createdAt ascending (older first) for same priority
3. WHEN dequeue() is called on a non-empty queue, THE PriorityTaskQueue SHALL return and remove the highest-priority task
4. WHEN dequeue() is called on an empty queue, THE PriorityTaskQueue SHALL return null

### Requirement 8: 依赖图

**User Story:** 作为开发者，我需要一个依赖图来管理任务间的依赖关系，支持环检测和拓扑排序。

#### Acceptance Criteria

1. THE DependencyGraph SHALL support addTask(taskId, dependencies) to register task dependencies
2. THE DependencyGraph SHALL support removeTask(taskId) to remove a task and its edges
3. WHEN hasCycle() is called on a graph with circular dependencies, THE DependencyGraph SHALL return true
4. WHEN hasCycle() is called on a DAG, THE DependencyGraph SHALL return false
5. WHEN topologicalSort() is called on a DAG, THE DependencyGraph SHALL return a valid topological ordering
6. WHEN topologicalSort() is called on a graph with cycles, THE DependencyGraph SHALL throw IllegalStateException
7. WHEN getParallelGroups() is called on a DAG, THE DependencyGraph SHALL return groups where tasks in the same group have no dependencies on each other, and groups are ordered by dependency depth
8. THE DependencyGraph SHALL support getDependencies(taskId) returning direct predecessors and getDependents(taskId) returning direct successors

### Requirement 9: 取消令牌与传播

**User Story:** 作为开发者，我需要取消令牌机制，使取消请求能级联传播到所有子任务。

#### Acceptance Criteria

1. THE CancellationToken SHALL support create() static factory to create a root token
2. THE CancellationToken SHALL support createChild() to create a child token linked to the parent
3. WHEN a parent token is cancelled, ALL child tokens SHALL report isCancelled() as true
4. WHEN a child token is cancelled, THE parent token SHALL NOT be affected
5. THE CancellationToken SHALL support cancel(reason) to trigger cancellation with a CancellationReason
6. THE CancellationReason sealed interface SHALL define subtypes: UserRequested, Timeout, ParentCancelled, SystemShutdown, ResourceExhausted, Error(message), Custom(message)
7. WHEN isCancelled() is called on a cancelled token, THE CancellationToken SHALL return true
8. WHEN addListener(listener) is called on an already-cancelled token, THE listener SHALL be invoked immediately
9. WHEN addListener(listener) is called on a non-cancelled token, THE listener SHALL be invoked when the token is later cancelled
10. THE CancellationToken SHALL support throwIfCancelled() that throws TaskCancelledException if cancelled

### Requirement 10: 任务事件

**User Story:** 作为开发者，我需要任务事件通过 EventBus 发布，使系统各组件可以解耦监听任务状态变化。

#### Acceptance Criteria

1. THE TaskStateChangedEvent SHALL contain fields: taskId, fromState (TaskState), toState (TaskState), reason (String?)
2. THE TaskAssignedEvent SHALL contain fields: taskId, agentId
3. ALL task events SHALL extend BaseEvent and be publishable via EventBus

### Requirement 11: Agent 规格与角色模型（everflow-agent 核心模型）

**User Story:** 作为开发者，我需要 Agent 规格定义和角色模型，使 Agent 可被声明式配置。

#### Acceptance Criteria

1. THE AgentRole enum SHALL define exactly 4 values: COORDINATOR, SPECIALIST, ADVISOR, EXECUTOR
2. THE AgentSpec data class SHALL contain fields: name (String), displayName (String), role (AgentRole), model (String), temperature (Double, default 0.1), maxTokens (Int, default 4096), thinking (ThinkingConfig?), systemPrompt (String), toolPolicy (ToolPolicy), timeout (Long, default 0), delegateTargets (Set<String>), with init validation requiring name and systemPrompt to be non-blank
3. THE AgentState enum SHALL define values: IDLE, EXECUTING, COMPLETED, FAILED, CANCELLED, WAITING_TOOL, WAITING_APPROVAL

### Requirement 12: Agent 接口与结果模型

**User Story:** 作为开发者，我需要 Agent 核心接口和结果模型，使 Agent 可被统一调用和管理。

#### Acceptance Criteria

1. THE Agent interface SHALL define: val spec (AgentSpec), val state (AgentState), suspend fun execute(task: String, context: AgentContext): AgentResult, fun cancel()
2. THE AgentContext data class SHALL contain fields: sessionId (String), parentSessionId (String?), memory (Map<String, String>), wisdom (List<String>), variables (Map<String, String>)
3. THE AgentResult sealed interface SHALL define exactly 2 subtypes: Success (data class with content, toolCalls, usage, learnings) and Error (data class with message, code, retryable, cause)
4. THE AgentChunk data class SHALL contain fields: content (String?), toolCalls (List<ToolCall>?), done (Boolean)

### Requirement 13: Agent 工厂

**User Story:** 作为开发者，我需要 Agent 工厂来根据规格创建 Agent 实例，并管理规格注册。

#### Acceptance Criteria

1. THE AgentFactory interface SHALL define functions: create(spec: AgentSpec): Agent, createByName(name: String): Agent, register(spec: AgentSpec), getSpec(name: String): AgentSpec?, listSpecs(): List<AgentSpec>
2. WHEN createByName(name) is called with an unregistered name, THE AgentFactory SHALL throw NotFoundException
3. WHEN register(spec) is called, THE AgentFactory SHALL store the spec and make it retrievable by name

### Requirement 14: 会话管理

**User Story:** 作为开发者，我需要会话管理器来管理 Agent 会话的完整生命周期。

#### Acceptance Criteria

1. THE SessionState enum SHALL define values: CREATED, RUNNING, COMPLETED, FAILED, CANCELLED, TIMEOUT, WAITING
2. THE SessionResult data class SHALL contain fields: sessionId, state (SessionState), output (String?), learnings (List<String>), duration (Long), tokenUsage (TokenUsage), error (String?)
3. THE SessionOptions data class SHALL contain fields: timeout (Long, default 1800000), keepHistory (Boolean, default true), wisdomEnabled (Boolean, default true)
4. THE AgentSession interface SHALL define: val sessionId (String), val state (SessionState), suspend fun send(message: String): AgentResult, fun getHistory(): List<Message>, fun cancel(), suspend fun await(): SessionResult
5. THE SessionManager interface SHALL define: suspend fun create(agentName: String, task: String, context: AgentContext?, options: SessionOptions?): AgentSession, suspend fun spawn(agentName: String, task: String, context: AgentContext?, callback: ((SessionResult) -> Unit)?): String, suspend fun get(sessionId: String): AgentSession?, fun listActive(): List<AgentSession>, suspend fun send(sessionId: String, message: String): AgentResult, suspend fun await(sessionId: String, timeout: Long?): SessionResult, suspend fun close(sessionId: String), suspend fun closeAll()
6. WHEN spawn is called, THE SessionManager SHALL create a session, start async execution, and return the sessionId immediately
7. WHEN close is called, THE SessionManager SHALL cancel the session if running, then remove it

### Requirement 15: Agent 执行引擎

**User Story:** 作为开发者，我需要 Agent 执行引擎实现 LLM 调用→工具执行→再调用的循环。

#### Acceptance Criteria

1. THE AgentExecutor interface SHALL define: suspend fun execute(agent: Agent, task: String, context: AgentContext, cancellationToken: CancellationToken): AgentResult
2. THE AgentLoop SHALL implement the loop: build system prompt → call LLM → if tool calls, execute tools and loop → if no tool calls, return result
3. WHEN the LLM response contains tool calls, THE AgentLoop SHALL execute each tool via ToolExecutor and feed results back to the next LLM call
4. WHEN the LLM response contains no tool calls, THE AgentLoop SHALL return AgentResult.Success with the response content
5. WHEN the CancellationToken is cancelled during execution, THE AgentLoop SHALL throw TaskCancelledException
6. THE AgentLoop SHALL invoke HookManager with PRE_LLM_CALL before each LLM call and POST_LLM_CALL after
7. WHEN a PRE_LLM_CALL hook returns Abort, THE AgentLoop SHALL return AgentResult.Error

### Requirement 16: 委托服务

**User Story:** 作为开发者，我需要委托服务使一个 Agent 可以将子任务分配给另一个 Agent。

#### Acceptance Criteria

1. THE DelegateTask data class SHALL contain fields: targetAgent (String), prompt (String), category (String?), background (Boolean), timeout (Long?), context (String?)
2. THE DelegateResult data class SHALL contain fields: taskId (String), sessionId (String), status (DelegateStatus enum: COMPLETED, FAILED, TIMEOUT, CANCELLED), output (String?), learnings (List<String>), duration (Long), error (String?)
3. THE DelegationService interface SHALL define: suspend fun delegate(fromAgent: String, task: DelegateTask): DelegateResult, suspend fun delegateAll(fromAgent: String, tasks: List<DelegateTask>): List<DelegateResult>
4. WHEN delegate is called and fromAgent's spec.delegateTargets does not contain targetAgent, THE DelegationService SHALL return DelegateResult with status FAILED
5. WHEN delegateAll is called, THE DelegationService SHALL execute all delegations concurrently

### Requirement 17: 内置 Agent 规格

**User Story:** 作为开发者，我需要预定义的内置 Agent 规格，使系统开箱即用。

#### Acceptance Criteria

1. THE BuiltinAgents object SHALL provide exactly 6 agent specs: sisyphus (COORDINATOR), oracle (ADVISOR), developer (EXECUTOR), researcher (EXECUTOR), tester (EXECUTOR), reporter (EXECUTOR)
2. EACH builtin agent spec SHALL have a non-blank name, displayName, role, model, systemPrompt, and toolPolicy
3. THE BuiltinAgents SHALL provide a getAll() function returning all 6 specs
4. THE BuiltinAgents SHALL provide a getByName(name) function returning a specific spec or null

### Requirement 18: Agent Hook（TodoEnforcer 和 Safety）

**User Story:** 作为开发者，我需要 Agent Hook 来确保 TODO 完成和拦截危险操作。

#### Acceptance Criteria

1. THE TodoEnforcerHook SHALL trigger on POST_LLM_CALL, detect uncompleted TODO patterns ("- [ ]") in LLM response, and if the agent tries to finish with uncompleted TODOs, return HookResult.Modify with a reminder message
2. THE SafetyHook SHALL trigger on PRE_TOOL_USE with high priority (1000), detect dangerous patterns (rm -rf /, DROP DATABASE, fork bombs, sensitive file access), and return HookResult.Abort for matches
