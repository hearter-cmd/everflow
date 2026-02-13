# 模块 - LLM (everflow-llm)

> LLM 客户端抽象、多提供商支持、流式响应

## 1. 模块信息

| 属性 | 值 |
|------|-----|
| 模块名 | `everflow-llm` |
| 包名 | `com.everflow.llm`（Kotlin/Java 参考实现） |
| 协议 | `protocols/llm/llm.proto` |
| 依赖 | `everflow-core` |
| 被依赖 | `everflow-tools`, `everflow-skill`, `everflow-memory`, `everflow-agent` |

> **语言无关设计**: 请求/响应模型通过 `llm.proto` 定义（`CompletionRequest`, `CompletionResponse`, `CompletionChunk` 等），各语言从 proto 生成代码。下文的 Kotlin 代码为参考实现，测试时可配合 Spring Boot 快速接入。

---

## 2. 职责边界

### 2.1 负责

- LLM 提供商抽象接口（协议定义见 `protocols/llm/llm.proto`）
- 多模型支持（Anthropic、OpenAI、Google 等，通过 Plugin Manifest 注册）
- 请求/响应模型定义（从 proto 生成）
- 流式响应处理（gRPC server streaming）
- 嵌入模型抽象
- 重试和错误处理
- Token 计数

### 2.2 不负责

- Agent 逻辑
- 对话上下文管理
- 记忆存储

---

## 3. 包结构

```
com.everflow.llm/
├── api/                      # 公开 API
│   ├── LlmProvider.kt
│   ├── EmbeddingProvider.kt
│   └── LlmManager.kt
│
├── model/                    # 请求/响应模型
│   ├── CompletionRequest.kt
│   ├── CompletionResponse.kt
│   ├── EmbeddingRequest.kt
│   ├── EmbeddingResponse.kt
│   └── ModelInfo.kt
│
├── provider/                 # 提供商实现
│   ├── anthropic/
│   │   ├── AnthropicProvider.kt
│   │   ├── AnthropicModels.kt
│   │   └── AnthropicClient.kt
│   │
│   ├── openai/
│   │   ├── OpenAIProvider.kt
│   │   ├── OpenAIModels.kt
│   │   └── OpenAIClient.kt
│   │
│   └── google/
│       ├── GoogleProvider.kt
│       └── GoogleClient.kt
│
├── embedding/                # 嵌入模型
│   ├── LocalEmbedding.kt
│   ├── OpenAIEmbedding.kt
│   └── CohereEmbedding.kt
│
├── util/                     # 工具类
│   ├── TokenCounter.kt
│   ├── RateLimiter.kt
│   └── RetryHandler.kt
│
└── config/                   # 配置
    └── LlmProviderConfig.kt
```

---

## 4. 核心接口

### 4.1 LlmProvider - LLM 提供商接口

```kotlin
package com.everflow.llm.api

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/
import com.everflow.llm.model.*
import kotlinx.coroutines.flow.Flow

/**
 * LLM 提供商接口
 * 所有 LLM 提供商实现都需要实现此接口
 */
interface LlmProvider {  // 通过 Plugin Manifest 注册，不再需要 Spi 接口
    
    /**
     * 提供商名称
     */
    override val spiName: String
    
    /**
     * 支持的模型列表
     */
    val supportedModels: List<ModelInfo>
    
    /**
     * 同步完成请求
     */
    suspend fun complete(request: CompletionRequest): CompletionResponse
    
    /**
     * 流式完成请求
     */
    fun stream(request: CompletionRequest): Flow<CompletionChunk>
    
    /**
     * 检查模型是否支持
     */
    fun isModelSupported(model: String): Boolean {
        return supportedModels.any { it.id == model }
    }
    
    /**
     * 获取模型信息
     */
    fun getModelInfo(model: String): ModelInfo? {
        return supportedModels.find { it.id == model }
    }
    
    /**
     * 计算 Token 数量（估算）
     */
    suspend fun countTokens(messages: List<Message>): Int
}

/**
 * 支持工具调用的 LLM 提供商
 */
interface ToolCallableLlmProvider : LlmProvider {
    /**
     * 支持的工具调用能力
     */
    val toolCallCapabilities: ToolCallCapabilities
}

/**
 * 工具调用能力
 */
data class ToolCallCapabilities(
    val parallelToolCalls: Boolean = true,
    val maxTools: Int = 100,
    val supportedToolTypes: Set<String> = setOf("function")
)
```

### 4.2 请求/响应模型

```kotlin
package com.everflow.llm.model

import com.everflow.core.model.Message
import com.everflow.core.model.ToolCall
import com.everflow.core.model.TokenUsage
import kotlinx.serialization.Serializable

/**
 * 完成请求
 */
@Serializable
data class CompletionRequest(
    /** 模型 ID */
    val model: String,
    
    /** 消息列表 */
    val messages: List<Message>,
    
    /** 温度 (0-2) */
    val temperature: Double = 0.7,
    
    /** 最大输出 Token */
    val maxTokens: Int = 4096,
    
    /** 工具定义 */
    val tools: List<ToolDefinition>? = null,
    
    /** 工具选择策略 */
    val toolChoice: ToolChoice? = null,
    
    /** 思考模式 (Anthropic 特有) */
    val thinking: ThinkingConfig? = null,
    
    /** 停止序列 */
    val stopSequences: List<String>? = null,
    
    /** Top P */
    val topP: Double? = null,
    
    /** 频率惩罚 */
    val frequencyPenalty: Double? = null,
    
    /** 存在惩罚 */
    val presencePenalty: Double? = null,
    
    /** 系统指令 (部分模型使用) */
    val system: String? = null,
    
    /** 用户 ID (用于滥用检测) */
    val userId: String? = null
)

/**
 * 工具定义
 */
@Serializable
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonSchema
)

/**
 * JSON Schema
 */
@Serializable
data class JsonSchema(
    val type: String = "object",
    val properties: Map<String, PropertySchema> = emptyMap(),
    val required: List<String> = emptyList()
)

@Serializable
data class PropertySchema(
    val type: String,
    val description: String? = null,
    val enum: List<String>? = null,
    val default: String? = null
)

/**
 * 工具选择策略
 */
@Serializable
sealed class ToolChoice {
    @Serializable
    object Auto : ToolChoice()
    
    @Serializable
    object None : ToolChoice()
    
    @Serializable
    object Required : ToolChoice()
    
    @Serializable
    data class Specific(val name: String) : ToolChoice()
}

/**
 * 思考模式配置 (Anthropic Extended Thinking)
 */
@Serializable
data class ThinkingConfig(
    val enabled: Boolean = false,
    val budgetTokens: Int = 10000
)

/**
 * 完成响应
 */
@Serializable
data class CompletionResponse(
    /** 响应 ID */
    val id: String,
    
    /** 模型 */
    val model: String,
    
    /** 内容 */
    val content: String,
    
    /** 工具调用 */
    val toolCalls: List<ToolCall>? = null,
    
    /** 思考内容 (如果启用) */
    val thinking: String? = null,
    
    /** Token 使用量 */
    val usage: TokenUsage,
    
    /** 停止原因 */
    val stopReason: StopReason,
    
    /** 创建时间 */
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * 停止原因
 */
enum class StopReason {
    END_TURN,       // 正常结束
    MAX_TOKENS,     // 达到最大 Token
    STOP_SEQUENCE,  // 遇到停止序列
    TOOL_USE        // 工具调用
}

/**
 * 流式响应块
 */
@Serializable
data class CompletionChunk(
    /** 内容增量 */
    val delta: String,
    
    /** 是否完成 */
    val isComplete: Boolean = false,
    
    /** 工具调用增量 */
    val toolCallDelta: ToolCallDelta? = null,
    
    /** 最终 Token 使用量 (仅最后一块) */
    val usage: TokenUsage? = null
)

@Serializable
data class ToolCallDelta(
    val index: Int,
    val id: String? = null,
    val name: String? = null,
    val argumentsDelta: String? = null
)
```

### 4.3 模型信息

```kotlin
package com.everflow.llm.model

import kotlinx.serialization.Serializable

/**
 * 模型信息
 */
@Serializable
data class ModelInfo(
    /** 模型 ID */
    val id: String,
    
    /** 显示名称 */
    val displayName: String,
    
    /** 提供商 */
    val provider: String,
    
    /** 上下文窗口大小 */
    val contextWindow: Int,
    
    /** 最大输出 Token */
    val maxOutputTokens: Int,
    
    /** 是否支持工具调用 */
    val supportsTools: Boolean = true,
    
    /** 是否支持 Vision */
    val supportsVision: Boolean = false,
    
    /** 是否支持思考模式 */
    val supportsThinking: Boolean = false,
    
    /** 输入价格 ($/1M tokens) */
    val inputPricePerMillion: Double? = null,
    
    /** 输出价格 ($/1M tokens) */
    val outputPricePerMillion: Double? = null,
    
    /** 发布日期 */
    val releaseDate: String? = null,
    
    /** 废弃日期 */
    val deprecationDate: String? = null
)

/**
 * 预定义模型常量
 */
object Models {
    // Anthropic
    const val CLAUDE_OPUS_4 = "claude-opus-4-20250514"
    const val CLAUDE_SONNET_4 = "claude-sonnet-4-20250514"
    const val CLAUDE_HAIKU_4 = "claude-haiku-4-20250514"
    
    // OpenAI
    const val GPT_4O = "gpt-4o"
    const val GPT_4O_MINI = "gpt-4o-mini"
    const val GPT_4_TURBO = "gpt-4-turbo"
    
    // Google
    const val GEMINI_2_FLASH = "gemini-2.0-flash"
    const val GEMINI_2_PRO = "gemini-2.0-pro"
}
```

---

## 5. 提供商实现

### 5.1 Anthropic 提供商

```kotlin
package com.everflow.llm.provider.anthropic

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/Implementation
import com.everflow.llm.api.LlmProvider
import com.everflow.llm.api.ToolCallableLlmProvider
import com.everflow.llm.api.ToolCallCapabilities
import com.everflow.llm.model.*
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json

// Plugin Manifest: {"interface": "LlmProvider", "implementation": "anthropic", "priority": 10}
class AnthropicProvider(
    private val config: AnthropicConfig
) : ToolCallableLlmProvider {
    
    override val spiName = "anthropic"
    
    override val supportedModels = AnthropicModels.all
    
    override val toolCallCapabilities = ToolCallCapabilities(
        parallelToolCalls = true,
        maxTools = 100
    )
    
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
    
    private val client = HttpClient {
        install(ContentNegotiation) {
            json(json)
        }
        
        install(HttpTimeout) {
            requestTimeoutMillis = config.timeout
            connectTimeoutMillis = 10_000
        }
        
        defaultRequest {
            url(config.baseUrl)
            header("x-api-key", config.apiKey)
            header("anthropic-version", "2024-01-01")
            contentType(ContentType.Application.Json)
        }
    }
    
    override suspend fun complete(request: CompletionRequest): CompletionResponse {
        val anthropicRequest = request.toAnthropicRequest()
        
        val response = client.post("/v1/messages") {
            setBody(anthropicRequest)
        }
        
        if (!response.status.isSuccess()) {
            val error = response.body<AnthropicError>()
            throw LlmException("Anthropic API error: ${error.message}", error.type)
        }
        
        return response.body<AnthropicResponse>().toCompletionResponse()
    }
    
    override fun stream(request: CompletionRequest): Flow<CompletionChunk> = flow {
        val anthropicRequest = request.toAnthropicRequest().copy(stream = true)
        
        client.preparePost("/v1/messages") {
            setBody(anthropicRequest)
        }.execute { response ->
            val channel = response.bodyAsChannel()
            
            // 解析 SSE 流
            while (!channel.isClosedForRead) {
                val line = channel.readUTF8Line() ?: continue
                
                if (line.startsWith("data: ")) {
                    val data = line.removePrefix("data: ")
                    if (data == "[DONE]") break
                    
                    val event = json.decodeFromString<AnthropicStreamEvent>(data)
                    emit(event.toCompletionChunk())
                }
            }
        }
    }
    
    override suspend fun countTokens(messages: List<Message>): Int {
        // 使用 Anthropic 的 Token 计数 API
        val request = TokenCountRequest(
            model = Models.CLAUDE_SONNET_4,
            messages = messages.map { it.toAnthropicMessage() }
        )
        
        val response = client.post("/v1/messages/count_tokens") {
            setBody(request)
        }
        
        return response.body<TokenCountResponse>().inputTokens
    }
    
    private fun CompletionRequest.toAnthropicRequest(): AnthropicRequest {
        return AnthropicRequest(
            model = model,
            messages = messages.filter { it.role != Role.SYSTEM }.map { it.toAnthropicMessage() },
            system = messages.filter { it.role == Role.SYSTEM }.joinToString("\n") { it.content },
            maxTokens = maxTokens,
            temperature = temperature,
            tools = tools?.map { it.toAnthropicTool() },
            toolChoice = toolChoice?.toAnthropicToolChoice(),
            metadata = if (thinking?.enabled == true) {
                mapOf("thinking" to mapOf("budget_tokens" to thinking.budgetTokens))
            } else null
        )
    }
}

/**
 * Anthropic 配置
 */
data class AnthropicConfig(
    val apiKey: String,
    val baseUrl: String = "https://api.anthropic.com",
    val timeout: Long = 120_000,
    val maxRetries: Int = 3
)

/**
 * Anthropic 预定义模型
 */
object AnthropicModels {
    val CLAUDE_OPUS_4 = ModelInfo(
        id = Models.CLAUDE_OPUS_4,
        displayName = "Claude Everflow 4",
        provider = "anthropic",
        contextWindow = 200_000,
        maxOutputTokens = 32_000,
        supportsTools = true,
        supportsVision = true,
        supportsThinking = true,
        inputPricePerMillion = 15.0,
        outputPricePerMillion = 75.0
    )
    
    val CLAUDE_SONNET_4 = ModelInfo(
        id = Models.CLAUDE_SONNET_4,
        displayName = "Claude Sonnet 4",
        provider = "anthropic",
        contextWindow = 200_000,
        maxOutputTokens = 16_000,
        supportsTools = true,
        supportsVision = true,
        supportsThinking = true,
        inputPricePerMillion = 3.0,
        outputPricePerMillion = 15.0
    )
    
    val CLAUDE_HAIKU_4 = ModelInfo(
        id = Models.CLAUDE_HAIKU_4,
        displayName = "Claude Haiku 4",
        provider = "anthropic",
        contextWindow = 200_000,
        maxOutputTokens = 8_000,
        supportsTools = true,
        supportsVision = true,
        supportsThinking = false,
        inputPricePerMillion = 0.25,
        outputPricePerMillion = 1.25
    )
    
    val all = listOf(CLAUDE_OPUS_4, CLAUDE_SONNET_4, CLAUDE_HAIKU_4)
}
```

### 5.2 OpenAI 提供商

```kotlin
package com.everflow.llm.provider.openai

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/Implementation
import com.everflow.llm.api.LlmProvider
import com.everflow.llm.api.ToolCallableLlmProvider
import com.everflow.llm.model.*

// Plugin Manifest: {"interface": "LlmProvider", "implementation": "openai"}
class OpenAIProvider(
    private val config: OpenAIConfig
) : ToolCallableLlmProvider {
    
    override val spiName = "openai"
    
    override val supportedModels = OpenAIModels.all
    
    override val toolCallCapabilities = ToolCallCapabilities(
        parallelToolCalls = true,
        maxTools = 128
    )
    
    // ... 实现类似 Anthropic
    
    override suspend fun complete(request: CompletionRequest): CompletionResponse {
        val openaiRequest = request.toOpenAIRequest()
        
        val response = client.post("/v1/chat/completions") {
            setBody(openaiRequest)
        }
        
        return response.body<OpenAIResponse>().toCompletionResponse()
    }
    
    override fun stream(request: CompletionRequest): Flow<CompletionChunk> = flow {
        // SSE 流式处理
    }
    
    override suspend fun countTokens(messages: List<Message>): Int {
        // 使用 tiktoken 或 API
        return estimateTokens(messages)
    }
}

data class OpenAIConfig(
    val apiKey: String,
    val baseUrl: String = "https://api.openai.com",
    val organization: String? = null,
    val timeout: Long = 60_000
)

object OpenAIModels {
    val GPT_4O = ModelInfo(
        id = Models.GPT_4O,
        displayName = "GPT-4o",
        provider = "openai",
        contextWindow = 128_000,
        maxOutputTokens = 16_384,
        supportsTools = true,
        supportsVision = true,
        inputPricePerMillion = 2.5,
        outputPricePerMillion = 10.0
    )
    
    val GPT_4O_MINI = ModelInfo(
        id = Models.GPT_4O_MINI,
        displayName = "GPT-4o Mini",
        provider = "openai",
        contextWindow = 128_000,
        maxOutputTokens = 16_384,
        supportsTools = true,
        supportsVision = true,
        inputPricePerMillion = 0.15,
        outputPricePerMillion = 0.6
    )
    
    val all = listOf(GPT_4O, GPT_4O_MINI)
}
```

---

## 6. 嵌入模型

### 6.1 EmbeddingProvider 接口

```kotlin
package com.everflow.llm.api

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/

/**
 * 嵌入模型提供商接口
 */
interface EmbeddingProvider : Spi {
    
    /**
     * 向量维度
     */
    val dimensions: Int
    
    /**
     * 生成单个文本的嵌入向量
     */
    suspend fun embed(text: String): FloatArray
    
    /**
     * 批量生成嵌入向量
     */
    suspend fun embedBatch(texts: List<String>): List<FloatArray>
    
    /**
     * 计算两个向量的相似度
     */
    fun similarity(a: FloatArray, b: FloatArray): Float {
        require(a.size == b.size) { "Vector dimensions must match" }
        
        var dotProduct = 0f
        var normA = 0f
        var normB = 0f
        
        for (i in a.indices) {
            dotProduct += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        
        return dotProduct / (kotlin.math.sqrt(normA) * kotlin.math.sqrt(normB))
    }
}
```

### 6.2 OpenAI Embedding

```kotlin
package com.everflow.llm.embedding

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/Implementation
import com.everflow.llm.api.EmbeddingProvider

// Plugin Manifest: {"interface": "EmbeddingProvider", "implementation": "openai-embedding"}
class OpenAIEmbedding(
    private val apiKey: String,
    private val model: String = "text-embedding-3-small"
) : EmbeddingProvider {
    
    override val spiName = "openai-embedding"
    
    override val dimensions = when (model) {
        "text-embedding-3-small" -> 1536
        "text-embedding-3-large" -> 3072
        else -> 1536
    }
    
    private val client = HttpClient { /* 配置 */ }
    
    override suspend fun embed(text: String): FloatArray {
        return embedBatch(listOf(text)).first()
    }
    
    override suspend fun embedBatch(texts: List<String>): List<FloatArray> {
        val request = EmbeddingRequest(
            model = model,
            input = texts
        )
        
        val response = client.post("https://api.openai.com/v1/embeddings") {
            header("Authorization", "Bearer $apiKey")
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        
        return response.body<EmbeddingResponse>().data.map { it.embedding.toFloatArray() }
    }
}
```

### 6.3 本地 ONNX Embedding

```kotlin
package com.everflow.llm.embedding

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/Implementation
import com.everflow.llm.api.EmbeddingProvider

/**
 * 本地 ONNX 嵌入模型
 * 使用 ONNX Runtime 运行本地模型
 */
// Plugin Manifest: {"interface": "EmbeddingProvider", "implementation": "onnx-embedding"}
class OnnxEmbedding(
    private val modelPath: String,
    override val dimensions: Int = 384
) : EmbeddingProvider {
    
    override val spiName = "onnx-embedding"
    
    // ONNX Runtime 会话（懒加载）
    private val session by lazy {
        // 初始化 ONNX Runtime
        OrtEnvironment.getEnvironment().createSession(modelPath)
    }
    
    override suspend fun embed(text: String): FloatArray = withContext(Dispatchers.Default) {
        // 1. Tokenize
        val tokens = tokenize(text)
        
        // 2. 创建输入 Tensor
        val inputIds = OnnxTensor.createTensor(env, arrayOf(tokens.ids))
        val attentionMask = OnnxTensor.createTensor(env, arrayOf(tokens.mask))
        
        // 3. 运行推理
        val outputs = session.run(mapOf(
            "input_ids" to inputIds,
            "attention_mask" to attentionMask
        ))
        
        // 4. 提取嵌入向量 (mean pooling)
        val embeddings = outputs[0].value as Array<Array<FloatArray>>
        meanPooling(embeddings[0], tokens.mask)
    }
    
    override suspend fun embedBatch(texts: List<String>): List<FloatArray> {
        return texts.map { embed(it) }  // 可优化为批量处理
    }
    
    private fun meanPooling(embeddings: Array<FloatArray>, mask: LongArray): FloatArray {
        val result = FloatArray(dimensions)
        var count = 0
        
        for (i in embeddings.indices) {
            if (mask[i] == 1L) {
                for (j in 0 until dimensions) {
                    result[j] += embeddings[i][j]
                }
                count++
            }
        }
        
        for (j in 0 until dimensions) {
            result[j] /= count
        }
        
        return result
    }
}
```

---

## 7. LLM 管理器

```kotlin
package com.everflow.llm.api

// 插件通过 manifest.json 注册，见 examples/plugins/llm-anthropic/Loader

/**
 * LLM 管理器
 * 管理多个 LLM 提供商，提供统一访问入口
 */
class LlmManager(
    private val config: LlmManagerConfig
) {
    private val providers = mutableMapOf<String, LlmProvider>()
    private val embeddings = mutableMapOf<String, EmbeddingProvider>()
    
    init {
        // 通过 Plugin Registry 加载（从 manifest.json 发现）
        // PluginRegistry.getAll("LlmProvider").forEach { providers[it.name] = it }
        // PluginRegistry.getAll("EmbeddingProvider").forEach { embeddings[it.name] = it }
    }
    
    /**
     * 获取默认 LLM 提供商
     */
    fun getDefaultProvider(): LlmProvider {
        return providers[config.defaultProvider]
            ?: throw IllegalStateException("Default provider not found: ${config.defaultProvider}")
    }
    
    /**
     * 获取指定提供商
     */
    fun getProvider(name: String): LlmProvider? = providers[name]
    
    /**
     * 根据模型 ID 获取提供商
     */
    fun getProviderForModel(model: String): LlmProvider? {
        return providers.values.find { it.isModelSupported(model) }
    }
    
    /**
     * 获取嵌入模型
     */
    fun getEmbedding(name: String? = null): EmbeddingProvider {
        val providerName = name ?: config.defaultEmbedding
        return embeddings[providerName]
            ?: throw IllegalStateException("Embedding provider not found: $providerName")
    }
    
    /**
     * 注册提供商
     */
    fun register(provider: LlmProvider) {
        providers[provider.spiName] = provider
    }
    
    /**
     * 完成请求（自动选择提供商）
     */
    suspend fun complete(request: CompletionRequest): CompletionResponse {
        val provider = getProviderForModel(request.model)
            ?: throw IllegalArgumentException("No provider supports model: ${request.model}")
        return provider.complete(request)
    }
    
    /**
     * 列出所有可用模型
     */
    fun listModels(): List<ModelInfo> {
        return providers.values.flatMap { it.supportedModels }
    }
}

data class LlmManagerConfig(
    val defaultProvider: String = "anthropic",
    val defaultEmbedding: String = "openai-embedding"
)
```

---

## 8. 重试和错误处理

```kotlin
package com.everflow.llm.util

import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.pow

/**
 * 重试处理器
 */
class RetryHandler(
    private val maxRetries: Int = 3,
    private val initialDelay: Long = 1000,
    private val maxDelay: Long = 30000,
    private val multiplier: Double = 2.0
) {
    /**
     * 带重试的执行
     */
    suspend fun <T> withRetry(
        retryOn: Set<Class<out Throwable>> = setOf(
            java.io.IOException::class.java,
            io.ktor.client.plugins.HttpRequestTimeoutException::class.java
        ),
        block: suspend () -> T
    ): T {
        var lastException: Throwable? = null
        var currentDelay = initialDelay
        
        repeat(maxRetries + 1) { attempt ->
            try {
                return block()
            } catch (e: Throwable) {
                if (retryOn.none { it.isInstance(e) }) {
                    throw e
                }
                
                lastException = e
                
                if (attempt < maxRetries) {
                    // 检查是否是速率限制错误
                    val retryAfter = extractRetryAfter(e)
                    val delayMs = retryAfter ?: currentDelay
                    
                    delay(delayMs)
                    currentDelay = min((currentDelay * multiplier).toLong(), maxDelay)
                }
            }
        }
        
        throw RetryExhaustedException(
            "Retry exhausted after $maxRetries attempts",
            maxRetries,
            lastException
        )
    }
    
    private fun extractRetryAfter(e: Throwable): Long? {
        // 从响应头提取 Retry-After
        return null
    }
}

/**
 * 速率限制器
 */
class RateLimiter(
    private val requestsPerMinute: Int
) {
    private val tokens = java.util.concurrent.atomic.AtomicInteger(requestsPerMinute)
    private var lastRefill = System.currentTimeMillis()
    
    suspend fun acquire() {
        while (true) {
            refillIfNeeded()
            
            if (tokens.decrementAndGet() >= 0) {
                return
            }
            
            tokens.incrementAndGet()
            delay(1000)  // 等待 1 秒后重试
        }
    }
    
    private fun refillIfNeeded() {
        val now = System.currentTimeMillis()
        val elapsed = now - lastRefill
        
        if (elapsed >= 60_000) {
            tokens.set(requestsPerMinute)
            lastRefill = now
        }
    }
}
```

---

## 9. 异常定义

```kotlin
package com.everflow.llm

import com.everflow.core.exception.EverflowException

/**
 * LLM 异常
 */
open class LlmException(
    message: String,
    val errorType: String? = null,
    cause: Throwable? = null
) : EverflowException("LLM_ERROR", message, cause)

/**
 * API 错误
 */
class LlmApiException(
    message: String,
    val statusCode: Int,
    errorType: String? = null
) : LlmException(message, errorType)

/**
 * 速率限制错误
 */
class RateLimitException(
    message: String,
    val retryAfter: Long? = null
) : LlmException(message, "rate_limit")

/**
 * 上下文过长错误
 */
class ContextTooLongException(
    message: String,
    val maxTokens: Int,
    val requestedTokens: Int
) : LlmException(message, "context_too_long")

/**
 * 模型不可用错误
 */
class ModelUnavailableException(
    model: String
) : LlmException("Model unavailable: $model", "model_unavailable")
```

---

## 10. Gradle 配置（Kotlin/JVM 参考实现）

```kotlin
// everflow-llm/build.gradle.kts
plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    // 内部依赖
    api(project(":everflow-core"))
    
    // HTTP 客户端
    implementation("io.ktor:ktor-client-core:2.3.7")
    implementation("io.ktor:ktor-client-cio:2.3.7")
    implementation("io.ktor:ktor-client-content-negotiation:2.3.7")
    implementation("io.ktor:ktor-serialization-kotlinx-json:2.3.7")
    implementation("io.ktor:ktor-client-logging:2.3.7")
    
    // ONNX Runtime (可选，本地嵌入)
    compileOnly("com.microsoft.onnxruntime:onnxruntime:1.16.3")
    
    // 测试
    testImplementation("io.kotest:kotest-runner-junit5:5.8.0")
    testImplementation("io.mockk:mockk:1.13.8")
    testImplementation("io.ktor:ktor-client-mock:2.3.7")
}
```

---

## 11. 测试覆盖目标

| 类/接口 | 测试文件 | 覆盖率目标 |
|---------|----------|-----------|
| AnthropicProvider | AnthropicProviderTest.kt | 85% |
| OpenAIProvider | OpenAIProviderTest.kt | 85% |
| LlmManager | LlmManagerTest.kt | 90% |
| RetryHandler | RetryHandlerTest.kt | 95% |
| EmbeddingProvider | EmbeddingProviderTest.kt | 85% |

---

下一篇: [模块-工具](./模块-工具.md)
