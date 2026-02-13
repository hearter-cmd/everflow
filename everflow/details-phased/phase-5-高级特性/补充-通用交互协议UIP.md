# 补充 - 通用交互协议 (UIP)

> 参考 Universal Interaction Protocol 项目的设计

## 1. UIP 协议概述

### 1.1 设计动机

现有的 Bot 和 Agent 集成存在以下问题：

- IM SDK 与 Agent 逻辑紧耦合
- IM 特定行为泄漏到运行时核心
- 交互流程不可重放、不可审计
- 随着 IM 数量增长，集成成本呈指数级增长

UIP 通过引入**单一交互契约**解决这些问题：

- 将所有 IM 系统抽象为统一的交互模型
- 阻止 IM 平台直接与 Agent 交互
- 支持治理、重放和确定性执行

### 1.2 核心设计原则

```kotlin
/**
 * UIP 设计原则
 */
object UipDesignPrinciples {
    
    /**
     * 原则 1: 交互优先 (Interaction First)
     * UIP 建模的是"交互"，而非对话、意图或智能
     */
    val INTERACTION_FIRST = """
        UIP 定义的是系统如何交互，而非它们如何思考。
        任何能够交互的系统都可以参与。
    """.trimIndent()
    
    /**
     * 原则 2: Agent 不透明 (Agent Opacity)
     * IM 系统不应该知道 Agent 的存在
     */
    val AGENT_OPACITY = """
        IM 系统禁止：
        - 知道什么是 Agent
        - 访问 prompts、tools 或推理轨迹
    """.trimIndent()
    
    /**
     * 原则 3: 确定性可重放 (Deterministic Replayability)
     * 所有 UIP 事件必须可序列化、可重放、可追踪
     */
    val DETERMINISTIC_REPLAYABILITY = """
        每个交互事件都必须：
        - 可序列化为 JSON
        - 可在任意时间点重放
        - 可追踪完整执行路径
    """.trimIndent()
    
    /**
     * 原则 4: 能力感知 (Capability Awareness)
     * 明确建模表面能力并执行优雅降级
     */
    val CAPABILITY_AWARENESS = """
        不假设所有平台都有相同能力。
        当能力不支持时，自动降级到兼容模式。
    """.trimIndent()
}
```

---

## 2. 系统角色定义

### 2.1 三层架构

```
┌─────────────┐     ┌─────────────┐     ┌─────────────┐
│   IM 平台    │────▶│ UIP Gateway │────▶│  Everflow 运行时 │
│  (任意 IM)  │◀────│    (Go)     │◀────│  (AI Agent) │
└─────────────┘     └─────────────┘     └─────────────┘
       │                  │
       │           Universal IM
       │            Protocol
       └──────────────────┘
```

### 2.2 角色职责

```kotlin
/**
 * 系统角色定义
 */
sealed class SystemRole {
    
    /**
     * IM 平台
     * 提供人类交互界面的第三方系统（如 Slack、WhatsApp、微信）
     */
    data object ImPlatform : SystemRole() {
        val responsibilities = listOf(
            "发出原生交互事件",
            "执行出站交互命令"
        )
        
        val prohibitions = listOf(
            "不能知道 Agent 是什么",
            "不能访问 prompts、tools 或推理轨迹"
        )
    }
    
    /**
     * UIP Gateway
     * 无状态或半状态组件，将 IM 原生事件转换为 UIP 兼容事件
     */
    data object UipGateway : SystemRole() {
        val responsibilities = listOf(
            "事件规范化",
            "幂等性执行",
            "能力声明",
            "会话管理"
        )
    }
    
    /**
     * Everflow 运行时
     * 确定性的交互决策系统
     */
    data object EverflowRuntime : SystemRole() {
        val responsibilities = listOf(
            "消费 UIP 事件",
            "生成交互意图（Intent）"
        )
    }
}
```

---

## 3. 规范交互事件 (CIE)

### 3.1 事件结构

```kotlin
/**
 * 规范交互事件 (Canonical Interaction Event)
 * 所有入站交互必须表示为 CIE
 */
@Serializable
data class CanonicalInteractionEvent(
    /**
     * 全局唯一、不可变的交互 ID
     */
    val interactionId: String,
    
    /**
     * 会话信息
     */
    val session: SessionInfo,
    
    /**
     * 输入内容
     */
    val input: InteractionInput,
    
    /**
     * IM 平台能力声明
     */
    val capabilities: SurfaceCapabilities,
    
    /**
     * 元数据
     */
    val meta: EventMeta
)

@Serializable
data class SessionInfo(
    /**
     * 外部会话 ID（IM 平台的会话标识）
     */
    val externalSessionId: String,
    
    /**
     * IM 平台的用户标识
     */
    val userId: String,
    
    /**
     * 参与者类型
     */
    val participantType: ParticipantType = ParticipantType.HUMAN
)

enum class ParticipantType {
    HUMAN,
    BOT,
    SYSTEM
}

@Serializable
data class InteractionInput(
    /**
     * 输入类型：text、event、command
     */
    val type: InputType,
    
    /**
     * 输入内容
     */
    val payload: JsonObject
)

enum class InputType {
    TEXT,
    EVENT,
    COMMAND
}

@Serializable
data class SurfaceCapabilities(
    /**
     * 是否支持回复
     */
    val supportsReply: Boolean = true,
    
    /**
     * 是否支持编辑已发送消息
     */
    val supportsEdit: Boolean = false,
    
    /**
     * 是否支持表情回应
     */
    val supportsReaction: Boolean = false,
    
    /**
     * 是否支持 Markdown
     */
    val supportsMarkdown: Boolean = false,
    
    /**
     * 是否支持富文本
     */
    val supportsRichText: Boolean = false,
    
    /**
     * 是否支持文件上传
     */
    val supportsFileUpload: Boolean = false,
    
    /**
     * 最大消息长度
     */
    val maxMessageLength: Int = 4096
)

@Serializable
data class EventMeta(
    /**
     * 事件时间戳
     */
    val timestamp: Long,
    
    /**
     * 追踪 ID
     */
    val traceId: String,
    
    /**
     * 事件来源
     */
    val source: String
)
```

---

## 4. 交互意图 (Interaction Intent)

### 4.1 意图结构

```kotlin
/**
 * 交互意图
 * Everflow 运行时的输出，不是 IM 命令
 */
@Serializable
data class InteractionIntent(
    /**
     * 意图 ID
     */
    val intentId: String,
    
    /**
     * 意图类型
     */
    val intentType: IntentType,
    
    /**
     * 内容
     */
    val content: IntentContent,
    
    /**
     * 目标会话 ID
     */
    val targetSessionId: String,
    
    /**
     * 回复的原始交互 ID
     */
    val inReplyTo: String? = null,
    
    /**
     * 约束条件
     */
    val constraints: IntentConstraints = IntentConstraints()
)

enum class IntentType {
    REPLY,      // 回复消息
    ASK,        // 询问用户
    NOTIFY,     // 通知
    NOOP,       // 无操作
    EDIT,       // 编辑已发送消息
    REACT       // 表情回应
}

@Serializable
data class IntentContent(
    /**
     * 文本内容
     */
    val text: String,
    
    /**
     * 媒体附件 URL
     */
    val mediaUrl: String? = null,
    
    /**
     * 附件列表
     */
    val attachments: List<Attachment> = emptyList()
)

@Serializable
data class IntentConstraints(
    /**
     * 是否需要确认收到
     */
    val requiresAck: Boolean = false,
    
    /**
     * 置信度
     */
    val confidence: Double = 1.0,
    
    /**
     * 超时时间（毫秒）
     */
    val timeout: Long? = null
)

@Serializable
data class Attachment(
    val type: String,
    val url: String,
    val name: String? = null,
    val size: Long? = null
)
```

---

## 5. 能力协商与降级

### 5.1 能力协商

```kotlin
/**
 * 能力协商器
 * 根据 IM 平台声明的能力，调整意图的执行方式
 */
class CapabilityNegotiator {
    
    /**
     * 协商意图
     * 如果目标平台不支持某些能力，自动降级
     */
    fun negotiate(
        intent: InteractionIntent,
        capabilities: SurfaceCapabilities
    ): InteractionIntent {
        var adjusted = intent
        
        // 如果不支持编辑，降级为回复
        if (intent.intentType == IntentType.EDIT && !capabilities.supportsEdit) {
            adjusted = adjusted.copy(
                intentType = IntentType.REPLY,
                content = adjusted.content.copy(
                    text = "[更新] ${adjusted.content.text}"
                )
            )
        }
        
        // 如果不支持 Markdown，转换为纯文本
        if (!capabilities.supportsMarkdown && adjusted.content.text.containsMarkdown()) {
            adjusted = adjusted.copy(
                content = adjusted.content.copy(
                    text = stripMarkdown(adjusted.content.text)
                )
            )
        }
        
        // 如果消息太长，分块
        if (adjusted.content.text.length > capabilities.maxMessageLength) {
            // 返回第一块，后续块作为新意图
            val chunks = chunkText(adjusted.content.text, capabilities.maxMessageLength)
            adjusted = adjusted.copy(
                content = adjusted.content.copy(text = chunks.first())
            )
        }
        
        return adjusted
    }
    
    private fun String.containsMarkdown(): Boolean {
        return contains("```") || contains("**") || contains("__") || 
               contains("[") || contains("![")
    }
    
    private fun stripMarkdown(text: String): String {
        return text
            .replace(Regex("```[\\s\\S]*?```"), { it.value.removeSurrounding("```").trim() })
            .replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
            .replace(Regex("__(.*?)__"), "$1")
            .replace(Regex("\\[(.*?)\\]\\(.*?\\)"), "$1")
    }
    
    private fun chunkText(text: String, maxLength: Int): List<String> {
        val chunks = mutableListOf<String>()
        var remaining = text
        
        while (remaining.isNotEmpty()) {
            if (remaining.length <= maxLength) {
                chunks.add(remaining)
                break
            }
            
            val breakPoint = findBreakPoint(remaining, maxLength)
            chunks.add(remaining.substring(0, breakPoint))
            remaining = remaining.substring(breakPoint).trimStart()
        }
        
        return chunks
    }
    
    private fun findBreakPoint(text: String, limit: Int): Int {
        val paragraphBreak = text.lastIndexOf("\n\n", limit)
        if (paragraphBreak > limit / 2) return paragraphBreak
        
        val lineBreak = text.lastIndexOf("\n", limit)
        if (lineBreak > limit / 2) return lineBreak
        
        val sentenceBreak = maxOf(
            text.lastIndexOf(". ", limit),
            text.lastIndexOf("。", limit)
        )
        if (sentenceBreak > limit / 2) return sentenceBreak + 1
        
        return limit
    }
}
```

---

## 6. UIP Gateway 实现

### 6.1 Gateway 核心

```kotlin
/**
 * UIP Gateway
 * 将 IM 原生事件转换为 UIP 事件
 */
class UipGateway(
    private val config: GatewayConfig,
    private val everflowClient: EverflowClient,
    private val adapters: Map<String, ImAdapter>
) {
    
    private val sessionRegistry = SessionRegistry(config.session)
    private val eventProcessor = EventProcessor()
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    /**
     * 启动 Gateway
     */
    suspend fun start() {
        // 启动所有适配器
        adapters.values.forEach { adapter ->
            adapter.onEvent { event ->
                scope.launch {
                    processEvent(adapter.name(), event)
                }
            }
            adapter.start()
        }
        
        // 启动 HTTP 服务器
        startHttpServer()
        
        logger.info { "UIP Gateway started on port ${config.server.httpPort}" }
    }
    
    /**
     * 处理入站事件
     */
    private suspend fun processEvent(adapterName: String, rawEvent: RawEvent) {
        // 1. 转换为规范事件
        val cie = normalizeEvent(adapterName, rawEvent)
        
        // 2. 记录到会话
        sessionRegistry.recordEvent(cie.session.externalSessionId, cie)
        
        // 3. 发送到 Everflow 运行时
        val intent = everflowClient.send(cie)
        
        // 4. 能力协商
        val adapter = adapters[adapterName]!!
        val negotiatedIntent = CapabilityNegotiator().negotiate(intent, adapter.capabilities())
        
        // 5. 发送回 IM 平台
        adapter.sendIntent(negotiatedIntent)
    }
    
    /**
     * 规范化事件
     */
    private fun normalizeEvent(adapterName: String, rawEvent: RawEvent): CanonicalInteractionEvent {
        return CanonicalInteractionEvent(
            interactionId = IdGenerator.uuid(),
            session = SessionInfo(
                externalSessionId = rawEvent.chatId,
                userId = rawEvent.userId,
                participantType = ParticipantType.HUMAN
            ),
            input = InteractionInput(
                type = InputType.TEXT,
                payload = buildJsonObject {
                    put("text", rawEvent.text)
                }
            ),
            capabilities = adapters[adapterName]!!.capabilities(),
            meta = EventMeta(
                timestamp = System.currentTimeMillis(),
                traceId = IdGenerator.traceId(),
                source = adapterName
            )
        )
    }
    
    /**
     * 启动 HTTP 服务器
     */
    private fun startHttpServer() {
        embeddedServer(CIO, port = config.server.httpPort) {
            install(ContentNegotiation) { json() }
            
            routing {
                // 健康检查
                get("/health") {
                    call.respond(mapOf("status" to "healthy"))
                }
                
                // 本地适配器 - 消息接口
                post("/api/v1/local/message") {
                    val request = call.receive<LocalMessageRequest>()
                    
                    val cie = CanonicalInteractionEvent(
                        interactionId = IdGenerator.uuid(),
                        session = SessionInfo(
                            externalSessionId = request.sessionId,
                            userId = request.userId
                        ),
                        input = InteractionInput(
                            type = InputType.TEXT,
                            payload = buildJsonObject { put("text", request.text) }
                        ),
                        capabilities = SurfaceCapabilities(
                            supportsReply = true,
                            supportsMarkdown = true
                        ),
                        meta = EventMeta(
                            timestamp = System.currentTimeMillis(),
                            traceId = IdGenerator.traceId(),
                            source = "local"
                        )
                    )
                    
                    scope.launch {
                        val intent = everflowClient.send(cie)
                        sessionRegistry.storeIntent(request.sessionId, intent)
                    }
                    
                    call.respond(mapOf("success" to true))
                }
                
                // 本地适配器 - WebSocket
                webSocket("/api/v1/local/ws") {
                    val sessionId = call.parameters["sessionId"]!!
                    val userId = call.parameters["userId"]!!
                    
                    // 注册连接
                    sessionRegistry.registerWebSocket(sessionId, this)
                    
                    try {
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                val message = Json.decodeFromString<WsMessage>(frame.readText())
                                
                                val cie = CanonicalInteractionEvent(
                                    interactionId = IdGenerator.uuid(),
                                    session = SessionInfo(sessionId, userId),
                                    input = InteractionInput(
                                        type = InputType.TEXT,
                                        payload = buildJsonObject { put("text", message.text) }
                                    ),
                                    capabilities = SurfaceCapabilities(supportsMarkdown = true),
                                    meta = EventMeta(
                                        timestamp = System.currentTimeMillis(),
                                        traceId = IdGenerator.traceId(),
                                        source = "local-ws"
                                    )
                                )
                                
                                val intent = everflowClient.send(cie)
                                send(Frame.Text(Json.encodeToString(intent)))
                            }
                        }
                    } finally {
                        sessionRegistry.unregisterWebSocket(sessionId)
                    }
                }
                
                // 回调接口（Everflow 运行时回调）
                post("/api/v1/callback") {
                    val callback = call.receive<CallbackRequest>()
                    
                    val intent = InteractionIntent(
                        intentId = IdGenerator.uuid(),
                        intentType = IntentType.REPLY,
                        content = IntentContent(text = callback.text),
                        targetSessionId = callback.chatId,
                        inReplyTo = callback.replyToMessageId
                    )
                    
                    // 通过 WebSocket 推送或存储待取
                    sessionRegistry.deliverIntent(callback.chatId, intent)
                    
                    call.respond(mapOf("ok" to true))
                }
            }
        }.start(wait = false)
    }
}

@Serializable
data class LocalMessageRequest(
    val sessionId: String,
    val userId: String,
    val text: String,
    val type: String = "text"
)

@Serializable
data class WsMessage(
    val text: String,
    val type: String = "text"
)

@Serializable
data class CallbackRequest(
    val chatId: String,
    val text: String,
    val replyToMessageId: String? = null,
    val mediaUrl: String? = null
)
```

---

## 7. IM 适配器接口

### 7.1 适配器契约

```kotlin
/**
 * IM 适配器接口
 * 每个 IM 平台实现此接口
 */
interface ImAdapter {
    /**
     * 适配器名称（唯一标识）
     */
    fun name(): String
    
    /**
     * 启动适配器
     */
    suspend fun start()
    
    /**
     * 停止适配器
     */
    suspend fun stop()
    
    /**
     * 注册事件回调
     */
    fun onEvent(handler: suspend (RawEvent) -> Unit)
    
    /**
     * 发送意图到 IM
     */
    suspend fun sendIntent(intent: InteractionIntent)
    
    /**
     * 返回 IM 平台支持的能力
     */
    fun capabilities(): SurfaceCapabilities
}

/**
 * 原始事件（IM 平台格式）
 */
data class RawEvent(
    val messageId: String,
    val chatId: String,
    val userId: String,
    val userName: String? = null,
    val text: String,
    val chatType: ChatType = ChatType.PRIVATE,
    val timestamp: Long = System.currentTimeMillis()
)

enum class ChatType {
    PRIVATE,
    GROUP
}
```

### 7.2 微信适配器示例

```kotlin
/**
 * 企业微信适配器
 */
class WeChatWorkAdapter(
    private val config: WeChatWorkConfig
) : ImAdapter {
    
    private var eventHandler: (suspend (RawEvent) -> Unit)? = null
    private val httpClient = HttpClient(CIO)
    
    override fun name() = "wechat-work"
    
    override suspend fun start() {
        // 启动回调服务器接收消息
        embeddedServer(CIO, port = config.callbackPort) {
            routing {
                post("/callback") {
                    val xmlBody = call.receiveText()
                    val event = parseWeChatXml(xmlBody)
                    
                    if (event != null) {
                        eventHandler?.invoke(event)
                    }
                    
                    call.respond("success")
                }
            }
        }.start(wait = false)
    }
    
    override suspend fun stop() {
        httpClient.close()
    }
    
    override fun onEvent(handler: suspend (RawEvent) -> Unit) {
        eventHandler = handler
    }
    
    override suspend fun sendIntent(intent: InteractionIntent) {
        val message = buildJsonObject {
            put("touser", intent.targetSessionId)
            put("msgtype", "text")
            putJsonObject("text") {
                put("content", intent.content.text)
            }
            put("agentid", config.agentId)
        }
        
        httpClient.post("https://qyapi.weixin.qq.com/cgi-bin/message/send") {
            parameter("access_token", getAccessToken())
            contentType(ContentType.Application.Json)
            setBody(message.toString())
        }
    }
    
    override fun capabilities() = SurfaceCapabilities(
        supportsReply = true,
        supportsEdit = false,
        supportsReaction = false,
        supportsMarkdown = true,
        supportsRichText = true,
        supportsFileUpload = true,
        maxMessageLength = 2048
    )
    
    private fun parseWeChatXml(xml: String): RawEvent? {
        // 解析企业微信 XML 消息格式
        // ...
        return null
    }
    
    private suspend fun getAccessToken(): String {
        // 获取企业微信 access_token
        // ...
        return ""
    }
}

data class WeChatWorkConfig(
    val corpId: String,
    val agentId: Int,
    val secret: String,
    val callbackPort: Int = 8081
)
```

### 7.3 钉钉适配器示例

```kotlin
/**
 * 钉钉适配器
 */
class DingTalkAdapter(
    private val config: DingTalkConfig
) : ImAdapter {
    
    private var eventHandler: (suspend (RawEvent) -> Unit)? = null
    private val httpClient = HttpClient(CIO)
    
    override fun name() = "dingtalk"
    
    override suspend fun start() {
        // 启动 HTTP 回调服务器
        embeddedServer(CIO, port = config.callbackPort) {
            routing {
                post("/callback") {
                    val body = call.receive<JsonObject>()
                    val event = parseDingTalkEvent(body)
                    
                    if (event != null) {
                        eventHandler?.invoke(event)
                    }
                    
                    call.respond(mapOf("result" to "success"))
                }
            }
        }.start(wait = false)
    }
    
    override suspend fun stop() {
        httpClient.close()
    }
    
    override fun onEvent(handler: suspend (RawEvent) -> Unit) {
        eventHandler = handler
    }
    
    override suspend fun sendIntent(intent: InteractionIntent) {
        val message = buildJsonObject {
            put("msgtype", "text")
            putJsonObject("text") {
                put("content", intent.content.text)
            }
        }
        
        httpClient.post(config.webhookUrl) {
            contentType(ContentType.Application.Json)
            setBody(message.toString())
        }
    }
    
    override fun capabilities() = SurfaceCapabilities(
        supportsReply = true,
        supportsEdit = false,
        supportsReaction = false,
        supportsMarkdown = true,
        supportsRichText = false,
        supportsFileUpload = true,
        maxMessageLength = 6000
    )
    
    private fun parseDingTalkEvent(body: JsonObject): RawEvent? {
        // 解析钉钉消息格式
        // ...
        return null
    }
}

data class DingTalkConfig(
    val appKey: String,
    val appSecret: String,
    val webhookUrl: String,
    val callbackPort: Int = 8082
)
```

---

## 8. 会话管理

### 8.1 虚拟会话

```kotlin
/**
 * 会话注册表
 * 管理虚拟会话，与 IM 原生会话解耦
 */
class SessionRegistry(
    private val config: SessionConfig
) {
    
    data class SessionConfig(
        val ttl: Duration = Duration.ofHours(24),
        val maxSessions: Int = 10000
    )
    
    private val sessions = ConcurrentHashMap<String, VirtualSession>()
    private val webSockets = ConcurrentHashMap<String, DefaultWebSocketSession>()
    private val intentQueue = ConcurrentHashMap<String, MutableList<InteractionIntent>>()
    
    /**
     * 虚拟会话
     */
    data class VirtualSession(
        val sessionId: String,
        val createdAt: Instant = Instant.now(),
        val events: MutableList<CanonicalInteractionEvent> = mutableListOf(),
        var lastActiveAt: Instant = Instant.now()
    )
    
    /**
     * 记录事件
     */
    fun recordEvent(sessionId: String, event: CanonicalInteractionEvent) {
        val session = sessions.getOrPut(sessionId) { VirtualSession(sessionId) }
        session.events.add(event)
        session.lastActiveAt = Instant.now()
    }
    
    /**
     * 注册 WebSocket 连接
     */
    fun registerWebSocket(sessionId: String, ws: DefaultWebSocketSession) {
        webSockets[sessionId] = ws
    }
    
    /**
     * 注销 WebSocket 连接
     */
    fun unregisterWebSocket(sessionId: String) {
        webSockets.remove(sessionId)
    }
    
    /**
     * 存储意图（待推送）
     */
    fun storeIntent(sessionId: String, intent: InteractionIntent) {
        intentQueue.getOrPut(sessionId) { mutableListOf() }.add(intent)
    }
    
    /**
     * 交付意图
     */
    suspend fun deliverIntent(sessionId: String, intent: InteractionIntent) {
        val ws = webSockets[sessionId]
        if (ws != null) {
            // WebSocket 实时推送
            ws.send(Frame.Text(Json.encodeToString(intent)))
        } else {
            // 存储待取
            storeIntent(sessionId, intent)
        }
    }
    
    /**
     * 获取会话历史
     */
    fun getHistory(sessionId: String): List<CanonicalInteractionEvent> {
        return sessions[sessionId]?.events ?: emptyList()
    }
    
    /**
     * 清理过期会话
     */
    fun cleanup() {
        val cutoff = Instant.now().minus(config.ttl)
        sessions.entries.removeIf { it.value.lastActiveAt.isBefore(cutoff) }
    }
}
```

---

## 9. 错误处理

### 9.1 错误分类

```kotlin
/**
 * UIP 错误类型
 */
sealed class UipError(
    val code: String,
    val message: String,
    val recoverable: Boolean
) {
    
    /**
     * 协议错误：无效的 UIP 结构
     */
    class ProtocolError(message: String) : UipError(
        code = "PROTOCOL_ERROR",
        message = message,
        recoverable = false
    )
    
    /**
     * Gateway 错误：转换或交付失败
     */
    class GatewayError(message: String) : UipError(
        code = "GATEWAY_ERROR",
        message = message,
        recoverable = true
    )
    
    /**
     * 运行时错误：决策失败
     */
    class RuntimeError(message: String) : UipError(
        code = "RUNTIME_ERROR",
        message = message,
        recoverable = true
    )
    
    /**
     * 适配器错误：IM 平台交互失败
     */
    class AdapterError(
        val adapterName: String,
        message: String
    ) : UipError(
        code = "ADAPTER_ERROR",
        message = "[$adapterName] $message",
        recoverable = true
    )
}

/**
 * 错误处理器
 */
class ErrorHandler {
    
    fun handle(error: UipError, context: ErrorContext): ErrorResolution {
        logger.error { "UIP Error: ${error.code} - ${error.message}" }
        
        return when (error) {
            is UipError.ProtocolError -> ErrorResolution.Reject(error.message)
            is UipError.GatewayError -> if (context.retryCount < 3) {
                ErrorResolution.Retry(delay = 1000L * (context.retryCount + 1))
            } else {
                ErrorResolution.Fallback("Gateway unavailable")
            }
            is UipError.RuntimeError -> ErrorResolution.Fallback("Processing failed")
            is UipError.AdapterError -> ErrorResolution.Notify(error.message)
        }
    }
}

data class ErrorContext(
    val sessionId: String,
    val interactionId: String,
    val retryCount: Int = 0
)

sealed class ErrorResolution {
    data class Retry(val delay: Long) : ErrorResolution()
    data class Fallback(val message: String) : ErrorResolution()
    data class Reject(val reason: String) : ErrorResolution()
    data class Notify(val message: String) : ErrorResolution()
}
```

---

## 10. 配置规范

### 10.1 Gateway 配置

```yaml
# gateway-config.yaml

server:
  http_port: 8080
  grpc_port: 9090
  websocket_path: "/ws"
  read_timeout: 30s
  write_timeout: 30s
  shutdown_timeout: 10s

everflow:
  endpoint: "http://localhost:18789"
  timeout: 30s
  retry_policy:
    max_retries: 3
    backoff: "exponential"
  mode: "everflow"
  token: "${EVERFLOW_TOKEN}"
  endpoint_id: "uip-gateway"
  callback_url: "http://localhost:8080/api/v1/callback"

adapters:
  - name: "local"
    type: "http"
    enabled: true
    http_path: "/api/v1/local"
    
  - name: "wechat-work"
    type: "wechat"
    enabled: false
    config:
      corp_id: "${WECHAT_CORP_ID}"
      agent_id: 1000001
      secret: "${WECHAT_SECRET}"
      callback_port: 8081
      
  - name: "dingtalk"
    type: "dingtalk"
    enabled: false
    config:
      app_key: "${DINGTALK_APP_KEY}"
      app_secret: "${DINGTALK_APP_SECRET}"
      webhook_url: "${DINGTALK_WEBHOOK}"
      callback_port: 8082

session:
  ttl: 24h
  max_sessions: 10000
  storage: "memory"  # memory | redis

observability:
  log_level: "info"
  tracing: true
  metrics_port: 9091
```

---

## 11. UIP 合规性检查

```kotlin
/**
 * UIP 合规性检查器
 * 验证集成是否符合 UIP 规范
 */
class UipComplianceChecker {
    
    /**
     * 检查入站事件是否符合 CIE 规范
     */
    fun validateEvent(event: CanonicalInteractionEvent): ComplianceResult {
        val violations = mutableListOf<String>()
        
        // 必填字段检查
        if (event.interactionId.isBlank()) {
            violations.add("interactionId is required")
        }
        if (event.session.externalSessionId.isBlank()) {
            violations.add("session.externalSessionId is required")
        }
        if (event.session.userId.isBlank()) {
            violations.add("session.userId is required")
        }
        
        // 元数据检查
        if (event.meta.traceId.isBlank()) {
            violations.add("meta.traceId is required for traceability")
        }
        
        return if (violations.isEmpty()) {
            ComplianceResult.Compliant
        } else {
            ComplianceResult.NonCompliant(violations)
        }
    }
    
    /**
     * 检查出站意图是否符合规范
     */
    fun validateIntent(intent: InteractionIntent): ComplianceResult {
        val violations = mutableListOf<String>()
        
        if (intent.intentId.isBlank()) {
            violations.add("intentId is required")
        }
        if (intent.targetSessionId.isBlank()) {
            violations.add("targetSessionId is required")
        }
        
        return if (violations.isEmpty()) {
            ComplianceResult.Compliant
        } else {
            ComplianceResult.NonCompliant(violations)
        }
    }
}

sealed class ComplianceResult {
    object Compliant : ComplianceResult()
    data class NonCompliant(val violations: List<String>) : ComplianceResult()
}
```

---

## 12. 与 Everflow 集成

### 12.1 Everflow 客户端

```kotlin
/**
 * Everflow 运行时客户端
 */
class EverflowClient(
    private val config: EverflowClientConfig
) {
    
    private val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) { json() }
        install(HttpTimeout) {
            requestTimeoutMillis = config.timeout.toMillis()
        }
    }
    
    /**
     * 发送 CIE 到 Everflow 运行时
     */
    suspend fun send(event: CanonicalInteractionEvent): InteractionIntent {
        // 转换为 Everflow 消息格式
        val everflowMessage = buildJsonObject {
            put("message_id", event.interactionId)
            put("text", event.input.payload["text"]?.jsonPrimitive?.content ?: "")
            putJsonObject("from") {
                put("id", event.session.userId)
            }
            putJsonObject("chat") {
                put("id", event.session.externalSessionId)
                put("type", "private")
            }
        }
        
        val response = httpClient.post(
            "${config.endpoint}/universal-im/webhook/${config.endpointId}"
        ) {
            header("Authorization", "Bearer ${config.token}")
            contentType(ContentType.Application.Json)
            setBody(everflowMessage.toString())
        }
        
        // 等待回调（异步模式）或返回 noop
        return InteractionIntent(
            intentId = IdGenerator.uuid(),
            intentType = IntentType.NOOP,
            content = IntentContent(text = ""),
            targetSessionId = event.session.externalSessionId
        )
    }
}

data class EverflowClientConfig(
    val endpoint: String,
    val token: String,
    val endpointId: String,
    val timeout: Duration = Duration.ofSeconds(30)
)
```

---

这部分补充了 Universal Interaction Protocol (UIP) 的完整设计，包括规范交互事件 (CIE)、交互意图 (Intent)、能力协商、Gateway 实现、IM 适配器接口、会话管理等核心能力，使 Everflow 系统能够与任意 IM 平台无缝集成。
