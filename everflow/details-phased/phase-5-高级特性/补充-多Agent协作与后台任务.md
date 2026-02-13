# 补充 - 多 Agent 协作与后台任务

> 参考 Oh-My-OpenCode 的 Sisyphus 编排系统设计

## 1. Agent 角色体系

### 1.1 完整 Agent 角色定义

基于 Oh-My-OpenCode 的 Sisyphus 系统，定义更完善的 Agent 角色：

```kotlin
/**
 * 完整的 Agent 角色体系
 */
object AgentRoles {
    
    // ========== 核心协调 Agent ==========
    
    val SISYPHUS = AgentSpec(
        name = "sisyphus",
        displayName = "🪨 Sisyphus 主协调器",
        role = AgentRole(
            type = RoleType.ORCHESTRATOR,
            description = "任务协调专家，如西西弗斯般永不放弃",
            responsibilities = listOf(
                "解析用户意图，识别隐含需求",
                "根据代码库成熟度调整策略",
                "将工作委托给专业子 Agent",
                "并行执行以最大化吞吐量",
                "跟踪 TODO 直到全部完成"
            ),
            constraints = listOf(
                "除非用户明确要求实现，否则不直接开始编码",
                "有专家可用时绝不单独工作"
            )
        ),
        model = "claude-opus-4",
        thinking = ThinkingConfig(enabled = true, budgetTokens = 32000),
        delegateTargets = setOf("oracle", "librarian", "explore", "developer", "hephaestus")
    )
    
    // ========== 规划 Agent ==========
    
    val PROMETHEUS = AgentSpec(
        name = "prometheus",
        displayName = "📋 Prometheus 规划师",
        role = AgentRole(
            type = RoleType.PLANNER,
            description = "战略规划师，通过访谈模式创建详细工作计划",
            responsibilities = listOf(
                "通过迭代提问深入理解需求",
                "生成详细的任务分解计划",
                "定义验收标准和防护措施"
            )
        ),
        model = "claude-opus-4",
        thinking = ThinkingConfig(enabled = true, budgetTokens = 32000)
    )
    
    val METIS = AgentSpec(
        name = "metis",
        displayName = "🔍 Metis 需求分析师",
        role = AgentRole(
            type = RoleType.REVIEWER,
            description = "计划顾问，预规划分析",
            responsibilities = listOf(
                "识别隐藏意图和模糊点",
                "发现 AI 可能失败的点",
                "提出澄清问题"
            )
        ),
        model = "claude-opus-4"
    )
    
    val MOMUS = AgentSpec(
        name = "momus",
        displayName = "📝 Momus 计划审查员",
        role = AgentRole(
            type = RoleType.REVIEWER,
            description = "计划审查员，验证计划的清晰度、可验证性和完整性",
            responsibilities = listOf(
                "审查计划是否符合标准",
                "检查任务的可验证性",
                "确保没有遗漏"
            )
        ),
        model = "gpt-5.2"
    )
    
    // ========== 执行 Agent ==========
    
    val HEPHAESTUS = AgentSpec(
        name = "hephaestus",
        displayName = "🔨 Hephaestus 深度工匠",
        role = AgentRole(
            type = RoleType.EXECUTOR,
            description = "合法的工匠。自主深度工作者，目标导向执行",
            responsibilities = listOf(
                "在行动前进行深入研究",
                "端到端完成任务，不中途停止",
                "搜索现有代码库以匹配项目风格",
                "精准如大师工匠，只写必要的代码"
            ),
            constraints = listOf(
                "给他目标而不是步骤，他自己决定步骤"
            )
        ),
        model = "gpt-5.2-codex",
        thinking = ThinkingConfig(enabled = true, budgetTokens = 20000)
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
            )
        ),
        model = "claude-sonnet-4",
        toolPolicy = ToolPolicy(
            allow = setOf("read", "write", "edit", "bash", "lsp_diagnostics", "lsp_rename"),
            deny = setOf("sessions_spawn", "delegate_task")
        )
    )
    
    // ========== 研究 Agent ==========
    
    val ORACLE = AgentSpec(
        name = "oracle",
        displayName = "🔮 Oracle 架构顾问",
        role = AgentRole(
            type = RoleType.REVIEWER,
            description = "只读咨询 Agent，高质量推理用于调试和架构",
            responsibilities = listOf(
                "复杂架构设计",
                "代码审查",
                "调试困难问题"
            ),
            constraints = listOf(
                "只读：不能写入、编辑或委托"
            )
        ),
        model = "gpt-5.2",
        thinking = ThinkingConfig(enabled = true, budgetTokens = 20000),
        toolPolicy = ToolPolicy(
            allow = setOf("read", "glob", "grep", "lsp_diagnostics", "lsp_goto_definition"),
            deny = setOf("write", "edit", "bash", "sessions_spawn", "delegate_task")
        )
    )
    
    val LIBRARIAN = AgentSpec(
        name = "librarian",
        displayName = "📚 Librarian 文档研究员",
        role = AgentRole(
            type = RoleType.RESEARCHER,
            description = "多仓库分析、文档查找、开源实现示例",
            responsibilities = listOf(
                "搜索官方文档",
                "查找开源实现",
                "分析外部代码库"
            )
        ),
        model = "claude-sonnet-4",
        toolPolicy = ToolPolicy(
            allow = setOf("read", "glob", "grep", "web_search", "web_fetch", "context7"),
            deny = setOf("write", "edit", "delegate_task")
        )
    )
    
    val EXPLORE = AgentSpec(
        name = "explore",
        displayName = "🔍 Explore 代码探索者",
        role = AgentRole(
            type = RoleType.RESEARCHER,
            description = "快速代码库探索和上下文 grep",
            responsibilities = listOf(
                "快速搜索代码库",
                "找出文件结构",
                "定位相关代码"
            )
        ),
        model = "claude-haiku-4",  // 使用快速模型
        toolPolicy = ToolPolicy(
            allow = setOf("read", "glob", "grep", "lsp_symbols"),
            deny = setOf("write", "edit", "delegate_task")
        )
    )
    
    // ========== 专业 Agent ==========
    
    val FRONTEND_ENGINEER = AgentSpec(
        name = "frontend-engineer",
        displayName = "🎨 Frontend Engineer 前端工程师",
        role = AgentRole(
            type = RoleType.EXECUTOR,
            description = "设计师转开发者，即使没有设计稿也能打造惊艳的 UI/UX",
            responsibilities = listOf(
                "前端开发",
                "UI/UX 设计实现",
                "动画和样式"
            )
        ),
        model = "gemini-3-pro"
    )
    
    val MULTIMODAL_LOOKER = AgentSpec(
        name = "multimodal-looker",
        displayName = "👁️ Multimodal Looker 多模态分析员",
        role = AgentRole(
            type = RoleType.RESEARCHER,
            description = "分析需要超越原始文本的媒体文件（PDF、图片、图表）",
            responsibilities = listOf(
                "分析图片内容",
                "提取 PDF 信息",
                "解读图表和架构图"
            )
        ),
        model = "gemini-3-flash"
    )
}
```

---

## 2. 后台任务系统

### 2.1 后台任务执行

```kotlin
/**
 * 后台任务执行器
 * 支持并行运行多个 Agent
 */
class BackgroundTaskExecutor(
    private val sessionManager: SessionManager,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) {
    
    data class BackgroundTask(
        val id: String,
        val agentName: String,
        val prompt: String,
        val status: TaskStatus,
        val result: String? = null,
        val startedAt: Instant = Instant.now(),
        val completedAt: Instant? = null
    )
    
    enum class TaskStatus {
        RUNNING,
        COMPLETED,
        FAILED,
        CANCELLED
    }
    
    private val tasks = ConcurrentHashMap<String, BackgroundTask>()
    private val jobs = ConcurrentHashMap<String, Job>()
    
    /**
     * 在后台启动任务
     */
    fun spawn(
        agentName: String,
        prompt: String,
        loadSkills: List<String> = emptyList()
    ): String {
        val taskId = "bg_${IdGenerator.shortUuid()}"
        
        val task = BackgroundTask(
            id = taskId,
            agentName = agentName,
            prompt = prompt,
            status = TaskStatus.RUNNING
        )
        tasks[taskId] = task
        
        val job = scope.launch {
            try {
                val sessionId = sessionManager.spawn(
                    agentName = agentName,
                    task = prompt,
                    context = AgentContext(
                        metadata = mapOf("skills" to loadSkills)
                    )
                )
                
                val result = sessionManager.await(sessionId)
                
                tasks[taskId] = task.copy(
                    status = TaskStatus.COMPLETED,
                    result = result.output,
                    completedAt = Instant.now()
                )
                
            } catch (e: CancellationException) {
                tasks[taskId] = task.copy(
                    status = TaskStatus.CANCELLED,
                    completedAt = Instant.now()
                )
            } catch (e: Exception) {
                tasks[taskId] = task.copy(
                    status = TaskStatus.FAILED,
                    result = "Error: ${e.message}",
                    completedAt = Instant.now()
                )
            }
        }
        
        jobs[taskId] = job
        
        return taskId
    }
    
    /**
     * 获取任务结果
     */
    fun getOutput(taskId: String): BackgroundTask? {
        return tasks[taskId]
    }
    
    /**
     * 取消任务
     */
    fun cancel(taskId: String): Boolean {
        val job = jobs[taskId] ?: return false
        job.cancel()
        return true
    }
    
    /**
     * 取消所有任务
     */
    fun cancelAll() {
        jobs.values.forEach { it.cancel() }
    }
    
    /**
     * 列出所有任务
     */
    fun listTasks(): List<BackgroundTask> {
        return tasks.values.toList()
    }
}
```

### 2.2 并行探索模式

```kotlin
/**
 * 并行探索执行器
 * 同时启动多个探索任务，快速收集信息
 */
class ParallelExplorer(
    private val backgroundExecutor: BackgroundTaskExecutor
) {
    
    /**
     * 并行探索多个问题
     */
    suspend fun explore(queries: List<String>): Map<String, String> {
        // 同时启动所有探索任务
        val taskIds = queries.map { query ->
            backgroundExecutor.spawn(
                agentName = "explore",
                prompt = query
            )
        }
        
        // 等待所有任务完成
        val results = mutableMapOf<String, String>()
        
        for ((index, taskId) in taskIds.withIndex()) {
            // 轮询等待结果
            while (true) {
                val task = backgroundExecutor.getOutput(taskId)
                when (task?.status) {
                    BackgroundTaskExecutor.TaskStatus.COMPLETED -> {
                        results[queries[index]] = task.result ?: ""
                        break
                    }
                    BackgroundTaskExecutor.TaskStatus.FAILED,
                    BackgroundTaskExecutor.TaskStatus.CANCELLED -> {
                        results[queries[index]] = "Failed: ${task.result}"
                        break
                    }
                    else -> delay(500)
                }
            }
        }
        
        return results
    }
    
    /**
     * 火力全开探索（不等待结果）
     */
    fun fireAndForget(queries: List<String>): List<String> {
        return queries.map { query ->
            backgroundExecutor.spawn(
                agentName = "explore",
                prompt = query
            )
        }
    }
}
```

---

## 3. 任务委托系统

### 3.1 类别化委托

```kotlin
/**
 * 任务类别
 * 基于领域优化模型分配
 */
enum class TaskCategory(
    val description: String,
    val defaultModel: String
) {
    VISUAL_ENGINEERING(
        "前端、UI/UX、设计、样式、动画",
        "gemini-3-pro"
    ),
    ULTRABRAIN(
        "深度逻辑推理、复杂架构决策",
        "gpt-5.2"
    ),
    ARTISTRY(
        "高度创意/艺术性任务、新颖想法",
        "claude-opus-4"
    ),
    QUICK(
        "简单任务 - 单文件修改、拼写错误、简单修改",
        "claude-haiku-4"
    ),
    UNSPECIFIED_LOW(
        "不属于其他类别的任务，低工作量",
        "claude-sonnet-4"
    ),
    UNSPECIFIED_HIGH(
        "不属于其他类别的任务，高工作量",
        "claude-opus-4"
    ),
    WRITING(
        "文档、散文、技术写作",
        "claude-opus-4"
    )
}

/**
 * 委托任务参数
 */
data class DelegateTaskParams(
    // 选择一：指定类别
    val category: TaskCategory? = null,
    
    // 选择二：指定 Agent
    val agentName: String? = null,
    
    // 任务描述
    val prompt: String,
    
    // 要加载的技能
    val loadSkills: List<String> = emptyList(),
    
    // 是否后台运行
    val runInBackground: Boolean = false,
    
    // 恢复之前的会话
    val resume: String? = null
)

/**
 * 智能委托服务
 */
class SmartDelegationService(
    private val sessionManager: SessionManager,
    private val backgroundExecutor: BackgroundTaskExecutor,
    private val skillRegistry: SkillRegistry
) {
    
    /**
     * 执行委托
     */
    suspend fun delegate(params: DelegateTaskParams): DelegateResult {
        // 确定目标 Agent
        val agentName = params.agentName 
            ?: getCategoryAgent(params.category!!)
        
        // 加载技能
        val enrichedPrompt = enrichWithSkills(params.prompt, params.loadSkills)
        
        return if (params.runInBackground) {
            // 后台执行
            val taskId = backgroundExecutor.spawn(agentName, enrichedPrompt, params.loadSkills)
            DelegateResult.Background(taskId)
        } else if (params.resume != null) {
            // 恢复会话
            val result = sessionManager.send(params.resume, enrichedPrompt)
            DelegateResult.Completed(result.getContentOrNull() ?: "")
        } else {
            // 同步执行
            val sessionId = sessionManager.spawn(agentName, enrichedPrompt)
            val result = sessionManager.await(sessionId)
            DelegateResult.Completed(result.output ?: "")
        }
    }
    
    private fun getCategoryAgent(category: TaskCategory): String {
        return when (category) {
            TaskCategory.VISUAL_ENGINEERING -> "frontend-engineer"
            TaskCategory.ULTRABRAIN -> "oracle"
            TaskCategory.ARTISTRY -> "developer"
            TaskCategory.QUICK -> "developer"
            TaskCategory.UNSPECIFIED_LOW -> "developer"
            TaskCategory.UNSPECIFIED_HIGH -> "hephaestus"
            TaskCategory.WRITING -> "reporter"
        }
    }
    
    private suspend fun enrichWithSkills(prompt: String, skills: List<String>): String {
        if (skills.isEmpty()) return prompt
        
        val skillInstructions = skills.mapNotNull { skillName ->
            skillRegistry.get(skillName)?.instructions
        }.joinToString("\n\n")
        
        return """
            $prompt
            
            ## 必须遵循的技能指南
            $skillInstructions
        """.trimIndent()
    }
}

/**
 * 委托结果
 */
sealed class DelegateResult {
    data class Completed(val output: String) : DelegateResult()
    data class Background(val taskId: String) : DelegateResult()
    data class Error(val message: String) : DelegateResult()
}
```

---

## 4. TODO 强制执行系统

### 4.1 增强的 TODO 管理

```kotlin
/**
 * TODO 项
 */
@Serializable
data class TodoItem(
    val id: String,
    val content: String,
    val status: TodoStatus,
    val priority: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)

enum class TodoStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED
}

/**
 * TODO 管理器
 */
class TodoManager {
    private val todos = ConcurrentHashMap<String, TodoItem>()
    
    /**
     * 创建 TODO 列表
     */
    fun createTodos(items: List<String>): List<TodoItem> {
        return items.mapIndexed { index, content ->
            val todo = TodoItem(
                id = IdGenerator.uuid(),
                content = content,
                status = if (index == 0) TodoStatus.IN_PROGRESS else TodoStatus.PENDING,
                priority = items.size - index
            )
            todos[todo.id] = todo
            todo
        }
    }
    
    /**
     * 标记完成
     */
    fun complete(id: String): Boolean {
        val todo = todos[id] ?: return false
        todos[id] = todo.copy(
            status = TodoStatus.COMPLETED,
            completedAt = System.currentTimeMillis()
        )
        
        // 自动将下一个 pending 标记为 in_progress
        val nextPending = todos.values
            .filter { it.status == TodoStatus.PENDING }
            .maxByOrNull { it.priority }
        
        if (nextPending != null) {
            todos[nextPending.id] = nextPending.copy(status = TodoStatus.IN_PROGRESS)
        }
        
        return true
    }
    
    /**
     * 获取未完成的 TODO
     */
    fun getPending(): List<TodoItem> {
        return todos.values
            .filter { it.status in setOf(TodoStatus.PENDING, TodoStatus.IN_PROGRESS) }
            .sortedByDescending { it.priority }
    }
    
    /**
     * 检查是否全部完成
     */
    fun isAllCompleted(): Boolean {
        return todos.values.all { 
            it.status in setOf(TodoStatus.COMPLETED, TodoStatus.CANCELLED) 
        }
    }
}

/**
 * TODO 延续强制 Hook
 */
class TodoContinuationHook(
    private val todoManager: TodoManager
) : Hook {
    
    override val name = "todo-continuation"
    override val trigger = HookTrigger.POST_LLM_CALL
    override val priority = 100
    
    private val completionPatterns = listOf(
        Regex("""done|完成|finished|结束|complete""", RegexOption.IGNORE_CASE),
        Regex("""that's all|就这些|nothing more""", RegexOption.IGNORE_CASE)
    )
    
    override suspend fun execute(context: HookContext): HookResult {
        val response = context.response as? CompletionResponse ?: return HookResult.Continue
        
        // 检查是否想要停止
        val wantsToStop = completionPatterns.any { it.containsMatchIn(response.content) }
        
        if (!wantsToStop) return HookResult.Continue
        
        // 检查是否有未完成的 TODO
        val pendingTodos = todoManager.getPending()
        
        if (pendingTodos.isNotEmpty()) {
            val todoList = pendingTodos.mapIndexed { i, todo ->
                "${i + 1}. [${if (todo.status == TodoStatus.IN_PROGRESS) "🔄" else "⏳"}] ${todo.content}"
            }.joinToString("\n")
            
            return HookResult.Modify(context.with(
                "systemReminder" to """
                    [SYSTEM REMINDER - TODO CONTINUATION]
                    
                    ⚠️ 检测到 ${pendingTodos.size} 个未完成的 TODO：
                    
                    $todoList
                    
                    你必须继续处理这些任务。不完成不罢休！
                    
                    请继续工作，完成后使用 todowrite 工具标记完成。
                """.trimIndent()
            ))
        }
        
        return HookResult.Continue
    }
}
```

---

## 5. Ralph Loop - 自引用开发循环

### 5.1 Ralph Loop 实现

```kotlin
/**
 * Ralph Loop - 自引用开发循环
 * 持续执行直到任务完成
 */
class RalphLoop(
    private val sessionManager: SessionManager,
    private val config: RalphLoopConfig = RalphLoopConfig()
) {
    
    data class RalphLoopConfig(
        val maxIterations: Int = 100,
        val completionMarker: String = "✓ DONE",
        val continuePrompt: String = "Continue working on the task. Don't stop until complete."
    )
    
    private var currentIteration = 0
    private var isRunning = false
    
    /**
     * 启动 Ralph Loop
     */
    suspend fun start(
        agentName: String,
        initialPrompt: String,
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): RalphLoopResult {
        isRunning = true
        currentIteration = 0
        
        val sessionId = sessionManager.spawn(agentName, initialPrompt)
        
        while (isRunning && currentIteration < config.maxIterations) {
            currentIteration++
            
            val result = sessionManager.await(sessionId)
            val output = result.output ?: ""
            
            onProgress(currentIteration, output)
            
            // 检查完成标记
            if (output.contains(config.completionMarker)) {
                return RalphLoopResult.Completed(
                    iterations = currentIteration,
                    finalOutput = output
                )
            }
            
            // 检查是否 Agent 主动完成
            if (result.state == SessionState.COMPLETED && !output.contains("continue")) {
                // Agent 认为完成了，但没有标记，继续推动
                sessionManager.send(sessionId, config.continuePrompt)
            }
        }
        
        return if (isRunning) {
            RalphLoopResult.MaxIterations(currentIteration)
        } else {
            RalphLoopResult.Cancelled(currentIteration)
        }
    }
    
    /**
     * 取消循环
     */
    fun cancel() {
        isRunning = false
    }
}

/**
 * Ralph Loop 结果
 */
sealed class RalphLoopResult {
    data class Completed(val iterations: Int, val finalOutput: String) : RalphLoopResult()
    data class MaxIterations(val iterations: Int) : RalphLoopResult()
    data class Cancelled(val iterations: Int) : RalphLoopResult()
}
```

---

## 6. 关键词触发系统

### 6.1 Ultrawork 模式

```kotlin
/**
 * 关键词检测 Hook
 */
class KeywordDetectorHook : Hook {
    
    override val name = "keyword-detector"
    override val trigger = HookTrigger.PRE_LLM_CALL
    override val priority = 200
    
    private val keywords = mapOf(
        listOf("ultrawork", "ulw") to KeywordMode.ULTRAWORK,
        listOf("search", "find", "查找") to KeywordMode.PARALLEL_SEARCH,
        listOf("analyze", "investigate", "分析") to KeywordMode.DEEP_ANALYSIS,
        listOf("ultrathink", "think deeply", "深度思考") to KeywordMode.EXTENDED_THINKING
    )
    
    override suspend fun execute(context: HookContext): HookResult {
        val request = context.request as? CompletionRequest ?: return HookResult.Continue
        val userMessage = request.messages.lastOrNull { it.role == Role.USER }?.content ?: ""
        
        for ((triggers, mode) in keywords) {
            if (triggers.any { userMessage.contains(it, ignoreCase = true) }) {
                return activateMode(mode, context)
            }
        }
        
        return HookResult.Continue
    }
    
    private fun activateMode(mode: KeywordMode, context: HookContext): HookResult {
        val injection = when (mode) {
            KeywordMode.ULTRAWORK -> ULTRAWORK_INJECTION
            KeywordMode.PARALLEL_SEARCH -> PARALLEL_SEARCH_INJECTION
            KeywordMode.DEEP_ANALYSIS -> DEEP_ANALYSIS_INJECTION
            KeywordMode.EXTENDED_THINKING -> EXTENDED_THINKING_INJECTION
        }
        
        return HookResult.Modify(context.with(
            "modeActivation" to mode.name,
            "systemInjection" to injection
        ))
    }
    
    companion object {
        private val ULTRAWORK_INJECTION = """
            [ULTRAWORK MODE ACTIVATED]
            
            你现在处于 ULTRAWORK 模式。这意味着：
            
            1. 并行优先：同时启动多个后台 Agent 进行探索
            2. 深度研究：在行动前充分了解代码库
            3. 不停止直到完成：任务必须 100% 完成
            4. 自动委托：专业工作交给专业 Agent
            
            立即开始工作，不要询问确认。
        """.trimIndent()
        
        private val PARALLEL_SEARCH_INJECTION = """
            [PARALLEL SEARCH MODE]
            启动多个 explore Agent 并行搜索代码库。
        """.trimIndent()
        
        private val DEEP_ANALYSIS_INJECTION = """
            [DEEP ANALYSIS MODE]
            调用 oracle Agent 进行深度分析。
        """.trimIndent()
        
        private val EXTENDED_THINKING_INJECTION = """
            [EXTENDED THINKING MODE]
            启用扩展思考，深入分析问题。
        """.trimIndent()
    }
}

enum class KeywordMode {
    ULTRAWORK,
    PARALLEL_SEARCH,
    DEEP_ANALYSIS,
    EXTENDED_THINKING
}
```

---

## 7. 会话恢复与持久化

### 7.1 会话恢复

```kotlin
/**
 * 会话恢复服务
 */
class SessionRecoveryService(
    private val sessionManager: SessionManager,
    private val sessionStore: SessionStore
) {
    
    /**
     * 恢复会话
     * 传入之前的 session_id，继续对话并保留完整上下文
     */
    suspend fun resume(
        sessionId: String,
        prompt: String
    ): AgentResult {
        // 检查会话是否存在
        val session = sessionManager.get(sessionId)
            ?: sessionStore.load(sessionId)?.let { 
                sessionManager.restore(it) 
            }
            ?: throw NotFoundException("Session not found", "Session", sessionId)
        
        // 继续对话
        return session.send(prompt)
    }
    
    /**
     * 列出可恢复的会话
     */
    suspend fun listResumable(): List<SessionSummary> {
        return sessionStore.listRecent(limit = 20).map { session ->
            SessionSummary(
                id = session.id,
                agentName = session.agent.name,
                lastMessage = session.lastMessage,
                lastActiveAt = session.lastActiveAt,
                tokenUsage = session.totalTokens
            )
        }
    }
}

data class SessionSummary(
    val id: String,
    val agentName: String,
    val lastMessage: String,
    val lastActiveAt: Instant,
    val tokenUsage: Int
)
```

---

## 8. Tmux 可视化集成

### 8.1 多窗格显示

```kotlin
/**
 * Tmux 集成
 * 在单独的 tmux 窗格中显示后台 Agent
 */
class TmuxIntegration(
    private val config: TmuxConfig = TmuxConfig()
) {
    
    data class TmuxConfig(
        val enabled: Boolean = false,
        val layout: String = "main-vertical",  // main-vertical, tiled, even-horizontal
        val sessionName: String = "everflow-agents"
    )
    
    /**
     * 在新窗格中启动 Agent
     */
    fun spawnInPane(agentName: String, command: String): String {
        if (!config.enabled) return ""
        
        val paneId = "agent-${agentName}-${IdGenerator.shortUuid()}"
        
        // 创建新窗格
        Runtime.getRuntime().exec(arrayOf(
            "tmux", "split-window", "-t", config.sessionName,
            "-P", "-F", "#{pane_id}",
            command
        ))
        
        // 设置布局
        Runtime.getRuntime().exec(arrayOf(
            "tmux", "select-layout", "-t", config.sessionName, config.layout
        ))
        
        return paneId
    }
    
    /**
     * 关闭窗格
     */
    fun closePane(paneId: String) {
        if (!config.enabled) return
        
        Runtime.getRuntime().exec(arrayOf(
            "tmux", "kill-pane", "-t", paneId
        ))
    }
    
    /**
     * 检查是否在 tmux 中运行
     */
    fun isInTmux(): Boolean {
        return System.getenv("TMUX") != null
    }
}
```

---

这部分补充了 Oh-My-OpenCode 项目中的多 Agent 协作设计，包括完整的 Agent 角色体系、后台任务系统、TODO 强制执行、Ralph Loop、关键词触发等关键特性。
