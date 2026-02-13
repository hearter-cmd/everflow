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

```kotlin
/**
 * Cron 动作类型 - 增强版
 */
sealed class CronAction {
    
    /**
     * 脚本执行
     */
    data class Script(
        val script: String,
        val workingDir: String? = null,
        val timeout: Duration = 5.minutes
    ) : CronAction()
    
    /**
     * Agent 任务 - 核心新增
     * 定时向 Agent 发送任务，由 LLM 执行
     */
    data class AgentTask(
        val agent: String,              // Agent 类型
        val task: String,               // 任务描述（会发送给 LLM）
        val context: Map<String, Any> = emptyMap(),  // 额外上下文
        val timeout: Duration = 30.minutes,
        val saveResult: Boolean = true,  // 是否保存执行结果
        val notifyOnComplete: Boolean = true
    ) : CronAction()
    
    /**
     * 智能对话任务
     * 开启一个对话会话，可用于定期交互
     */
    data class ConversationTask(
        val agent: String,
        val initialMessage: String,     // 开场消息
        val followUpPrompts: List<String> = emptyList(),  // 后续问题
        val maxTurns: Int = 5,
        val saveTranscript: Boolean = true
    ) : CronAction()
    
    /**
     * 工作流触发
     */
    data class Workflow(
        val workflowId: String,
        val parameters: Map<String, Any> = emptyMap()
    ) : CronAction()
    
    /**
     * Webhook 调用
     */
    data class Webhook(
        val url: String,
        val method: String = "POST",
        val headers: Map<String, String> = emptyMap(),
        val body: String? = null
    ) : CronAction()
    
    /**
     * 复合任务 - 按顺序执行多个动作
     */
    data class Composite(
        val actions: List<CronAction>,
        val stopOnError: Boolean = true
    ) : CronAction()
    
    /**
     * 条件任务 - 根据条件决定是否执行
     */
    data class Conditional(
        val condition: ConditionExpression,
        val ifTrue: CronAction,
        val ifFalse: CronAction? = null
    ) : CronAction()
}

/**
 * 条件表达式
 */
sealed class ConditionExpression {
    data class FileExists(val path: String) : ConditionExpression()
    data class EnvEquals(val name: String, val value: String) : ConditionExpression()
    data class TimeInRange(val start: String, val end: String) : ConditionExpression()
    data class Custom(val expression: String) : ConditionExpression()
}
```

---

## 3. LLM 任务调度器

### 3.1 Agent 任务执行器

```kotlin
/**
 * Agent 任务执行器 - 处理 Cron 触发的 LLM 任务
 */
class ScheduledAgentTaskExecutor(
    private val agentRegistry: AgentRegistry,
    private val taskManager: TaskManager,
    private val memoryService: MemoryService,
    private val notificationService: NotificationService,
    private val i18n: I18nProvider
) {
    
    /**
     * 执行定时 Agent 任务
     */
    suspend fun execute(
        jobName: String,
        action: CronAction.AgentTask,
        triggerTime: Instant
    ): AgentTaskResult {
        log.info("Executing scheduled agent task: $jobName, agent: ${action.agent}")
        
        // 1. 获取 Agent
        val agent = agentRegistry.get(action.agent)
            ?: throw AgentNotFoundException(action.agent)
        
        // 2. 构建任务上下文
        val context = buildContext(jobName, action, triggerTime)
        
        // 3. 创建任务
        val taskId = taskManager.submitTask(
            TaskSubmitRequest(
                description = action.task,
                agent = action.agent,
                context = context,
                timeout = action.timeout,
                source = TaskSource.SCHEDULED,
                metadata = mapOf(
                    "cronJob" to jobName,
                    "triggerTime" to triggerTime.toString()
                )
            )
        )
        
        // 4. 等待执行完成
        val result = try {
            withTimeout(action.timeout) {
                taskManager.awaitCompletion(taskId)
            }
        } catch (e: TimeoutCancellationException) {
            taskManager.cancelTask(taskId, CancellationReason.Timeout)
            AgentTaskResult.Timeout(taskId, action.timeout)
        }
        
        // 5. 保存结果
        if (action.saveResult && result is AgentTaskResult.Success) {
            saveResult(jobName, result, triggerTime)
        }
        
        // 6. 发送通知
        if (action.notifyOnComplete) {
            sendNotification(jobName, result)
        }
        
        return result
    }
    
    /**
     * 构建任务上下文
     */
    private suspend fun buildContext(
        jobName: String,
        action: CronAction.AgentTask,
        triggerTime: Instant
    ): Map<String, Any> {
        val context = mutableMapOf<String, Any>()
        
        // 添加用户提供的上下文
        context.putAll(action.context)
        
        // 添加调度信息
        context["_scheduled"] = mapOf(
            "jobName" to jobName,
            "triggerTime" to triggerTime.toString(),
            "agent" to action.agent
        )
        
        // 获取历史执行记录（供 Agent 参考）
        val history = getRecentHistory(jobName, limit = 5)
        if (history.isNotEmpty()) {
            context["_previousRuns"] = history.map { run ->
                mapOf(
                    "time" to run.triggerTime.toString(),
                    "status" to run.status,
                    "summary" to run.summary
                )
            }
        }
        
        return context
    }
    
    /**
     * 保存执行结果
     */
    private suspend fun saveResult(
        jobName: String,
        result: AgentTaskResult.Success,
        triggerTime: Instant
    ) {
        // 保存到记忆系统
        memoryService.add(
            MemoryEntry(
                type = MemoryType.EXECUTION_RESULT,
                content = result.output,
                metadata = mapOf(
                    "cronJob" to jobName,
                    "triggerTime" to triggerTime.toString(),
                    "taskId" to result.taskId
                ),
                tags = listOf("cron", "scheduled", jobName)
            )
        )
    }
    
    /**
     * 发送完成通知
     */
    private suspend fun sendNotification(
        jobName: String,
        result: AgentTaskResult
    ) {
        val notification = when (result) {
            is AgentTaskResult.Success -> Notification(
                level = NotificationLevel.INFO,
                title = i18n.get("cron.task.completed", jobName),
                message = result.summary ?: i18n.get("cron.task.completed.message")
            )
            is AgentTaskResult.Failed -> Notification(
                level = NotificationLevel.ERROR,
                title = i18n.get("cron.task.failed", jobName),
                message = result.error
            )
            is AgentTaskResult.Timeout -> Notification(
                level = NotificationLevel.WARNING,
                title = i18n.get("cron.task.timeout", jobName),
                message = i18n.get("cron.task.timeout.message", result.timeout)
            )
        }
        
        notificationService.notify(notification)
    }
}

/**
 * Agent 任务执行结果
 */
sealed class AgentTaskResult {
    data class Success(
        val taskId: String,
        val output: String,
        val summary: String?,
        val artifacts: List<String> = emptyList()
    ) : AgentTaskResult()
    
    data class Failed(
        val taskId: String,
        val error: String,
        val details: String? = null
    ) : AgentTaskResult()
    
    data class Timeout(
        val taskId: String,
        val timeout: Duration
    ) : AgentTaskResult()
}
```

### 3.2 对话任务执行器

```kotlin
/**
 * 定时对话任务执行器
 */
class ScheduledConversationExecutor(
    private val sessionManager: SessionManager,
    private val agentExecutor: AgentExecutor
) {
    
    /**
     * 执行定时对话任务
     */
    suspend fun execute(
        jobName: String,
        action: CronAction.ConversationTask,
        triggerTime: Instant
    ): ConversationResult {
        log.info("Starting scheduled conversation: $jobName")
        
        // 1. 创建会话
        val session = sessionManager.createSession(
            SessionCreateRequest(
                agent = action.agent,
                metadata = mapOf(
                    "source" to "scheduled",
                    "cronJob" to jobName,
                    "triggerTime" to triggerTime.toString()
                )
            )
        )
        
        try {
            val transcript = mutableListOf<ConversationTurn>()
            
            // 2. 发送初始消息
            val initialResponse = agentExecutor.chat(
                session.id,
                action.initialMessage
            )
            transcript.add(ConversationTurn(
                role = "user",
                content = action.initialMessage
            ))
            transcript.add(ConversationTurn(
                role = "assistant",
                content = initialResponse.content
            ))
            
            // 3. 发送后续问题
            for ((index, prompt) in action.followUpPrompts.withIndex()) {
                if (index >= action.maxTurns - 1) break
                
                val response = agentExecutor.chat(session.id, prompt)
                transcript.add(ConversationTurn(role = "user", content = prompt))
                transcript.add(ConversationTurn(role = "assistant", content = response.content))
            }
            
            // 4. 保存对话记录
            if (action.saveTranscript) {
                saveTranscript(jobName, session.id, transcript, triggerTime)
            }
            
            return ConversationResult.Success(
                sessionId = session.id,
                turns = transcript.size,
                transcript = transcript
            )
        } finally {
            // 5. 关闭会话
            sessionManager.endSession(session.id)
        }
    }
    
    private suspend fun saveTranscript(
        jobName: String,
        sessionId: String,
        transcript: List<ConversationTurn>,
        triggerTime: Instant
    ) {
        // 保存对话记录
    }
}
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
        schedule: "0 18 * * 1-5"  # 周一到周五 18:00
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
        schedule: "0 9 * * 1-5"  # 周一到周五 09:00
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
        schedule: "0 10 * * 1"  # 每周一 10:00
        type: agent_task
        agent: researcher
        task: |
          进行本周技术调研：
          1. 关注领域：AI、Kotlin、分布式系统
          2. 收集最新的技术动态和论文
          3. 分析对我们项目的潜在影响
          4. 生成调研报告
        context:
          focus_areas:
            - "AI agents"
            - "Kotlin coroutines"
            - "Distributed systems"
        timeout: 1h
        
      # 每日测试执行
      daily-tests:
        schedule: "0 2 * * *"  # 每天凌晨 2:00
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
        schedule: "0 9 * * 1-5"  # 周一到周五 09:00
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
        schedule: "0 17 * * 5"  # 每周五 17:00
        type: workflow
        workflow_id: "weekly-report-generation"
        parameters:
          include_charts: true
          send_email: true
          recipients: ["team@example.com"]
          
      # === 复合任务示例 ===
      
      # 每日检查流程
      daily-health-check:
        schedule: "0 8 * * *"  # 每天 08:00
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
        schedule: "0 3 * * *"  # 每天凌晨 3:00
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

### 4.2 配置解析器

```kotlin
/**
 * Cron 作业配置解析器
 */
class CronJobConfigParser {
    
    fun parse(config: Map<String, Any>): CronJobConfig {
        val type = config["type"] as? String ?: "script"
        val schedule = config["schedule"] as String
        
        val action = when (type) {
            "script" -> parseScriptAction(config)
            "agent_task" -> parseAgentTaskAction(config)
            "conversation" -> parseConversationAction(config)
            "workflow" -> parseWorkflowAction(config)
            "webhook" -> parseWebhookAction(config)
            "composite" -> parseCompositeAction(config)
            "conditional" -> parseConditionalAction(config)
            else -> throw IllegalArgumentException("Unknown cron action type: $type")
        }
        
        return CronJobConfig(
            schedule = schedule,
            action = action,
            enabled = config["enabled"] as? Boolean ?: true,
            description = config["description"] as? String
        )
    }
    
    private fun parseAgentTaskAction(config: Map<String, Any>): CronAction.AgentTask {
        return CronAction.AgentTask(
            agent = config["agent"] as String,
            task = config["task"] as String,
            context = (config["context"] as? Map<String, Any>) ?: emptyMap(),
            timeout = parseDuration(config["timeout"] as? String ?: "30m"),
            saveResult = config["save_result"] as? Boolean ?: true,
            notifyOnComplete = config["notify_on_complete"] as? Boolean ?: true
        )
    }
    
    private fun parseConversationAction(config: Map<String, Any>): CronAction.ConversationTask {
        return CronAction.ConversationTask(
            agent = config["agent"] as String,
            initialMessage = config["initial_message"] as String,
            followUpPrompts = (config["follow_up_prompts"] as? List<String>) ?: emptyList(),
            maxTurns = config["max_turns"] as? Int ?: 5,
            saveTranscript = config["save_transcript"] as? Boolean ?: true
        )
    }
    
    // ... 其他解析方法
}
```

---

## 5. 智能提示词模板

### 5.1 Agent 任务提示词构建

```kotlin
/**
 * 定时任务提示词构建器
 */
class ScheduledTaskPromptBuilder(
    private val i18n: I18nProvider,
    private val memoryService: MemoryService
) {
    
    /**
     * 构建完整的任务提示词
     */
    suspend fun buildPrompt(
        jobName: String,
        action: CronAction.AgentTask,
        triggerTime: Instant
    ): String {
        val builder = StringBuilder()
        
        // 1. 系统上下文
        builder.appendLine(buildSystemContext(jobName, triggerTime))
        
        // 2. 用户任务描述
        builder.appendLine("\n## 任务要求\n")
        builder.appendLine(action.task)
        
        // 3. 相关上下文
        if (action.context.isNotEmpty()) {
            builder.appendLine("\n## 上下文信息\n")
            for ((key, value) in action.context) {
                builder.appendLine("- **$key**: $value")
            }
        }
        
        // 4. 历史参考
        val history = getRelevantHistory(jobName)
        if (history.isNotEmpty()) {
            builder.appendLine("\n## 历史执行参考\n")
            for (record in history.take(3)) {
                builder.appendLine("### ${record.time}")
                builder.appendLine(record.summary)
            }
        }
        
        // 5. 输出要求
        builder.appendLine("\n## 输出要求\n")
        builder.appendLine("请按照以下格式输出结果：")
        builder.appendLine("1. 执行摘要（简要说明完成了什么）")
        builder.appendLine("2. 详细内容")
        builder.appendLine("3. 后续建议（如有）")
        
        return builder.toString()
    }
    
    private fun buildSystemContext(jobName: String, triggerTime: Instant): String {
        return """
            # 定时任务执行
            
            - **任务名称**: $jobName
            - **触发时间**: $triggerTime
            - **执行类型**: 自动定时执行
            
            你正在执行一个预定的定时任务。请根据下面的任务要求完成工作。
        """.trimIndent()
    }
    
    private suspend fun getRelevantHistory(jobName: String): List<ExecutionRecord> {
        return memoryService.search(
            query = "cronJob:$jobName",
            type = MemoryType.EXECUTION_RESULT,
            limit = 5
        ).map { memory ->
            ExecutionRecord(
                time = memory.metadata["triggerTime"] as String,
                summary = memory.content.take(500)
            )
        }
    }
}
```

### 5.2 预定义任务模板

```kotlin
/**
 * 预定义的定时任务模板
 */
object ScheduledTaskTemplates {
    
    /**
     * 每日报告模板
     */
    val DAILY_REPORT = CronAction.AgentTask(
        agent = "reporter",
        task = """
            生成每日工作报告，包含：
            
            1. **今日完成的任务**
               - 列出所有完成的任务
               - 说明每个任务的成果
            
            2. **遇到的问题**
               - 描述遇到的问题
               - 说明解决方案或当前状态
            
            3. **明日计划**
               - 列出计划执行的任务
               - 说明优先级
            
            4. **数据统计**
               - 任务完成数量
               - 代码提交数量（如适用）
               - 其他相关指标
            
            请从系统记录和对话历史中提取信息，生成结构化的报告。
        """.trimIndent(),
        context = mapOf(
            "format" to "markdown",
            "include_metrics" to true
        ),
        timeout = 10.minutes
    )
    
    /**
     * 代码审查模板
     */
    val CODE_REVIEW = CronAction.AgentTask(
        agent = "developer",
        task = """
            执行代码审查，关注以下方面：
            
            1. **代码质量**
               - 代码风格一致性
               - 命名规范
               - 注释完整性
            
            2. **潜在问题**
               - 可能的 bug
               - 安全隐患
               - 性能问题
            
            3. **改进建议**
               - 架构优化
               - 代码重构
               - 最佳实践应用
            
            请审查最近的代码变更，生成详细的审查报告。
        """.trimIndent(),
        timeout = 30.minutes
    )
    
    /**
     * 日志分析模板
     */
    val LOG_ANALYSIS = CronAction.AgentTask(
        agent = "developer",
        task = """
            分析系统日志，关注：
            
            1. **错误和警告**
               - 识别所有错误
               - 分析错误原因
               - 提出修复建议
            
            2. **性能问题**
               - 慢查询
               - 资源使用异常
               - 瓶颈分析
            
            3. **安全事件**
               - 异常访问
               - 可疑操作
               - 安全建议
            
            请分析最近 24 小时的日志，生成分析报告。
        """.trimIndent(),
        timeout = 20.minutes
    )
}
```

---

## 6. 执行监控与历史

### 6.1 执行历史记录

```kotlin
/**
 * Cron 执行历史记录器
 */
class CronExecutionHistoryRecorder(
    private val storage: PersistentStorage
) {
    
    /**
     * 记录执行开始
     */
    suspend fun recordStart(
        jobName: String,
        triggerTime: Instant,
        action: CronAction
    ): String {
        val executionId = UUID.randomUUID().toString()
        
        val record = CronExecutionRecord(
            id = executionId,
            jobName = jobName,
            triggerTime = triggerTime,
            startTime = Instant.now(),
            status = ExecutionStatus.RUNNING,
            actionType = action::class.simpleName ?: "Unknown"
        )
        
        storage.set("cron:execution:$executionId", Json.encodeToString(record))
        
        // 添加到任务执行列表
        addToJobHistory(jobName, executionId)
        
        return executionId
    }
    
    /**
     * 记录执行完成
     */
    suspend fun recordComplete(
        executionId: String,
        result: Any,
        summary: String?
    ) {
        updateRecord(executionId) { record ->
            record.copy(
                status = ExecutionStatus.COMPLETED,
                endTime = Instant.now(),
                resultSummary = summary
            )
        }
    }
    
    /**
     * 记录执行失败
     */
    suspend fun recordFailed(
        executionId: String,
        error: String
    ) {
        updateRecord(executionId) { record ->
            record.copy(
                status = ExecutionStatus.FAILED,
                endTime = Instant.now(),
                error = error
            )
        }
    }
    
    /**
     * 获取任务执行历史
     */
    suspend fun getHistory(
        jobName: String,
        limit: Int = 10
    ): List<CronExecutionRecord> {
        val ids = getJobHistoryIds(jobName, limit)
        return ids.mapNotNull { id ->
            storage.get("cron:execution:$id")?.let {
                Json.decodeFromString<CronExecutionRecord>(it)
            }
        }
    }
    
    /**
     * 获取执行统计
     */
    suspend fun getStatistics(jobName: String, days: Int = 7): JobStatistics {
        val history = getHistory(jobName, limit = 100)
        val cutoff = Instant.now().minus(days.toLong(), ChronoUnit.DAYS)
        val recent = history.filter { it.triggerTime > cutoff }
        
        return JobStatistics(
            totalRuns = recent.size,
            successCount = recent.count { it.status == ExecutionStatus.COMPLETED },
            failureCount = recent.count { it.status == ExecutionStatus.FAILED },
            averageDuration = recent
                .filter { it.endTime != null }
                .map { Duration.between(it.startTime, it.endTime).toMillis() }
                .average()
                .let { Duration.ofMillis(it.toLong()) },
            lastRun = recent.maxByOrNull { it.triggerTime },
            nextRun = calculateNextRun(jobName)
        )
    }
}

data class CronExecutionRecord(
    val id: String,
    val jobName: String,
    val triggerTime: Instant,
    val startTime: Instant,
    val endTime: Instant? = null,
    val status: ExecutionStatus,
    val actionType: String,
    val resultSummary: String? = null,
    val error: String? = null
)

enum class ExecutionStatus {
    RUNNING, COMPLETED, FAILED, CANCELLED
}

data class JobStatistics(
    val totalRuns: Int,
    val successCount: Int,
    val failureCount: Int,
    val averageDuration: Duration,
    val lastRun: CronExecutionRecord?,
    val nextRun: Instant?
)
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

```kotlin
/**
 * Cron LLM 任务事件
 */

// 任务开始事件
data class CronAgentTaskStartedEvent(
    val jobName: String,
    val agent: String,
    val taskDescription: String,
    val triggerTime: Instant,
    override val timestamp: Instant = Instant.now()
) : CronEvent()

// 任务完成事件
data class CronAgentTaskCompletedEvent(
    val jobName: String,
    val agent: String,
    val taskId: String,
    val result: AgentTaskResult,
    val duration: Duration,
    override val timestamp: Instant = Instant.now()
) : CronEvent()

// 任务失败事件
data class CronAgentTaskFailedEvent(
    val jobName: String,
    val agent: String,
    val error: String,
    override val timestamp: Instant = Instant.now()
) : CronEvent()
```

---

## 9. 最佳实践

### 9.1 任务设计建议

1. **明确的任务描述**
   - 使用清晰、具体的语言描述任务
   - 列出期望的输出格式
   - 提供必要的上下文信息

2. **合理的超时设置**
   - 根据任务复杂度设置超时
   - 预留足够的 LLM 响应时间
   - 考虑网络延迟因素

3. **历史数据利用**
   - 在上下文中包含历史执行信息
   - 让 Agent 能够对比和改进

4. **结果保存**
   - 启用结果保存便于追溯
   - 使用有意义的标签分类

### 9.2 调度建议

```yaml
# 推荐的调度时间
scheduling-best-practices:
  # 报告类任务 - 在工作结束时
  reports: "0 18 * * 1-5"  # 周一到周五 18:00
  
  # 检查类任务 - 在工作开始前
  checks: "0 8 * * *"      # 每天 08:00
  
  # 分析类任务 - 在低峰期
  analysis: "0 2 * * *"    # 每天凌晨 2:00
  
  # 避免同时运行多个 LLM 任务
  # 错开 5-10 分钟
```

---

下一篇: 返回 [README](../README.md)
