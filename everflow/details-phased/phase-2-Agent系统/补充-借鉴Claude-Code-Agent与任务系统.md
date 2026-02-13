# 补充 - 借鉴 Claude Code Agent 与任务系统

> 深度研究 [Claude Code](https://github.com/anthropics/claude-code) 后提炼的 Agent/Subagent/Session/Task 设计优秀实践
> 聚焦：层次化 Agent 架构、独立上下文窗口、异步通信、会话管理、**主节点规划与跨机器 Agent 通信**

---

## 1. 层次化 Agent 架构

Claude Code 最核心的设计是**层次化 Agent 系统**，支持 Main Agent 动态生成 Subagent：

### 1.1 Agent 类型体系

```
Agent 类型层次：
┌─────────────────────────────────────────────────┐
│  Main Agent（主 Agent）                          │
│  • 主对话线程，处理用户交互                        │
│  • 默认使用 Sonnet 模型                           │
│  • 拥有完整工具访问权限                            │
│  • 加载 CLAUDE.md 项目记忆                        │
│                                                  │
│  ├── Task Subagent（任务子 Agent）                │
│  │   • 通过 Task 工具生成                         │
│  │   • 独立上下文窗口（避免 Token 冲突）           │
│  │   • 可配置模型/工具/权限                        │
│  │   • 支持后台并行执行                            │
│  │                                               │
│  ├── Plan Agent（规划 Agent）                     │
│  │   • 使用 Haiku 模型（快速、低成本）              │
│  │   • 专门用于多步骤任务分解                       │
│  │   • 只有只读工具访问权限                         │
│  │                                               │
│  └── Custom Agent（自定义 Agent）                  │
│      • 插件定义的专业 Agent                        │
│      • 自定义系统提示和工具限制                      │
└─────────────────────────────────────────────────┘
```

### 1.2 独立上下文窗口（关键设计）

```
Claude Code 方案（独立上下文）：
┌──────────────────┐  ┌──────────────────┐  ┌──────────────────┐
│ Main Agent (200K) │  │ Subagent 1 (200K)│  │ Subagent 2 (200K)│
│ 专注用户对话       │  │ 专注任务 A        │  │ 专注任务 B        │
│ 只接收结果摘要     │  │ 独立工具调用      │  │ 独立工具调用      │
└──────────────────┘  └──────────────────┘  └──────────────────┘
        ↑                    │                     │
        └── TaskOutput ──────┘                     │
        └── TaskOutput ────────────────────────────┘
```

```kotlin
data class SubagentConfig(
    val model: String? = null,
    val allowedTools: List<String>? = null,
    val inheritPermissions: Boolean = true,
    val inheritSkills: Boolean = true,
    val systemPrompt: String? = null,
    val executionMode: ExecutionMode = ExecutionMode.BACKGROUND
)

enum class ExecutionMode {
    FOREGROUND,   // 前台执行，主线程等待
    BACKGROUND    // 后台执行，主线程继续
}
```

---

## 2. 异步通信机制

Claude Code 的 Agent 间通信设计精巧：

### 2.1 通信工具集

```kotlin
/** TaskUpdate — 子 Agent 报告进度 */
class TaskUpdateTool : Tool {
    override val name = "TaskUpdate"
    data class Input(val status: String, val progress: Double? = null)
    
    override suspend fun execute(input: Input): ToolResult {
        mainAgent.notify(TaskProgress(
            agentId = currentAgent.id,
            status = input.status,
            progress = input.progress
        ))
        return ToolResult.success("Progress reported")
    }
}

/** TaskOutputTool — 子 Agent 交付最终结果 */
class TaskOutputTool : Tool {
    override val name = "TaskOutput"
    data class Input(val result: String, val artifacts: List<String>? = null)
    
    override suspend fun execute(input: Input): ToolResult {
        mainAgent.deliver(TaskOutput(
            agentId = currentAgent.id,
            result = input.result,
            artifacts = input.artifacts
        ))
        return ToolResult.success("Result delivered")
    }
}
```

### 2.2 通信流程

```
User ──→ Main Agent ──→ Task Tool（生成 Subagent）
              │                    │
              │                    ├──→ Subagent 1 (后台)
              │                    │     ├── TaskUpdate("分析中...", 0.3)
              │                    │     └── TaskOutput("发现3个问题")
              │  ←── 收到通知 ──────│──────────────┘
              │                    │
              │                    ├──→ Subagent 2 (后台)
              │                    │     └── TaskOutput("测试通过")
              │  ←── 收到通知 ──────│──────────────┘
              ▼
         汇总所有结果，回复用户
```

---

## 3. 多模型智能调度

```kotlin
class ModelSelectionStrategy {
    /**
     * Haiku (快速/低成本): 预验证、上下文收集、Plan Agent
     * Sonnet (平衡): 代码摘要、合规检查、主对话默认
     * Opus (深度推理): Bug 检测、架构决策、验证确认
     */
    fun selectModel(taskType: TaskType): String {
        return when (taskType) {
            TaskType.VALIDATION -> "haiku"
            TaskType.CONTEXT_GATHERING -> "haiku"
            TaskType.SUMMARIZATION -> "sonnet"
            TaskType.CODE_REVIEW -> "sonnet"
            TaskType.BUG_DETECTION -> "opus"
            TaskType.ARCHITECTURE -> "opus"
            TaskType.PLANNING -> "haiku"
            else -> "sonnet"
        }
    }
}
```

---

## 4. 会话管理（Session 全生命周期）

### 4.1 会话存储结构

```
.claude/sessions/
├── session_abc12/
│   ├── transcript.jsonl     ← 完整对话历史
│   ├── plan.md              ← 计划模式状态
│   └── state/               ← 插件特定状态
└── index.json               ← 会话索引
```

### 4.2 会话操作全集

```kotlin
interface SessionManager {
    suspend fun create(config: SessionConfig = SessionConfig()): Session
    suspend fun resume(nameOrId: String): Session
    suspend fun continueLatest(): Session
    suspend fun fork(sessionId: String): Session
    suspend fun rename(sessionId: String, name: String)
    suspend fun tag(sessionId: String, tags: List<String>)
    suspend fun compact(sessionId: String)
    fun contextUsage(sessionId: String): ContextUsageReport
    suspend fun linkToPR(sessionId: String, prNumber: Int)
    suspend fun resumeFromPR(prNumberOrUrl: String): Session
    fun listSessions(filter: SessionFilter? = null): List<SessionSummary>
}
```

### 4.3 轻量级会话索引

Claude Code 实现了 68% 的内存减少，通过不加载完整 transcript，只读取文件元信息。

---

## 5. 后台任务管理

```kotlin
class BackgroundTaskManager {
    private val activeTasks = ConcurrentHashMap<String, BackgroundTask>()
    
    /** /tasks 命令 — 查看后台任务列表 */
    fun listTasks(): List<TaskInfo>
    
    /** Ctrl+B — 将当前前台任务移到后台 */
    fun backgroundCurrentTask(): BackgroundTask
    
    /** 任务完成时发送系统通知 */
    fun onTaskComplete(task: BackgroundTask)
}
```

---

## 6. 🆕 主节点规划与分布式 Agent 通信（Everflow 扩展设计）

> Claude Code 的 Agent 通信局限于单进程内。Everflow 需要**主节点规划 + 跨机器 Agent 互相通信**的能力。

### 6.1 主节点（Master Node）规划架构

Everflow 引入**主节点**概念，负责全局任务规划和 Agent 调度：

```
主节点规划架构：

┌─────────────────────────────────────────────────────────┐
│  Master Node（主节点）                                    │
│                                                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Plan Agent（规划 Agent）                          │   │
│  │  • 接收用户/系统的高层目标                          │   │
│  │  • 分解为子任务 DAG                                │   │
│  │  • 根据 Agent 能力分配任务到不同节点                 │   │
│  │  • 监控全局进度，动态调整计划                        │   │
│  └──────────────────────────────────────────────────┘   │
│                                                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Task Dispatcher（任务分发器）                      │   │
│  │  • 根据 Agent 能力标签匹配任务                      │   │
│  │  • 负载均衡：选择最空闲的节点                        │   │
│  │  • 亲和性调度：相关任务尽量在同一节点                 │   │
│  │  • 故障转移：节点失联时重新分配                      │   │
│  └──────────────────────────────────────────────────┘   │
│                                                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Progress Aggregator（进度聚合器）                  │   │
│  │  • 收集所有节点的 TaskUpdate                        │   │
│  │  • 汇总全局进度视图                                 │   │
│  │  • 检测阻塞/超时任务                                │   │
│  └──────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────┘
         │                    │                    │
         ▼                    ▼                    ▼
┌──────────────┐    ┌──────────────┐    ┌──────────────┐
│  Worker Node │    │  Worker Node │    │  Worker Node │
│  (Machine 1) │    │  (Machine 2) │    │  (Machine 3) │
│  Agent-A     │    │  Agent-B     │    │  Agent-C     │
│  Agent-D     │    │  Agent-E     │    │  Agent-F     │
└──────────────┘    └──────────────┘    └──────────────┘
```

### 6.2 主节点规划流程

```kotlin
/**
 * 主节点规划器 — 借鉴 Claude Code 的 Plan Agent 并扩展为分布式
 */
class MasterPlanner(
    private val nodeRegistry: NodeRegistry,
    private val messageBus: MessageBus,
    private val taskDispatcher: TaskDispatcher
) {
    /**
     * 接收高层目标，分解为分布式任务计划
     */
    suspend fun plan(goal: Goal): DistributedPlan {
        // 1. 使用 Plan Agent（轻量模型）分解任务
        val taskDag = planAgent.decompose(goal)
        
        // 2. 发现可用节点和 Agent 能力
        val availableNodes = nodeRegistry.discover(NodeFilter.ACTIVE)
        
        // 3. 根据能力匹配分配任务
        val assignments = taskDispatcher.assign(taskDag, availableNodes)
        
        // 4. 通过消息总线下发任务
        assignments.forEach { (nodeId, tasks) ->
            messageBus.send(Envelope(
                toNodeId = nodeId,
                type = MessageType.REQUEST,
                payload = TaskAssignment(tasks)
            ))
        }
        
        return DistributedPlan(taskDag, assignments)
    }
    
    /**
     * 动态调整计划 — 根据执行反馈
     */
    suspend fun replan(plan: DistributedPlan, feedback: ExecutionFeedback): DistributedPlan {
        return when (feedback) {
            is TaskFailed -> {
                // 故障转移：重新分配到其他节点
                val newNode = taskDispatcher.findAlternative(feedback.taskId)
                reassign(plan, feedback.taskId, newNode)
            }
            is TaskBlocked -> {
                // 解除阻塞：调整依赖关系或拆分任务
                planAgent.resolveBlockage(plan, feedback)
            }
            is NodeOffline -> {
                // 节点失联：重新分配该节点所有任务
                redistributeTasks(plan, feedback.nodeId)
            }
            else -> plan
        }
    }
}
```

### 6.3 跨机器 Agent 互相通信

所有 Agent 节点之间可以**直接通信**（点对点）或**群组通信**（群聊），通过中心消息总线路由：

```kotlin
/**
 * Agent 间通信接口 — 跨机器透明
 * 无论 Agent 在同一机器还是不同机器，通信接口完全一致
 */
interface AgentMessenger {
    
    /** 点对点消息 — 发送给特定 Agent */
    suspend fun sendTo(targetAgentId: String, message: AgentMessage): SendResult
    
    /** 群组消息 — 发送到群组（所有成员可见） */
    suspend fun sendToGroup(groupId: String, message: AgentMessage): SendResult
    
    /** 广播 — 发送给所有在线 Agent */
    suspend fun broadcast(message: AgentMessage): SendResult
    
    /** 请求-响应 — 发送请求并等待响应 */
    suspend fun request(targetAgentId: String, request: AgentRequest): AgentResponse
    
    /** 订阅消息 — 接收发给自己的消息 */
    fun subscribe(): Flow<AgentMessage>
    
    /** 订阅群组消息 */
    fun subscribeGroup(groupId: String): Flow<AgentMessage>
}

/**
 * 群组管理 — 支持动态创建群聊
 */
interface GroupManager {
    /** 创建任务群组 — 相关 Agent 自动加入 */
    suspend fun createTaskGroup(taskId: String, agentIds: List<String>): Group
    
    /** 创建主题群组 — 按兴趣/能力订阅 */
    suspend fun createTopicGroup(topic: String): Group
    
    /** 加入/离开群组 */
    suspend fun join(groupId: String, agentId: String)
    suspend fun leave(groupId: String, agentId: String)
    
    /** 群组内广播 */
    suspend fun broadcastToGroup(groupId: String, message: AgentMessage)
}
```

### 6.4 通信场景示例

```
场景 1: 主节点分配任务
  Master ──[TaskAssignment]──→ Agent-A (Machine 1)
  Master ──[TaskAssignment]──→ Agent-B (Machine 2)

场景 2: Agent 间协作（点对点）
  Agent-A ──[DataRequest]──→ Agent-B
  Agent-B ──[DataResponse]──→ Agent-A

场景 3: 群组讨论（群聊）
  Agent-A ──[GroupMessage]──→ "code-review-group"
    → Agent-B 收到
    → Agent-C 收到
    → Agent-D 收到

场景 4: Agent 向主节点汇报
  Agent-A ──[TaskUpdate(progress=0.7)]──→ Master
  Agent-B ──[TaskOutput(result)]──→ Master
  Master 汇总后决定下一步
```

### 6.5 主节点选举与高可用

```kotlin
/**
 * 主节点选举 — 避免单点故障
 */
interface MasterElection {
    /** 参与选举 */
    suspend fun campaign(nodeId: String): ElectionResult
    
    /** 获取当前主节点 */
    suspend fun currentMaster(): NodeInfo?
    
    /** 主节点失联时自动重新选举 */
    suspend fun onMasterLost(callback: suspend () -> Unit)
}

enum class ElectionResult {
    ELECTED,       // 当选为主节点
    FOLLOWER,      // 成为从节点
    ALREADY_EXISTS // 主节点已存在
}
```

---

## 7. 总结：Phase 2 可借鉴的核心优秀点

| # | Claude Code 优秀设计 | 重要程度 | Everflow 行动建议 |
|---|---------------------|---------|------------------|
| 1 | 独立上下文窗口（Subagent 隔离） | ⭐⭐⭐⭐⭐ | Subagent 必须有独立上下文 |
| 2 | TaskUpdate/TaskOutput 通信工具 | ⭐⭐⭐⭐⭐ | 增加 Agent 间异步通信工具 |
| 3 | 多模型智能调度 | ⭐⭐⭐⭐ | AgentSpec 支持按任务类型选择模型 |
| 4 | 会话命名/标签/分叉/恢复 | ⭐⭐⭐⭐⭐ | SessionManager 增加完整 CRUD |
| 5 | Ctrl+B 手动后台化 | ⭐⭐⭐⭐ | 支持前台/后台任务切换 |
| 6 | Plan Agent（只读规划） | ⭐⭐⭐⭐ | 增加专门的规划 Agent 类型 |
| 7 | 🆕 **主节点规划器（Master Planner）** | ⭐⭐⭐⭐⭐ | 主节点负责全局任务分解和分配 |
| 8 | 🆕 **跨机器 Agent 点对点通信** | ⭐⭐⭐⭐⭐ | AgentMessenger 透明跨机器通信 |
| 9 | 🆕 **Agent 群组通信（群聊）** | ⭐⭐⭐⭐⭐ | GroupManager 支持动态群组 |
| 10 | 🆕 **主节点选举与高可用** | ⭐⭐⭐⭐ | MasterElection 避免单点故障 |

---

> 数据来源：[Claude Code GitHub](https://github.com/anthropics/claude-code) 深度分析，DeepWiki Agent System 文档
