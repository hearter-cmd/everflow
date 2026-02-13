# 补充 - 借鉴 Claude Code 编排与自动化

> 深度研究 [Claude Code](https://github.com/anthropics/claude-code) 后提炼的编排/调度/自动化设计优秀实践
> 聚焦：多 Agent 并行编排、GitHub 自动化工作流、定时调度、**分布式工作流与跨节点编排**

---

## 1. 多 Agent 并行编排（Code Review 插件范例）

Claude Code 的 `code-review` 插件展示了**最优秀的多 Agent 编排模式**：

### 1.1 编排流程

```
Phase 1: 预验证（串行，快速）
  Haiku Agent → 检查 PR 状态 → 条件不满足则提前退出

Phase 2: 上下文收集（串行）
  Haiku Agent → 收集 CLAUDE.md 文件、代码风格规范

Phase 3: 摘要生成（串行）
  Sonnet Agent → 分析 diff，总结关键变更

Phase 4: 并行审查（4 Agent 并行） ← 关键设计
  ┌──────────────┐  ┌──────────────┐
  │ Sonnet #1    │  │ Sonnet #2    │
  │ CLAUDE.md    │  │ CLAUDE.md    │
  │ 合规检查 A   │  │ 合规检查 B   │
  └──────────────┘  └──────────────┘
  ┌──────────────┐  ┌──────────────┐
  │ Opus #1      │  │ Opus #2      │
  │ Bug 检测     │  │ Bug 检测     │
  │ (Diff 焦点)  │  │ (新代码焦点) │
  └──────────────┘  └──────────────┘

Phase 5: 问题验证（并行）← 每个问题独立验证
  对每个发现的问题启动独立验证 Agent

Phase 6: 汇总发布
  过滤验证通过的问题 → 生成 PR Review 评论
```

### 1.2 编排模式抽象

```kotlin
val codeReviewWorkflow = workflow("code-review") {
    step("pre-validate") {
        agent = "haiku"
        tools = listOf("Read", "Bash(gh pr view *)")
        onResult { result ->
            if (result.contains("skip")) StepAction.SKIP_REMAINING
            else StepAction.CONTINUE
        }
    }
    
    step("gather-context") { agent = "haiku"; dependsOn("pre-validate") }
    step("summarize") { agent = "sonnet"; dependsOn("gather-context") }
    
    parallel("review") {
        dependsOn("summarize")
        step("compliance-check-a") { agent = "sonnet" }
        step("compliance-check-b") { agent = "sonnet" }
        step("bug-detect-diff") { agent = "opus" }
        step("bug-detect-code") { agent = "opus" }
    }
    
    dynamicParallel("validate-issues") {
        dependsOn("review")
        forEachResult("review") { issue ->
            step("validate-${issue.id}") {
                agent = if (issue.type == "bug") "opus" else "sonnet"
            }
        }
    }
    
    step("publish") { dependsOn("validate-issues"); agent = "sonnet" }
}
```

### 1.3 对 Everflow 工作流引擎的增强建议

| 特性 | Claude Code 实现 | Everflow 建议 |
|------|-----------------|--------------|
| 动态并行 | 根据中间结果动态生成并行步骤 | 工作流引擎增加 `dynamicParallel` |
| 模型多样性 | 不同步骤使用不同模型 | 步骤级 `agent` 配置 |
| 条件路由 | 预验证失败跳过后续 | 增加 `onResult` 条件路由 |
| 扇入汇总 | 并行结果自动合并 | 增强 DAG 扇入节点 |

---

## 2. GitHub 自动化工作流

Claude Code 使用自身来管理 GitHub Issue，这是**自举（Self-hosting）**的典范：

```
┌─────────────────────────┬────────────┬──────────────────────┐
│ Workflow                │ 触发方式    │ 功能                 │
├─────────────────────────┼────────────┼──────────────────────┤
│ claude-dedupe-issues    │ Issue 创建  │ 5 个并行搜索 Agent   │
│ claude-issue-triage     │ 每 6 小时   │ 自动标记 Label       │
│ auto-close-duplicates   │ 每日 9 AM   │ 关闭标记 3 天的重复   │
│ stale-issue-manager     │ 每日        │ 30 天警告，60 天关闭  │
│ lock-closed-issues      │ 每日        │ 关闭 7 天后锁定      │
└─────────────────────────┴────────────┴──────────────────────┘
```

### 2.1 事件触发调度

```kotlin
interface EventTriggeredScheduler {
    fun scheduleCron(cron: String, task: ScheduledTask)
    fun onEvent(eventType: String, task: ScheduledTask)
    fun onWebhook(path: String, task: ScheduledTask)
    fun scheduleConditional(cron: String, condition: suspend () -> Boolean, task: ScheduledTask)
}
```

---

## 3. 🆕 分布式工作流编排（Everflow 扩展设计）

> Claude Code 的编排局限于单机多 Agent。Everflow 需要**跨机器的分布式工作流编排**，
> 由主节点统一规划，工作节点通过消息总线协作。

### 3.1 分布式 DAG 执行引擎

```
分布式工作流执行：

┌─────────────────────────────────────────────────────────┐
│  Master Node — 工作流引擎                                │
│                                                          │
│  ┌─────────────────────────────────────────────────┐    │
│  │  DAG Scheduler                                   │    │
│  │  • 解析工作流 DAG                                 │    │
│  │  • 确定可并行的步骤                               │    │
│  │  • 根据节点能力分配步骤到不同机器                   │    │
│  │  • 监控步骤完成状态，触发下游步骤                   │    │
│  └─────────────────────────────────────────────────┘    │
│                                                          │
│  工作流 DAG:                                             │
│  [预验证] ──→ [收集上下文] ──→ [摘要] ──→ ┌─[审查A]──┐   │
│                                          ├─[审查B]──┤   │
│                                          ├─[审查C]──┤   │
│                                          └─[审查D]──┘   │
│                                               │          │
│                                          [汇总发布]      │
└──────────────────────┬──────────────────────────────────┘
                       │ 通过 Message Hub 分发
          ┌────────────┼────────────┐
          ▼            ▼            ▼
   ┌────────────┐ ┌────────────┐ ┌────────────┐
   │ Machine 1  │ │ Machine 2  │ │ Machine 3  │
   │ 执行审查A  │ │ 执行审查B  │ │ 执行审查C  │
   │ 执行审查D  │ │            │ │            │
   └────────────┘ └────────────┘ └────────────┘
```

### 3.2 分布式步骤分配策略

```kotlin
/**
 * 分布式工作流步骤分配器
 * 主节点根据节点能力和负载分配工作流步骤
 */
class DistributedStepAssigner(
    private val nodeRegistry: NodeRegistry,
    private val messageBus: MessageBus
) {
    
    /**
     * 分配策略
     */
    enum class AssignStrategy {
        /** 能力匹配 — 步骤需要的能力与节点能力匹配 */
        CAPABILITY_MATCH,
        
        /** 负载均衡 — 选择最空闲的节点 */
        LOAD_BALANCE,
        
        /** 数据亲和 — 相关步骤尽量在同一节点（减少数据传输） */
        DATA_AFFINITY,
        
        /** 模型亲和 — 使用相同模型的步骤在同一节点（减少模型切换） */
        MODEL_AFFINITY
    }
    
    /**
     * 为工作流步骤分配执行节点
     */
    suspend fun assign(
        steps: List<WorkflowStep>,
        strategy: AssignStrategy = AssignStrategy.LOAD_BALANCE
    ): Map<String, List<WorkflowStep>> {
        val nodes = nodeRegistry.discover(NodeFilter.ACTIVE)
        
        return when (strategy) {
            AssignStrategy.CAPABILITY_MATCH -> assignByCapability(steps, nodes)
            AssignStrategy.LOAD_BALANCE -> assignByLoad(steps, nodes)
            AssignStrategy.DATA_AFFINITY -> assignByAffinity(steps, nodes)
            AssignStrategy.MODEL_AFFINITY -> assignByModel(steps, nodes)
        }
    }
    
    /**
     * 步骤完成后通知主节点，触发下游步骤
     */
    suspend fun onStepComplete(stepId: String, result: StepResult) {
        // 通过消息总线通知主节点
        messageBus.send(Envelope(
            toAgentId = "master-planner",
            type = MessageType.EVENT,
            payload = StepCompleteEvent(stepId, result)
        ))
    }
}
```

### 3.3 跨节点群组协作工作流

```kotlin
/**
 * 群组协作工作流 — 多个 Agent 在群组中协作完成任务
 * 借鉴 Claude Code 的多 Agent 并行审查，扩展为跨机器群组
 */
class GroupCollaborationWorkflow(
    private val groupManager: GroupManager,
    private val messageBus: MessageBus
) {
    
    /**
     * 创建协作群组并启动协作
     * 
     * 场景：代码审查群组
     * - Agent-A (Machine 1): 负责安全审查
     * - Agent-B (Machine 2): 负责性能审查
     * - Agent-C (Machine 3): 负责代码风格审查
     * - 三个 Agent 在群组中共享发现，互相补充
     */
    suspend fun startCollaboration(
        taskId: String,
        participants: List<AgentAssignment>
    ): CollaborationSession {
        // 1. 创建任务群组
        val group = groupManager.createTaskGroup(
            taskId = taskId,
            agentIds = participants.map { it.agentId }
        )
        
        // 2. 向群组广播任务上下文
        messageBus.send(Envelope(
            toGroupId = group.groupId,
            type = MessageType.GROUP,
            payload = TaskContext(taskId, description = "...")
        ))
        
        // 3. 各 Agent 独立工作，通过群组共享中间发现
        // Agent-A: "发现 SQL 注入风险在 UserService.java:42"
        // Agent-B: "同意，该查询也有 N+1 性能问题"
        // Agent-C: "建议使用 PreparedStatement 模式"
        
        return CollaborationSession(group, participants)
    }
    
    /**
     * 群组内投票决策
     * 当 Agent 之间有分歧时，通过投票达成共识
     */
    suspend fun vote(groupId: String, proposal: String): VoteResult {
        messageBus.send(Envelope(
            toGroupId = groupId,
            type = MessageType.REQUEST,
            payload = VoteRequest(proposal)
        ))
        
        // 收集所有成员的投票
        val votes = collectVotes(groupId, timeout = Duration.ofMinutes(5))
        return VoteResult(
            proposal = proposal,
            approved = votes.count { it.approve } > votes.size / 2,
            details = votes
        )
    }
}
```

### 3.4 分布式工作流定义 Schema 扩展

```yaml
# 扩展 workflow.schema.json 支持分布式
name: distributed-code-review
version: "1.0"

# 节点要求
node_requirements:
  min_nodes: 2
  preferred_nodes: 4

steps:
  - id: pre-validate
    agent: haiku
    node_affinity: master          # 在主节点执行
    
  - id: parallel-review
    type: parallel
    distribution: spread           # 分散到不同节点
    children:
      - id: security-review
        agent: opus
        capabilities_required: [security-analysis]
      - id: performance-review
        agent: opus
        capabilities_required: [performance-analysis]
      - id: style-review
        agent: sonnet
        
  - id: group-discussion
    type: group-collaboration      # 🆕 群组协作步骤
    participants:
      - security-review
      - performance-review
      - style-review
    discussion_topic: "汇总审查发现，达成共识"
    
  - id: publish
    agent: sonnet
    node_affinity: master
    depends_on: [group-discussion]
```

---

## 4. 通信渠道与通知

```kotlin
class NotificationService {
    fun notifyDesktop(title: String, body: String) {
        when (Platform.current()) {
            Platform.MACOS -> exec("osascript", "-e", "display notification...")
            Platform.LINUX -> exec("notify-send", title, body)
            Platform.WINDOWS -> exec("powershell", "-c", "...")
        }
    }
    
    fun notifyTaskComplete(task: BackgroundTask) {
        notifyDesktop("Everflow", "Task '${task.description}' completed")
        channelManager.broadcastToConfigured(message)
    }
}
```

---

## 5. 总结：Phase 3 可借鉴的核心优秀点

| # | Claude Code 优秀设计 | 重要程度 | Everflow 行动建议 |
|---|---------------------|---------|------------------|
| 1 | 串行→并行→扇入编排模式 | ⭐⭐⭐⭐⭐ | 工作流引擎原生支持此模式 |
| 2 | 动态并行（根据中间结果生成步骤） | ⭐⭐⭐⭐⭐ | 增加 `dynamicParallel` 节点类型 |
| 3 | 多模型调度（步骤级模型选择） | ⭐⭐⭐⭐ | 工作流步骤支持 `agent` 模型覆盖 |
| 4 | 事件触发调度 | ⭐⭐⭐⭐ | Scheduler 增加 `onEvent` 和 `onWebhook` |
| 5 | 5 Agent 并行搜索策略 | ⭐⭐⭐⭐ | 多 Agent 搜索合并去重范式 |
| 6 | 🆕 **分布式 DAG 执行引擎** | ⭐⭐⭐⭐⭐ | 主节点调度工作流步骤到不同机器 |
| 7 | 🆕 **跨节点群组协作工作流** | ⭐⭐⭐⭐⭐ | Agent 在群组中共享发现、投票决策 |
| 8 | 🆕 **分布式步骤分配策略** | ⭐⭐⭐⭐ | 能力匹配/负载均衡/数据亲和 |
| 9 | 🆕 **工作流 Schema 分布式扩展** | ⭐⭐⭐⭐ | YAML 支持 node_affinity、distribution |

---

> 数据来源：[Claude Code GitHub](https://github.com/anthropics/claude-code) 深度分析，code-review 插件架构，GitHub Automation 工作流
