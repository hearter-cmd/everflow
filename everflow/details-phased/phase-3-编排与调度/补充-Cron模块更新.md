# 补充 - Cron 模块更新：LLM 任务触发

> Everflow 定时调度系统增强 - 支持 LLM 任务定时触发

## 1. 概述

本文档是对原有 Cron 调度系统的增强，重点补充 **LLM 任务定时触发** 能力，使 Everflow 能够：
- 定时向 LLM 发送任务指令
- 让 Agent 按计划自动执行工作
- 实现真正的 7x24 无人值守智能运行

---

## 2. 新增功能

### 2.1 LLM 任务类型

| 任务类型 | 描述 | 示例 |
|----------|------|------|
| **Agent 任务** | 让指定 Agent 执行任务 | 每日代码审查、生成报告 |
| **对话任务** | 开启一个新的对话会话 | 定时收集用户反馈 |
| **工作流任务** | 触发预定义工作流 | 周报生成流程 |
| **分析任务** | 执行数据分析 | 日志分析、性能监控 |

### 2.2 增强的 Cron 动作类型

```
CronAction（密封类型 / 联合类型）

  Script {
      script:      String              # 脚本路径或内容
      workingDir:  String? = null
      timeout:     Duration = 5min
  }

  AgentTask {                           # 核心新增 — 定时 LLM 任务
      agent:             String         # Agent 类型
      task:              String         # 任务描述（发送给 LLM）
      context:           Map = {}       # 额外上下文
      timeout:           Duration = 30min
      saveResult:        Boolean = true # 是否保存执行结果
      notifyOnComplete:  Boolean = true
  }

  ConversationTask {                    # 智能对话任务
      agent:             String
      initialMessage:    String         # 开场消息
      followUpPrompts:   List<String> = []
      maxTurns:          Int = 5
      saveTranscript:    Boolean = true
  }

  Workflow {
      workflowId:   String
      parameters:   Map = {}
  }

  Webhook {
      url:      String
      method:   String = "POST"
      headers:  Map = {}
      body:     String? = null
  }

  Composite {                           # 复合任务 — 按顺序执行多个动作
      actions:       List<CronAction>
      stopOnError:   Boolean = true
  }

  Conditional {                         # 条件任务
      condition: ConditionExpression
      ifTrue:    CronAction
      ifFalse:   CronAction? = null
  }


ConditionExpression（密封类型）
  FileExists  { path: String }
  EnvEquals   { name: String, value: String }
  TimeInRange { start: String, end: String }
  Custom      { expression: String }
```

---

## 3. LLM 任务调度器

### 3.1 Agent 任务执行器

```
ScheduledAgentTaskExecutor 行为：

依赖：AgentRegistry, TaskManager, MemoryService, NotificationService

execute(jobName, action: AgentTask, triggerTime):
  1. 从 AgentRegistry 获取 Agent
  2. 构建任务上下文（用户上下文 + 调度信息 + 历史执行记录）
  3. 通过 TaskManager 提交任务
     - source = SCHEDULED
     - metadata 包含 cronJob / triggerTime
  4. 等待执行完成（受 timeout 限制）
  5. 超时则取消任务，返回 Timeout 结果
  6. 如果 saveResult == true → 保存到 MemoryService
  7. 如果 notifyOnComplete == true → 发送通知
  8. 返回 AgentTaskResult


构建上下文（buildContext）：
  - 包含用户提供的 context
  - 包含调度元数据 { jobName, triggerTime, agent }
  - 包含最近 5 次执行的历史摘要（供 Agent 参考）
```

### 3.2 执行结果类型

```
AgentTaskResult（密封类型）
  Success { taskId, output, summary?, artifacts[] }
  Failed  { taskId, error, details? }
  Timeout { taskId, timeout: Duration }
```

### 3.3 对话任务执行器

```
ScheduledConversationExecutor 行为：

execute(jobName, action: ConversationTask, triggerTime):
  1. 创建会话（标记 source=scheduled）
  2. 发送 initialMessage → 记录对话
  3. 逐条发送 followUpPrompts（不超过 maxTurns）→ 记录对话
  4. 如果 saveTranscript == true → 保存对话记录
  5. 关闭会话
  6. 返回 ConversationResult

ConversationResult = Success { sessionId, turns, transcript[] }
                   | Failed { error }

ConversationTurn { role: "user" | "assistant", content: String }
```

---

## 4. 增强的 Cron 配置

### 4.1 YAML 配置格式

```yaml
# everflow.yaml
scheduler:
  cron:
    enabled: true
    timezone: "Asia/Shanghai"

    jobs:
      # === LLM Agent 任务示例 ===

      # 每日工作报告
      daily-report:
        schedule: "0 18 * * 1-5"      # 周一到周五 18:00
        type: agent_task
        agent: reporter
        task: |
          生成今日工作报告，包含：
          1. 今日完成的任务
          2. 遇到的问题和解决方案
          3. 明日工作计划
          请从今天的任务记录和对话历史中提取信息。
        context:
          format: "markdown"
          include_metrics: true
        timeout: 10m
        save_result: true
        notify_on_complete: true

      # 每日代码审查
      code-review:
        schedule: "0 9 * * 1-5"       # 周一到周五 09:00
        type: agent_task
        agent: developer
        task: |
          审查最近 24 小时的代码提交：
          1. 检查代码质量
          2. 发现潜在问题
          3. 提出改进建议
          请生成详细的审查报告。
        context:
          repo_path: "${WORKSPACE}"
          since: "24h"
        timeout: 30m

      # 每周技术调研
      weekly-research:
        schedule: "0 10 * * 1"         # 每周一 10:00
        type: agent_task
        agent: researcher
        task: |
          进行本周技术调研：
          1. 关注领域：AI、分布式系统
          2. 收集最新的技术动态和论文
          3. 分析对我们项目的潜在影响
          4. 生成调研报告
        context:
          focus_areas:
            - "AI agents"
            - "Distributed systems"
        timeout: 1h

      # 每日测试执行
      daily-tests:
        schedule: "0 2 * * *"          # 每天凌晨 2:00
        type: agent_task
        agent: tester
        task: |
          执行全面的自动化测试：
          1. 运行单元测试
          2. 检查测试覆盖率
          3. 识别失败的测试并分析原因
          4. 生成测试报告
        timeout: 2h

      # === 对话任务示例 ===

      # 每日站会
      daily-standup:
        schedule: "0 9 * * 1-5"
        type: conversation
        agent: developer
        initial_message: "开始每日站会，请汇报昨日工作、今日计划和遇到的阻塞。"
        follow_up_prompts:
          - "有没有需要其他人协助的事项？"
          - "今天的优先级是什么？"
        max_turns: 5
        save_transcript: true

      # === 工作流任务示例 ===

      # 周报生成工作流
      weekly-report-workflow:
        schedule: "0 17 * * 5"         # 每周五 17:00
        type: workflow
        workflow_id: "weekly-report-generation"
        parameters:
          include_charts: true
          send_email: true
          recipients: ["team@example.com"]

      # === 复合任务示例 ===

      # 每日检查流程
      daily-health-check:
        schedule: "0 8 * * *"
        type: composite
        actions:
          - type: agent_task
            agent: developer
            task: "检查系统日志，发现异常情况"
          - type: agent_task
            agent: developer
            task: "分析系统性能指标"
          - type: webhook
            url: "https://example.com/health-report"
            method: POST
        stop_on_error: false

      # === 条件任务示例 ===

      # 条件性备份
      conditional-backup:
        schedule: "0 3 * * *"
        type: conditional
        condition:
          type: file_exists
          path: "${DATA_DIR}/important.db"
        if_true:
          type: script
          script: "backup.sh"
        if_false:
          type: agent_task
          agent: developer
          task: "数据库文件不存在，请检查原因"
```

### 4.2 配置解析器行为

```
CronJobConfigParser 行为：

parse(config: Map) → CronJobConfig:
  1. 读取 type 字段
  2. 根据 type 分发到对应解析方法：
     - "script"      → 解析 script, workingDir, timeout
     - "agent_task"  → 解析 agent, task, context, timeout, saveResult, notifyOnComplete
     - "conversation"→ 解析 agent, initialMessage, followUpPrompts, maxTurns
     - "workflow"    → 解析 workflowId, parameters
     - "webhook"     → 解析 url, method, headers, body
     - "composite"   → 递归解析 actions 列表
     - "conditional" → 解析 condition + 递归解析 ifTrue/ifFalse
  3. 返回 CronJobConfig { schedule, action, enabled, description }
```

---

## 5. 智能提示词模板

### 5.1 任务提示词构建

```
ScheduledTaskPromptBuilder 行为：

buildPrompt(jobName, action: AgentTask, triggerTime) → String:
  拼接以下部分：
  1. 系统上下文：任务名称、触发时间、执行类型
  2. 用户任务描述：action.task
  3. 上下文信息：action.context 的 key-value
  4. 历史参考：最近 3 次执行的时间和摘要
  5. 输出要求：执行摘要 + 详细内容 + 后续建议
```

### 5.2 预定义任务模板

```
ScheduledTaskTemplates:

  DAILY_REPORT = AgentTask {
      agent: "reporter"
      task: """
          生成每日工作报告，包含：
          1. 今日完成的任务（列出成果）
          2. 遇到的问题（描述解决方案）
          3. 明日计划（列出优先级）
          4. 数据统计（任务完成数、代码提交数等）
      """
      context: { format: "markdown", include_metrics: true }
      timeout: 10min
  }

  CODE_REVIEW = AgentTask {
      agent: "developer"
      task: """
          执行代码审查，关注：
          1. 代码质量（风格、命名、注释）
          2. 潜在问题（bug、安全、性能）
          3. 改进建议（架构、重构、最佳实践）
      """
      timeout: 30min
  }

  LOG_ANALYSIS = AgentTask {
      agent: "developer"
      task: """
          分析系统日志，关注：
          1. 错误和警告（识别、分析、修复建议）
          2. 性能问题（慢查询、资源异常）
          3. 安全事件（异常访问、可疑操作）
      """
      timeout: 20min
  }
```

---

## 6. 执行监控与历史

### 6.1 执行历史记录器

```
CronExecutionHistoryRecorder 行为：

  recordStart(jobName, triggerTime, action) → executionId
    → 创建 CronExecutionRecord { status: RUNNING }

  recordComplete(executionId, result, summary?)
    → 更新 status: COMPLETED, endTime, resultSummary

  recordFailed(executionId, error)
    → 更新 status: FAILED, endTime, error

  getHistory(jobName, limit=10) → List<CronExecutionRecord>
    → 返回最近 N 条执行记录

  getStatistics(jobName, days=7) → JobStatistics
    → 统计近 N 天的执行情况


CronExecutionRecord {
    id, jobName, triggerTime, startTime, endTime?,
    status: ExecutionStatus, actionType, resultSummary?, error?
}

enum ExecutionStatus { RUNNING, COMPLETED, FAILED, CANCELLED }

JobStatistics {
    totalRuns, successCount, failureCount,
    averageDuration, lastRun?, nextRun?
}
```

---

## 7. CLI 命令

```bash
# === LLM 任务管理 ===

# 添加 Agent 任务
everflow cron add "daily-report" \
  --schedule "0 18 * * *" \
  --type agent_task \
  --agent reporter \
  --task "生成今日工作报告，包含完成的任务、问题和计划"

# 添加对话任务
everflow cron add "morning-standup" \
  --schedule "0 9 * * 1-5" \
  --type conversation \
  --agent developer \
  --initial-message "开始每日站会" \
  --follow-up "有什么阻塞吗？"

# 使用模板添加任务
everflow cron add "code-review" \
  --schedule "0 10 * * *" \
  --template code-review

# 列出可用模板
everflow cron templates

# === 任务管理 ===

# 列出所有定时任务
everflow cron list

# 查看任务详情
everflow cron show daily-report

# 手动触发执行
everflow cron trigger daily-report

# 启用/禁用任务
everflow cron enable daily-report
everflow cron disable daily-report

# 修改任务
everflow cron update daily-report --schedule "0 17 * * *"

# 删除任务
everflow cron remove daily-report

# === 执行历史 ===

# 查看执行历史
everflow cron history daily-report --limit 10

# 查看执行统计
everflow cron stats daily-report --days 7

# 查看最近一次执行结果
everflow cron last-result daily-report

# 导出执行记录
everflow cron export-history daily-report --format csv --output history.csv
```

---

## 8. 事件系统集成

```
CronAgentTaskStartedEvent {
    jobName, agent, taskDescription, triggerTime, timestamp
}

CronAgentTaskCompletedEvent {
    jobName, agent, taskId, result: AgentTaskResult, duration, timestamp
}

CronAgentTaskFailedEvent {
    jobName, agent, error, timestamp
}
```

---

## 9. 最佳实践

### 9.1 任务设计建议

1. **明确的任务描述** — 使用清晰、具体的语言；列出期望的输出格式；提供必要的上下文
2. **合理的超时设置** — 根据任务复杂度设置；预留 LLM 响应时间；考虑网络延迟
3. **历史数据利用** — 在上下文中包含历史执行信息；让 Agent 能够对比和改进
4. **结果保存** — 启用结果保存便于追溯；使用有意义的标签分类

### 9.2 调度建议

```yaml
# 推荐的调度时间
scheduling-best-practices:
  reports:  "0 18 * * 1-5"   # 报告类 — 工作结束时
  checks:   "0 8 * * *"      # 检查类 — 工作开始前
  analysis: "0 2 * * *"      # 分析类 — 低峰期
  # 避免同时运行多个 LLM 任务，错开 5-10 分钟
```

---

下一篇: 返回 [README](../README.md)
