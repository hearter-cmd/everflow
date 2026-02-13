# 补充 - Agent 间通信与协作

> 多 Agent 之间如何互相交流和协作

## 核心设计原则

```
┌────────────────────────────────────────────────────────────────────┐
│                     Agent 协作权限模型                              │
├────────────────────────────────────────────────────────────────────┤
│                                                                    │
│  ✅ 所有 Agent 可以做的事情：                                       │
│     • 参与讨论和头脑风暴                                            │
│     • 发表观点和建议                                                │
│     • 回应其他 Agent 的观点                                         │
│     • 读取共享黑板                                                  │
│                                                                    │
│  🔒 只有主 Agent (Sisyphus) 可以做的事情：                          │
│     • 发起讨论                                                      │
│     • 总结讨论结果                                                  │
│     • 分配任务给其他 Agent                                          │
│     • 做出最终决策                                                  │
│     • 写入共享黑板的关键决策                                         │
│                                                                    │
└────────────────────────────────────────────────────────────────────┘
```

## 1. Agent 角色与权限

### 1.1 角色权限定义

```kotlin
/**
 * Agent 权限级别
 */
enum class AgentPermission {
    // 讨论相关
    PARTICIPATE_DISCUSSION,   // 参与讨论
    START_DISCUSSION,         // 发起讨论（仅主 Agent）
    SUMMARIZE_DISCUSSION,     // 总结讨论（仅主 Agent）
    
    // 任务相关
    RECEIVE_TASK,            // 接收任务
    DELEGATE_TASK,           // 分配任务（仅主 Agent）
    
    // 决策相关
    MAKE_SUGGESTION,         // 提出建议
    MAKE_DECISION,           // 做出决策（仅主 Agent）
    
    // 黑板相关
    READ_BLACKBOARD,         // 读取黑板
    WRITE_BLACKBOARD,        // 写入黑板（受限）
    WRITE_DECISION           // 写入决策（仅主 Agent）
}

/**
 * Agent 角色类型
 */
enum class AgentRoleType(val permissions: Set<AgentPermission>) {
    
    /**
     * 主协调者 (Sisyphus)
     * 拥有所有权限
     */
    ORCHESTRATOR(setOf(
        AgentPermission.PARTICIPATE_DISCUSSION,
        AgentPermission.START_DISCUSSION,
        AgentPermission.SUMMARIZE_DISCUSSION,
        AgentPermission.RECEIVE_TASK,
        AgentPermission.DELEGATE_TASK,
        AgentPermission.MAKE_SUGGESTION,
        AgentPermission.MAKE_DECISION,
        AgentPermission.READ_BLACKBOARD,
        AgentPermission.WRITE_BLACKBOARD,
        AgentPermission.WRITE_DECISION
    )),
    
    /**
     * 专家顾问 (Oracle, Librarian 等)
     * 可以参与讨论、提建议，但不能分配任务或做决策
     */
    ADVISOR(setOf(
        AgentPermission.PARTICIPATE_DISCUSSION,
        AgentPermission.RECEIVE_TASK,
        AgentPermission.MAKE_SUGGESTION,
        AgentPermission.READ_BLACKBOARD,
        AgentPermission.WRITE_BLACKBOARD
    )),
    
    /**
     * 执行者 (Developer, Frontend Engineer 等)
     * 可以参与讨论、执行任务
     */
    EXECUTOR(setOf(
        AgentPermission.PARTICIPATE_DISCUSSION,
        AgentPermission.RECEIVE_TASK,
        AgentPermission.MAKE_SUGGESTION,
        AgentPermission.READ_BLACKBOARD,
        AgentPermission.WRITE_BLACKBOARD
    )),
    
    /**
     * 观察者
     * 只能观察讨论，不能参与
     */
    OBSERVER(setOf(
        AgentPermission.READ_BLACKBOARD
    ))
}

/**
 * 权限检查器
 */
class PermissionChecker {
    
    private val agentRoles = mapOf(
        "sisyphus" to AgentRoleType.ORCHESTRATOR,
        "oracle" to AgentRoleType.ADVISOR,
        "librarian" to AgentRoleType.ADVISOR,
        "developer" to AgentRoleType.EXECUTOR,
        "frontend-engineer" to AgentRoleType.EXECUTOR,
        "hephaestus" to AgentRoleType.EXECUTOR,
        "explore" to AgentRoleType.ADVISOR
    )
    
    fun hasPermission(agentName: String, permission: AgentPermission): Boolean {
        val role = agentRoles[agentName] ?: AgentRoleType.OBSERVER
        return permission in role.permissions
    }
    
    fun isOrchestrator(agentName: String): Boolean {
        return agentRoles[agentName] == AgentRoleType.ORCHESTRATOR
    }
    
    fun requirePermission(agentName: String, permission: AgentPermission) {
        if (!hasPermission(agentName, permission)) {
            throw PermissionDeniedException(
                "Agent '$agentName' does not have permission: $permission"
            )
        }
    }
}

class PermissionDeniedException(message: String) : Exception(message)
```

## 2. 头脑风暴会议

### 2.1 头脑风暴系统

```kotlin
/**
 * 头脑风暴会议
 * 所有 Agent 可以自由发表观点，但只有主 Agent 可以总结和做决策
 */
class BrainstormSession(
    val sessionId: String = IdGenerator.uuid(),
    val topic: String,
    val initiator: String,  // 必须是主 Agent
    val participants: Set<String>,
    private val permissionChecker: PermissionChecker
) {
    
    init {
        // 只有主 Agent 可以发起头脑风暴
        permissionChecker.requirePermission(initiator, AgentPermission.START_DISCUSSION)
    }
    
    /**
     * 观点/想法
     */
    data class Idea(
        val id: String = IdGenerator.uuid(),
        val author: String,
        val content: String,
        val type: IdeaType,
        val replyTo: String? = null,  // 回复哪个观点
        val timestamp: Long = System.currentTimeMillis(),
        val votes: MutableSet<String> = mutableSetOf()  // 支持的 Agent
    )
    
    enum class IdeaType {
        PROPOSAL,      // 提案
        QUESTION,      // 问题
        CONCERN,       // 顾虑
        SUPPORT,       // 支持
        OBJECTION,     // 反对
        ALTERNATIVE    // 替代方案
    }
    
    private val ideas = mutableListOf<Idea>()
    private val _ideaFlow = MutableSharedFlow<Idea>(replay = 100)
    val ideaFlow: SharedFlow<Idea> = _ideaFlow.asSharedFlow()
    
    private var summary: String? = null
    private var decisions: List<String> = emptyList()
    private var taskAssignments: List<TaskAssignment> = emptyList()
    
    data class TaskAssignment(
        val task: String,
        val assignee: String,
        val priority: Int = 0
    )
    
    /**
     * 发表观点（任何参与者都可以）
     */
    suspend fun contribute(
        author: String,
        content: String,
        type: IdeaType = IdeaType.PROPOSAL,
        replyTo: String? = null
    ): Idea {
        require(author in participants) { "Agent $author is not a participant" }
        permissionChecker.requirePermission(author, AgentPermission.PARTICIPATE_DISCUSSION)
        
        val idea = Idea(
            author = author,
            content = content,
            type = type,
            replyTo = replyTo
        )
        ideas.add(idea)
        _ideaFlow.emit(idea)
        
        return idea
    }
    
    /**
     * 支持某个观点
     */
    fun vote(voter: String, ideaId: String) {
        require(voter in participants) { "Agent $voter is not a participant" }
        ideas.find { it.id == ideaId }?.votes?.add(voter)
    }
    
    /**
     * 总结讨论（只有主 Agent 可以）
     */
    fun summarize(summaryContent: String, by: String) {
        permissionChecker.requirePermission(by, AgentPermission.SUMMARIZE_DISCUSSION)
        this.summary = summaryContent
    }
    
    /**
     * 做出决策（只有主 Agent 可以）
     */
    fun makeDecisions(decisionList: List<String>, by: String) {
        permissionChecker.requirePermission(by, AgentPermission.MAKE_DECISION)
        this.decisions = decisionList
    }
    
    /**
     * 分配任务（只有主 Agent 可以）
     */
    fun assignTasks(assignments: List<TaskAssignment>, by: String) {
        permissionChecker.requirePermission(by, AgentPermission.DELEGATE_TASK)
        this.taskAssignments = assignments
    }
    
    /**
     * 获取讨论上下文
     */
    fun getContext(): BrainstormContext {
        return BrainstormContext(
            topic = topic,
            ideas = ideas.toList(),
            summary = summary,
            decisions = decisions,
            taskAssignments = taskAssignments
        )
    }
    
    /**
     * 按投票数排序的热门观点
     */
    fun getTopIdeas(limit: Int = 10): List<Idea> {
        return ideas.sortedByDescending { it.votes.size }.take(limit)
    }
    
    /**
     * 按类型分组的观点
     */
    fun getIdeasByType(): Map<IdeaType, List<Idea>> {
        return ideas.groupBy { it.type }
    }
}

data class BrainstormContext(
    val topic: String,
    val ideas: List<BrainstormSession.Idea>,
    val summary: String?,
    val decisions: List<String>,
    val taskAssignments: List<BrainstormSession.TaskAssignment>
)
```

### 2.2 头脑风暴管理器

```kotlin
/**
 * 头脑风暴管理器
 */
class BrainstormManager(
    private val sessionManager: SessionManager,
    private val permissionChecker: PermissionChecker,
    private val messageBus: AgentMessageBus
) {
    
    private val activeSessions = ConcurrentHashMap<String, BrainstormSession>()
    
    /**
     * 发起头脑风暴（只有主 Agent 可以）
     */
    fun startBrainstorm(
        initiator: String,
        topic: String,
        participants: Set<String>,
        initialQuestion: String
    ): BrainstormSession {
        permissionChecker.requirePermission(initiator, AgentPermission.START_DISCUSSION)
        
        val session = BrainstormSession(
            topic = topic,
            initiator = initiator,
            participants = participants + initiator,
            permissionChecker = permissionChecker
        )
        
        activeSessions[session.sessionId] = session
        
        // 通知所有参与者
        participants.forEach { participant ->
            messageBus.send(AgentMessage(
                from = initiator,
                to = participant,
                type = MessageType.NOTIFICATION,
                content = """
                    你被邀请参加头脑风暴讨论！
                    
                    主题: $topic
                    问题: $initialQuestion
                    
                    请自由发表你的观点和建议。
                """.trimIndent(),
                metadata = mapOf(
                    "brainstormId" to session.sessionId,
                    "type" to "invitation"
                )
            ))
        }
        
        return session
    }
    
    /**
     * 自动化头脑风暴流程
     */
    suspend fun conductBrainstorm(
        initiator: String,
        topic: String,
        question: String,
        participants: List<String>,
        rounds: Int = 3
    ): BrainstormResult {
        // 1. 创建会话
        val session = startBrainstorm(initiator, topic, participants.toSet(), question)
        
        // 2. 第一轮：每个 Agent 发表初始观点
        for (participant in participants) {
            val response = askAgentForIdea(
                agentName = participant,
                prompt = """
                    ## 头脑风暴：$topic
                    
                    问题: $question
                    
                    请自由发表你的观点、建议或顾虑。
                    你可以提出任何想法，不用担心是否完美。
                """.trimIndent()
            )
            
            session.contribute(
                author = participant,
                content = response,
                type = BrainstormSession.IdeaType.PROPOSAL
            )
        }
        
        // 3. 后续轮次：Agent 之间互相回应
        for (round in 2..rounds) {
            for (participant in participants) {
                val existingIdeas = session.ideas.map { 
                    "[${it.author}] ${it.content.take(100)}..." 
                }.joinToString("\n")
                
                val response = askAgentForIdea(
                    agentName = participant,
                    prompt = """
                        ## 头脑风暴（第 $round 轮）：$topic
                        
                        已有观点：
                        $existingIdeas
                        
                        请：
                        1. 回应其他 Agent 的观点（支持、质疑或补充）
                        2. 或提出新的想法
                        3. 如果没有新的补充，回复 "[无补充]"
                    """.trimIndent()
                )
                
                if (!response.contains("[无补充]")) {
                    val type = detectIdeaType(response)
                    session.contribute(
                        author = participant,
                        content = response,
                        type = type
                    )
                }
            }
        }
        
        // 4. 主 Agent 总结（只有发起者可以）
        val summaryResponse = askAgentForSummary(
            agentName = initiator,
            session = session
        )
        session.summarize(summaryResponse.summary, by = initiator)
        session.makeDecisions(summaryResponse.decisions, by = initiator)
        session.assignTasks(summaryResponse.tasks, by = initiator)
        
        return BrainstormResult(
            sessionId = session.sessionId,
            topic = topic,
            ideas = session.ideas,
            topIdeas = session.getTopIdeas(),
            summary = summaryResponse.summary,
            decisions = summaryResponse.decisions,
            taskAssignments = summaryResponse.tasks
        )
    }
    
    private suspend fun askAgentForIdea(agentName: String, prompt: String): String {
        val agentSession = sessionManager.getOrCreate(agentName)
        val result = agentSession.send(prompt)
        return result.getContentOrNull() ?: ""
    }
    
    private suspend fun askAgentForSummary(
        agentName: String,
        session: BrainstormSession
    ): SummaryResponse {
        val ideasText = session.ideas.map { idea ->
            """
            [${idea.author}] (${idea.type}):
            ${idea.content}
            支持: ${idea.votes.size} 票
            """.trimIndent()
        }.joinToString("\n---\n")
        
        val agentSession = sessionManager.getOrCreate(agentName)
        val result = agentSession.send("""
            ## 请总结以下头脑风暴讨论
            
            主题: ${session.topic}
            
            所有观点：
            $ideasText
            
            请提供：
            1. **讨论总结**：主要观点和共识
            2. **决策列表**：基于讨论做出的决策
            3. **任务分配**：需要执行的任务及负责人
            
            回复格式：
            ```json
            {
                "summary": "讨论总结...",
                "decisions": ["决策1", "决策2"],
                "tasks": [
                    {"task": "任务描述", "assignee": "agent-name", "priority": 1}
                ]
            }
            ```
        """.trimIndent())
        
        return parseSummaryResponse(result.getContentOrNull() ?: "")
    }
    
    private fun detectIdeaType(content: String): BrainstormSession.IdeaType {
        return when {
            content.contains("同意") || content.contains("支持") || content.contains("+1") ->
                BrainstormSession.IdeaType.SUPPORT
            content.contains("担心") || content.contains("顾虑") || content.contains("风险") ->
                BrainstormSession.IdeaType.CONCERN
            content.contains("反对") || content.contains("不同意") ->
                BrainstormSession.IdeaType.OBJECTION
            content.contains("或者") || content.contains("另一种") || content.contains("替代") ->
                BrainstormSession.IdeaType.ALTERNATIVE
            content.contains("?") || content.contains("？") ->
                BrainstormSession.IdeaType.QUESTION
            else ->
                BrainstormSession.IdeaType.PROPOSAL
        }
    }
    
    private fun parseSummaryResponse(content: String): SummaryResponse {
        // 解析 JSON 响应
        return try {
            val json = content.substringAfter("```json").substringBefore("```")
            Json.decodeFromString<SummaryResponse>(json)
        } catch (e: Exception) {
            SummaryResponse(
                summary = content,
                decisions = emptyList(),
                tasks = emptyList()
            )
        }
    }
}

@Serializable
data class SummaryResponse(
    val summary: String,
    val decisions: List<String>,
    val tasks: List<BrainstormSession.TaskAssignment>
)

data class BrainstormResult(
    val sessionId: String,
    val topic: String,
    val ideas: List<BrainstormSession.Idea>,
    val topIdeas: List<BrainstormSession.Idea>,
    val summary: String,
    val decisions: List<String>,
    val taskAssignments: List<BrainstormSession.TaskAssignment>
)
```

---

## 3. 子 Agent 临时信息交换

### 3.1 临时信息缓存（不持久化）

```kotlin
/**
 * 临时信息交换系统
 * 子 Agent 之间可以相互询问缺失的信息
 * 特点：
 * - 不持久化到本地存储
 * - 有限时间内有效（TTL）
 * - 内存中临时存储
 * - 会话结束后自动清除
 */
class EphemeralInfoExchange(
    private val defaultTtl: Duration = Duration.ofMinutes(30),
    private val maxEntries: Int = 1000
) {
    
    /**
     * 临时信息条目
     */
    data class EphemeralEntry(
        val key: String,
        val value: Any,
        val provider: String,      // 提供信息的 Agent
        val createdAt: Instant = Instant.now(),
        val expiresAt: Instant,
        val accessCount: Int = 0
    ) {
        fun isExpired(): Boolean = Instant.now().isAfter(expiresAt)
    }
    
    // 内存缓存（不持久化！）
    private val cache = ConcurrentHashMap<String, EphemeralEntry>()
    
    // 定期清理过期条目
    private val cleanupJob: Job
    
    init {
        cleanupJob = CoroutineScope(Dispatchers.Default).launch {
            while (isActive) {
                delay(60_000)  // 每分钟清理一次
                cleanup()
            }
        }
    }
    
    /**
     * 提供临时信息（其他 Agent 可以查询）
     */
    fun provide(
        key: String,
        value: Any,
        provider: String,
        ttl: Duration = defaultTtl
    ) {
        // 检查容量
        if (cache.size >= maxEntries) {
            evictOldest()
        }
        
        cache[key] = EphemeralEntry(
            key = key,
            value = value,
            provider = provider,
            expiresAt = Instant.now().plus(ttl)
        )
    }
    
    /**
     * 查询临时信息
     */
    fun query(key: String): Any? {
        val entry = cache[key] ?: return null
        
        if (entry.isExpired()) {
            cache.remove(key)
            return null
        }
        
        // 更新访问计数
        cache[key] = entry.copy(accessCount = entry.accessCount + 1)
        
        return entry.value
    }
    
    /**
     * 检查信息是否存在且有效
     */
    fun has(key: String): Boolean {
        val entry = cache[key] ?: return false
        if (entry.isExpired()) {
            cache.remove(key)
            return false
        }
        return true
    }
    
    /**
     * 清理过期条目
     */
    private fun cleanup() {
        val now = Instant.now()
        cache.entries.removeIf { it.value.expiresAt.isBefore(now) }
    }
    
    /**
     * 驱逐最旧的条目
     */
    private fun evictOldest() {
        cache.entries
            .sortedBy { it.value.createdAt }
            .take(maxEntries / 10)  // 驱逐 10%
            .forEach { cache.remove(it.key) }
    }
    
    /**
     * 清除所有（会话结束时调用）
     */
    fun clear() {
        cache.clear()
    }
    
    /**
     * 关闭（释放资源）
     */
    fun shutdown() {
        cleanupJob.cancel()
        cache.clear()
    }
}
```

### 3.2 子 Agent 询问机制

```kotlin
/**
 * 子 Agent 信息询问服务
 * 允许子 Agent 之间相互询问缺失的信息
 */
class AgentInfoQueryService(
    private val ephemeralCache: EphemeralInfoExchange,
    private val messageBus: AgentMessageBus,
    private val sessionManager: SessionManager,
    private val permissionChecker: PermissionChecker
) {
    
    /**
     * 信息请求
     */
    data class InfoRequest(
        val requestId: String = IdGenerator.uuid(),
        val requester: String,
        val question: String,
        val context: String? = null,
        val timeout: Duration = Duration.ofSeconds(30)
    )
    
    /**
     * 信息响应
     */
    data class InfoResponse(
        val requestId: String,
        val responder: String,
        val answer: String,
        val confidence: Double = 1.0,
        val isFromCache: Boolean = false
    )
    
    // 等待响应的请求
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<InfoResponse?>>()
    
    /**
     * 询问其他 Agent（不经过主 Agent）
     * 
     * 注意：这是子 Agent 之间的直接通信
     * - 不需要主 Agent 批准
     * - 信息不会持久化
     * - 只在内存中临时存储
     */
    suspend fun askAgent(
        requester: String,
        targetAgent: String,
        question: String,
        context: String? = null
    ): InfoResponse? {
        // 权限检查：确保双方都可以参与讨论
        permissionChecker.requirePermission(requester, AgentPermission.PARTICIPATE_DISCUSSION)
        permissionChecker.requirePermission(targetAgent, AgentPermission.PARTICIPATE_DISCUSSION)
        
        // 先检查缓存
        val cacheKey = "${targetAgent}:${question.hashCode()}"
        val cached = ephemeralCache.query(cacheKey)
        if (cached != null) {
            return InfoResponse(
                requestId = IdGenerator.uuid(),
                responder = targetAgent,
                answer = cached.toString(),
                isFromCache = true
            )
        }
        
        // 发送请求
        val request = InfoRequest(
            requester = requester,
            question = question,
            context = context
        )
        
        val deferred = CompletableDeferred<InfoResponse?>()
        pendingRequests[request.requestId] = deferred
        
        messageBus.send(AgentMessage(
            from = requester,
            to = targetAgent,
            type = MessageType.REQUEST,
            content = buildRequestMessage(request),
            metadata = mapOf(
                "requestId" to request.requestId,
                "type" to "info_query",
                "ephemeral" to "true"  // 标记为临时信息
            )
        ))
        
        return try {
            withTimeout(request.timeout) {
                val response = deferred.await()
                
                // 缓存响应（临时）
                if (response != null) {
                    ephemeralCache.provide(
                        key = cacheKey,
                        value = response.answer,
                        provider = targetAgent,
                        ttl = Duration.ofMinutes(10)  // 10 分钟内有效
                    )
                }
                
                response
            }
        } catch (e: TimeoutCancellationException) {
            null
        } finally {
            pendingRequests.remove(request.requestId)
        }
    }
    
    /**
     * 广播询问（向所有在线 Agent 询问）
     */
    suspend fun broadcastAsk(
        requester: String,
        question: String,
        excludeAgents: Set<String> = emptySet()
    ): List<InfoResponse> {
        permissionChecker.requirePermission(requester, AgentPermission.PARTICIPATE_DISCUSSION)
        
        val responses = mutableListOf<InfoResponse>()
        val request = InfoRequest(requester = requester, question = question)
        
        // 广播请求
        messageBus.broadcast(requester, buildRequestMessage(request))
        
        // 收集响应（设置总超时）
        val collector = CoroutineScope(Dispatchers.Default).launch {
            messageBus.messages
                .filter { it.replyTo == request.requestId }
                .take(10)  // 最多收集 10 个响应
                .collect { msg ->
                    responses.add(InfoResponse(
                        requestId = request.requestId,
                        responder = msg.from,
                        answer = msg.content
                    ))
                }
        }
        
        delay(5000)  // 等待 5 秒收集响应
        collector.cancel()
        
        return responses
    }
    
    /**
     * 响应信息请求
     */
    suspend fun respondToQuery(
        responder: String,
        requestId: String,
        answer: String,
        confidence: Double = 1.0
    ) {
        val response = InfoResponse(
            requestId = requestId,
            responder = responder,
            answer = answer,
            confidence = confidence
        )
        
        // 完成等待的请求
        pendingRequests[requestId]?.complete(response)
    }
    
    private fun buildRequestMessage(request: InfoRequest): String {
        return buildString {
            appendLine("[INFO_QUERY]")
            appendLine("RequestId: ${request.requestId}")
            appendLine("Question: ${request.question}")
            if (request.context != null) {
                appendLine("Context: ${request.context}")
            }
            appendLine()
            appendLine("请根据你的知识回答上述问题。")
            appendLine("注意：此信息仅供临时参考，不会被持久化存储。")
        }
    }
}
```

### 3.3 使用示例

```kotlin
/**
 * 示例：Developer Agent 询问 Librarian Agent 关于某个库的用法
 */
suspend fun subAgentCommunicationExample(
    queryService: AgentInfoQueryService
) {
    // Developer 需要知道某个库的用法，但自己不清楚
    // 直接询问 Librarian，不需要通过 Sisyphus
    
    val response = queryService.askAgent(
        requester = "developer",
        targetAgent = "librarian",
        question = "Kotlin 协程中 SupervisorJob 和普通 Job 有什么区别？",
        context = "我正在实现一个并发任务管理器"
    )
    
    if (response != null) {
        println("Librarian 回答：${response.answer}")
        println("来自缓存：${response.isFromCache}")
        // 信息只在内存中临时存储，不会写入文件
    }
}

/**
 * 示例：Frontend Agent 询问多个 Agent 获取不同视角
 */
suspend fun broadcastQueryExample(
    queryService: AgentInfoQueryService
) {
    // Frontend 想了解 API 设计的最佳实践
    // 广播询问，收集多个 Agent 的观点
    
    val responses = queryService.broadcastAsk(
        requester = "frontend-engineer",
        question = "RESTful API 设计中，分页应该用 offset 还是 cursor？"
    )
    
    println("收到 ${responses.size} 个回答：")
    for (response in responses) {
        println("[${response.responder}]: ${response.answer.take(100)}...")
    }
    // 这些信息都是临时的，不会被持久化
}
```

### 3.4 临时信息的生命周期

```
┌────────────────────────────────────────────────────────────────────┐
│                  临时信息生命周期                                    │
├────────────────────────────────────────────────────────────────────┤
│                                                                    │
│  1. Agent A 询问 Agent B                                           │
│     │                                                              │
│     ▼                                                              │
│  2. Agent B 回答问题                                                │
│     │                                                              │
│     ▼                                                              │
│  3. 答案临时缓存在内存中                                            │
│     │  ├─ TTL: 10-30 分钟                                          │
│     │  ├─ 不写入文件                                                │
│     │  └─ 不同步到其他系统                                          │
│     │                                                              │
│     ▼                                                              │
│  4. 同一问题再次询问时，直接从缓存返回                               │
│     │                                                              │
│     ▼                                                              │
│  5. TTL 过期后，自动从内存删除                                       │
│     │                                                              │
│     ▼                                                              │
│  6. 会话结束时，所有临时信息被清除                                   │
│                                                                    │
│  ⚠️ 注意事项：                                                      │
│  • 临时信息不会影响 Agent 的持久记忆                                 │
│  • 主 Agent 不需要参与这种临时交流                                   │
│  • 适用于执行任务时的即时信息需求                                    │
│                                                                    │
└────────────────────────────────────────────────────────────────────┘
```

### 3.5 与持久化存储的区别

| 特性 | 临时信息交换 | 持久化存储 (Memory/Blackboard) |
|------|:-----------:|:-----------------------------:|
| 存储位置 | 内存 | 文件/数据库 |
| 生命周期 | TTL 过期自动删除 | 永久保存 |
| 需要主 Agent 批准 | ❌ | ✅（关键决策） |
| 可跨会话访问 | ❌ | ✅ |
| 用途 | 执行任务时的即时信息 | 重要知识和决策 |
| 示例 | "这个 API 怎么调用？" | "架构设计决策" |

---

## 4. Agent 消息总线

### 4.1 消息总线实现

```kotlin
/**
 * Agent 消息总线
 * 支持 Agent 之间的各种通信模式
 */
class AgentMessageBus(
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) {
    
    /**
     * Agent 间消息
     */
    @Serializable
    data class AgentMessage(
        val id: String = IdGenerator.uuid(),
        val from: String,           // 发送者 Agent 名称
        val to: String?,            // 接收者（null 表示广播）
        val type: MessageType,
        val content: String,
        val replyTo: String? = null, // 回复的消息 ID
        val metadata: Map<String, String> = emptyMap(),
        val timestamp: Long = System.currentTimeMillis()
    )
    
    enum class MessageType {
        REQUEST,        // 请求
        RESPONSE,       // 响应
        NOTIFICATION,   // 通知
        BROADCAST,      // 广播
        CONVERSATION    // 对话
    }
    
    // 消息流
    private val _messages = MutableSharedFlow<AgentMessage>(
        replay = 100,
        extraBufferCapacity = 1000
    )
    val messages: SharedFlow<AgentMessage> = _messages.asSharedFlow()
    
    // 等待响应的请求
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<AgentMessage>>()
    
    /**
     * 发送消息（不等待响应）
     */
    suspend fun send(message: AgentMessage) {
        _messages.emit(message)
    }
    
    /**
     * 发送请求并等待响应
     */
    suspend fun request(
        from: String,
        to: String,
        content: String,
        timeout: Duration = Duration.ofSeconds(60)
    ): AgentMessage {
        val requestId = IdGenerator.uuid()
        val deferred = CompletableDeferred<AgentMessage>()
        pendingRequests[requestId] = deferred
        
        val request = AgentMessage(
            id = requestId,
            from = from,
            to = to,
            type = MessageType.REQUEST,
            content = content
        )
        
        _messages.emit(request)
        
        return try {
            withTimeout(timeout) {
                deferred.await()
            }
        } finally {
            pendingRequests.remove(requestId)
        }
    }
    
    /**
     * 响应请求
     */
    suspend fun respond(
        to: String,
        replyTo: String,
        from: String,
        content: String
    ) {
        val response = AgentMessage(
            from = from,
            to = to,
            type = MessageType.RESPONSE,
            content = content,
            replyTo = replyTo
        )
        
        _messages.emit(response)
        
        // 完成等待的请求
        pendingRequests[replyTo]?.complete(response)
    }
    
    /**
     * 广播消息
     */
    suspend fun broadcast(from: String, content: String) {
        val message = AgentMessage(
            from = from,
            to = null,  // null 表示广播
            type = MessageType.BROADCAST,
            content = content
        )
        _messages.emit(message)
    }
    
    /**
     * 订阅特定 Agent 的消息
     */
    fun subscribe(agentName: String): Flow<AgentMessage> {
        return messages.filter { msg ->
            msg.to == agentName || msg.to == null  // 发给自己或广播
        }
    }
}
```

---

## 5. 权限控制的任务分配

### 5.1 只有主 Agent 可以分配任务

```kotlin
/**
 * 任务分配服务
 * 强制只有主 Agent (Sisyphus) 可以分配任务
 */
class TaskAssignmentService(
    private val permissionChecker: PermissionChecker,
    private val sessionManager: SessionManager,
    private val messageBus: AgentMessageBus
) {
    
    /**
     * 分配任务（只有主 Agent 可以调用）
     */
    suspend fun assignTask(
        assigner: String,
        assignee: String,
        task: TaskDefinition
    ): AssignmentResult {
        // 权限检查：只有主 Agent 可以分配任务
        permissionChecker.requirePermission(assigner, AgentPermission.DELEGATE_TASK)
        
        // 检查被分配者是否可以接收任务
        permissionChecker.requirePermission(assignee, AgentPermission.RECEIVE_TASK)
        
        // 创建任务
        val taskId = IdGenerator.uuid()
        
        // 通知被分配者
        messageBus.send(AgentMessage(
            from = assigner,
            to = assignee,
            type = MessageType.REQUEST,
            content = """
                ## 新任务分配
                
                任务 ID: $taskId
                任务: ${task.title}
                描述: ${task.description}
                优先级: ${task.priority}
                
                请开始执行此任务。
            """.trimIndent(),
            metadata = mapOf(
                "taskId" to taskId,
                "type" to "task_assignment"
            )
        ))
        
        return AssignmentResult(
            taskId = taskId,
            assignee = assignee,
            task = task
        )
    }
    
    /**
     * 批量分配任务（从头脑风暴结果）
     */
    suspend fun assignFromBrainstorm(
        assigner: String,
        brainstormResult: BrainstormResult
    ): List<AssignmentResult> {
        permissionChecker.requirePermission(assigner, AgentPermission.DELEGATE_TASK)
        
        return brainstormResult.taskAssignments.map { assignment ->
            assignTask(
                assigner = assigner,
                assignee = assignment.assignee,
                task = TaskDefinition(
                    title = assignment.task,
                    description = """
                        来源: 头脑风暴 - ${brainstormResult.topic}
                        决策背景: ${brainstormResult.decisions.joinToString("; ")}
                    """.trimIndent(),
                    priority = assignment.priority
                )
            )
        }
    }
}

data class TaskDefinition(
    val title: String,
    val description: String,
    val priority: Int = 0,
    val deadline: Long? = null
)

data class AssignmentResult(
    val taskId: String,
    val assignee: String,
    val task: TaskDefinition
)
```

---

## 6. 完整协作流程示例

### 5.1 架构设计头脑风暴

```kotlin
/**
 * 示例：Sisyphus 发起架构设计头脑风暴
 */
suspend fun architectureBrainstormExample(
    brainstormManager: BrainstormManager,
    taskAssignmentService: TaskAssignmentService
) {
    // 1. Sisyphus 发起头脑风暴
    val result = brainstormManager.conductBrainstorm(
        initiator = "sisyphus",  // 只有 Sisyphus 可以发起
        topic = "电商系统微服务架构设计",
        question = """
            我们需要设计一个电商系统的微服务架构，请讨论：
            1. 服务应该如何划分？
            2. 服务间如何通信？
            3. 数据一致性如何保证？
            4. 有什么安全风险需要考虑？
        """.trimIndent(),
        participants = listOf(
            "oracle",            // 架构顾问
            "developer",         // 后端开发者
            "frontend-engineer", // 前端开发者
            "librarian"          // 技术研究员
        ),
        rounds = 3
    )
    
    // 2. 打印头脑风暴过程
    println("=== 头脑风暴：${result.topic} ===")
    println()
    
    for (idea in result.ideas) {
        println("[${idea.author}] (${idea.type}):")
        println(idea.content)
        println("---")
    }
    
    // 3. Sisyphus 的总结（自动生成）
    println()
    println("=== 主 Agent 总结 ===")
    println(result.summary)
    
    // 4. Sisyphus 做出的决策
    println()
    println("=== 决策 ===")
    result.decisions.forEachIndexed { i, decision ->
        println("${i + 1}. $decision")
    }
    
    // 5. Sisyphus 分配任务
    println()
    println("=== 任务分配 ===")
    val assignments = taskAssignmentService.assignFromBrainstorm(
        assigner = "sisyphus",  // 只有 Sisyphus 可以分配
        brainstormResult = result
    )
    
    for (assignment in assignments) {
        println("- ${assignment.task.title} -> ${assignment.assignee}")
    }
}
```

### 5.2 实际输出示例

```
=== 头脑风暴：电商系统微服务架构设计 ===

[oracle] (PROPOSAL):
建议采用领域驱动设计(DDD)来划分服务。核心域包括：
- 用户服务：认证、授权、用户信息
- 商品服务：商品目录、库存管理
- 订单服务：订单生命周期、支付集成
- 通知服务：消息推送、邮件

服务间通信建议使用事件驱动架构，Kafka 作为消息中间件...

---

[developer] (SUPPORT):
同意 Oracle 的 DDD 方案。补充几点：
1. 订单和库存之间需要 Saga 模式保证最终一致性
2. 建议引入 API Gateway 统一入口
3. 每个服务独立数据库，避免直接数据库访问

---

[frontend-engineer] (QUESTION):
如果采用微服务，前端如何处理多个服务的认证？
是否需要 BFF (Backend for Frontend) 层？

---

[librarian] (ALTERNATIVE):
查阅了 Netflix、Amazon 的实践案例。另一种方案是：
先从模块化单体开始，待业务稳定后再拆分微服务...

---

[oracle] (CONCERN):
需要注意分布式事务的复杂性。建议：
1. 优先使用补偿事务而非两阶段提交
2. 关键业务考虑 Event Sourcing...

---

=== 主 Agent 总结 ===
经过充分讨论，团队就电商微服务架构达成以下共识：
1. 采用 DDD 划分服务边界（用户、商品、订单、通知）
2. 使用事件驱动架构，Kafka 作为消息中间件
3. 引入 API Gateway 和 BFF 层
4. 数据一致性采用 Saga 模式
5. 先构建模块化单体，验证后再逐步拆分

=== 决策 ===
1. 采用领域驱动设计划分微服务
2. 使用 Kafka 实现事件驱动通信
3. 实现 API Gateway + BFF 架构
4. 使用 Saga 模式处理分布式事务
5. 第一阶段先构建模块化单体

=== 任务分配 ===
- 设计详细的服务边界和 API 规范 -> oracle
- 搭建 Kafka 和消息中间件基础设施 -> developer
- 实现 API Gateway 和 BFF 层 -> frontend-engineer
- 调研 Saga 框架并编写技术选型报告 -> librarian
```

---

## 7. 工具权限限制

### 6.1 受权限控制的工具

```kotlin
/**
 * 协作工具（带权限控制）
 */
object CollaborationTools {
    
    /**
     * 发起头脑风暴（仅主 Agent）
     */
    val START_BRAINSTORM = Tool(
        name = "start_brainstorm",
        description = "发起多 Agent 头脑风暴讨论（仅主协调者可用）",
        parameters = ToolParameters.builder()
            .required("topic", "string", "讨论主题")
            .required("question", "string", "讨论问题")
            .required("participants", "array", "参与者列表")
            .optional("rounds", "integer", "讨论轮次")
            .build(),
        executor = StartBrainstormExecutor(),
        requiredPermission = AgentPermission.START_DISCUSSION  // 权限要求
    )
    
    /**
     * 发表观点（所有参与者）
     */
    val CONTRIBUTE_IDEA = Tool(
        name = "contribute_idea",
        description = "在头脑风暴中发表观点",
        parameters = ToolParameters.builder()
            .required("sessionId", "string", "头脑风暴会话 ID")
            .required("content", "string", "观点内容")
            .optional("type", "string", "观点类型: proposal/question/concern/support")
            .optional("replyTo", "string", "回复的观点 ID")
            .build(),
        executor = ContributeIdeaExecutor(),
        requiredPermission = AgentPermission.PARTICIPATE_DISCUSSION
    )
    
    /**
     * 总结讨论（仅主 Agent）
     */
    val SUMMARIZE_DISCUSSION = Tool(
        name = "summarize_discussion",
        description = "总结头脑风暴讨论结果（仅主协调者可用）",
        parameters = ToolParameters.builder()
            .required("sessionId", "string", "头脑风暴会话 ID")
            .required("summary", "string", "总结内容")
            .build(),
        executor = SummarizeDiscussionExecutor(),
        requiredPermission = AgentPermission.SUMMARIZE_DISCUSSION  // 仅主 Agent
    )
    
    /**
     * 分配任务（仅主 Agent）
     */
    val ASSIGN_TASK = Tool(
        name = "assign_task",
        description = "分配任务给其他 Agent（仅主协调者可用）",
        parameters = ToolParameters.builder()
            .required("assignee", "string", "被分配者 Agent 名称")
            .required("task", "string", "任务描述")
            .optional("priority", "integer", "优先级")
            .optional("context", "string", "任务上下文")
            .build(),
        executor = AssignTaskExecutor(),
        requiredPermission = AgentPermission.DELEGATE_TASK  // 仅主 Agent
    )
    
    /**
     * 做出决策（仅主 Agent）
     */
    val MAKE_DECISION = Tool(
        name = "make_decision",
        description = "做出最终决策（仅主协调者可用）",
        parameters = ToolParameters.builder()
            .required("decision", "string", "决策内容")
            .required("reasoning", "string", "决策理由")
            .optional("relatedDiscussion", "string", "相关讨论会话 ID")
            .build(),
        executor = MakeDecisionExecutor(),
        requiredPermission = AgentPermission.MAKE_DECISION  // 仅主 Agent
    )
    
    /**
     * 提出建议（所有 Agent）
     */
    val SUGGEST = Tool(
        name = "suggest",
        description = "向主协调者提出建议",
        parameters = ToolParameters.builder()
            .required("suggestion", "string", "建议内容")
            .optional("category", "string", "建议类别")
            .build(),
        executor = SuggestExecutor(),
        requiredPermission = AgentPermission.MAKE_SUGGESTION  // 所有参与者
    )
}

/**
 * 工具执行前的权限检查
 */
class PermissionAwareToolExecutor(
    private val permissionChecker: PermissionChecker,
    private val delegate: ToolExecutor,
    private val requiredPermission: AgentPermission
) : ToolExecutor {
    
    override suspend fun execute(params: Map<String, Any?>, context: ToolContext): ToolResult {
        val agentName = context.currentAgent
        
        // 权限检查
        if (!permissionChecker.hasPermission(agentName, requiredPermission)) {
            return ToolResult.Error(
                "权限不足：Agent '$agentName' 没有权限执行此操作。" +
                "此操作需要 '$requiredPermission' 权限，只有主协调者(Sisyphus)可以执行。"
            )
        }
        
        return delegate.execute(params, context)
    }
}
```

---

## 8. 协作流程图

### 7.1 完整协作流程

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                          Agent 协作流程                                      │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                             │
│  用户请求                                                                    │
│     │                                                                       │
│     ▼                                                                       │
│  ┌─────────────┐                                                           │
│  │  Sisyphus   │ (主协调者 - 唯一可以发起讨论和分配任务)                      │
│  │  (主Agent)  │                                                           │
│  └──────┬──────┘                                                           │
│         │                                                                   │
│         │ 1. 发起头脑风暴                                                    │
│         ▼                                                                   │
│  ┌─────────────────────────────────────────────────────────┐               │
│  │                    头脑风暴会议                           │               │
│  │                                                         │               │
│  │   ┌─────────┐    ┌─────────┐    ┌─────────┐           │               │
│  │   │ Oracle  │◀──▶│Developer│◀──▶│Librarian│           │               │
│  │   │ (顾问)  │    │ (执行)  │    │ (研究)  │           │               │
│  │   └─────────┘    └─────────┘    └─────────┘           │               │
│  │         │              │              │                 │               │
│  │         └──────────────┼──────────────┘                 │               │
│  │                        │                                │               │
│  │              ✅ 自由发表观点                             │               │
│  │              ✅ 互相讨论辩论                             │               │
│  │              ❌ 不能总结决策                             │               │
│  │              ❌ 不能分配任务                             │               │
│  │                                                         │               │
│  └─────────────────────────────────────────────────────────┘               │
│         │                                                                   │
│         │ 2. 讨论结果                                                       │
│         ▼                                                                   │
│  ┌─────────────┐                                                           │
│  │  Sisyphus   │                                                           │
│  │             │ 3. 总结讨论 ✅                                             │
│  │             │ 4. 做出决策 ✅                                             │
│  │             │ 5. 分配任务 ✅                                             │
│  └──────┬──────┘                                                           │
│         │                                                                   │
│         │ 6. 任务分配                                                       │
│         ▼                                                                   │
│  ┌─────────────────────────────────────────────────────────┐               │
│  │                      任务执行                            │               │
│  │                                                         │               │
│  │   ┌─────────┐    ┌─────────┐    ┌─────────┐           │               │
│  │   │ Agent A │    │ Agent B │    │ Agent C │           │               │
│  │   │ 任务 1  │    │ 任务 2  │    │ 任务 3  │           │               │
│  │   └────┬────┘    └────┬────┘    └────┬────┘           │               │
│  │        │              │              │                 │               │
│  │        └──────────────┴──────────────┘                 │               │
│  │                       │                                │               │
│  │              执行结果汇报给 Sisyphus                      │               │
│  │                                                         │               │
│  └─────────────────────────────────────────────────────────┘               │
│         │                                                                   │
│         ▼                                                                   │
│  ┌─────────────┐                                                           │
│  │  Sisyphus   │ 7. 汇总结果                                               │
│  │             │ 8. 返回给用户                                              │
│  └─────────────┘                                                           │
│                                                                             │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## 9. 总结

### 8.1 权限分离设计

| 能力 | 所有 Agent | 仅主 Agent (Sisyphus) |
|------|:----------:|:---------------------:|
| 参与讨论 | ✅ | ✅ |
| 发表观点 | ✅ | ✅ |
| 回应他人观点 | ✅ | ✅ |
| 提出建议 | ✅ | ✅ |
| 读取共享黑板 | ✅ | ✅ |
| **发起讨论** | ❌ | ✅ |
| **总结讨论** | ❌ | ✅ |
| **做出决策** | ❌ | ✅ |
| **分配任务** | ❌ | ✅ |
| **写入关键决策** | ❌ | ✅ |

### 8.2 设计优势

1. **民主讨论**：所有 Agent 可以自由发表观点，充分利用各专家的知识
2. **集中决策**：只有主 Agent 可以做决策，避免冲突和混乱
3. **明确责任**：任务由主 Agent 统一分配，责任清晰
4. **可追溯**：所有讨论和决策都有记录，便于回溯
5. **灵活扩展**：新增 Agent 只需定义角色权限即可参与协作
