package com.everflow.core

import com.everflow.core.config.*

/**
 * Everflow 配置 DSL 入口
 *
 * 提供 Kotlin DSL 风格的配置构建能力。
 *
 * ```kotlin
 * val config = Everflow.builder {
 *     engine {
 *         name = "my-engine"
 *         maxConcurrentAgents = 10
 *     }
 *     resilience {
 *         retry {
 *             maxAttempts = 5
 *         }
 *         circuitBreaker {
 *             failureThreshold = 10
 *         }
 *     }
 * }
 * ```
 */
object Everflow {

    /**
     * DSL 构建 EverflowConfig
     *
     * @param block 配置 DSL 块
     * @return 构建完成的 [EverflowConfig] 实例
     * @throws IllegalArgumentException 当配置值无效时
     */
    fun builder(block: EverflowConfigBuilder.() -> Unit): EverflowConfig {
        return EverflowConfigBuilder().apply(block).build()
    }
}

/**
 * EverflowConfig DSL 构建器
 */
class EverflowConfigBuilder {

    private var engineBuilder: EngineConfigBuilder? = null
    private var llmBuilder: LlmConfigBuilder? = null
    private var memoryBuilder: MemoryConfigBuilder? = null
    private var resilienceBuilder: ResilienceConfigBuilder? = null

    /** 配置引擎参数 */
    fun engine(block: EngineConfigBuilder.() -> Unit) {
        engineBuilder = EngineConfigBuilder().apply(block)
    }

    /** 配置 LLM 提供者 */
    fun llm(block: LlmConfigBuilder.() -> Unit) {
        llmBuilder = LlmConfigBuilder().apply(block)
    }

    /** 配置内存存储 */
    fun memory(block: MemoryConfigBuilder.() -> Unit) {
        memoryBuilder = MemoryConfigBuilder().apply(block)
    }

    /** 配置韧性策略 */
    fun resilience(block: ResilienceConfigBuilder.() -> Unit) {
        resilienceBuilder = ResilienceConfigBuilder().apply(block)
    }

    /**
     * 构建 EverflowConfig 实例
     *
     * @return 构建完成的 [EverflowConfig]
     * @throws IllegalArgumentException 当子配置包含无效值时
     */
    fun build(): EverflowConfig {
        return EverflowConfig(
            engine = engineBuilder?.build() ?: EngineConfig(),
            llm = llmBuilder?.build() ?: LlmConfig(),
            memory = memoryBuilder?.build() ?: MemoryConfig(),
            resilience = resilienceBuilder?.build() ?: ResilienceConfig(),
        )
    }
}

/**
 * EngineConfig DSL 构建器
 */
class EngineConfigBuilder {
    /** 引擎名称，默认 "everflow" */
    var name: String = "everflow"

    /** 时区，默认 "UTC" */
    var timezone: String = "UTC"

    /** 最大并发 Agent 数，默认 5 */
    var maxConcurrentAgents: Int = 5

    /** 默认超时时间（毫秒），默认 1,800,000 */
    var defaultTimeoutMs: Long = 1_800_000

    fun build(): EngineConfig = EngineConfig(
        name = name,
        timezone = timezone,
        maxConcurrentAgents = maxConcurrentAgents,
        defaultTimeoutMs = defaultTimeoutMs,
    )
}

/**
 * LlmConfig DSL 构建器
 */
class LlmConfigBuilder {
    /** 默认 LLM 提供者，默认 "anthropic" */
    var defaultProvider: String = "anthropic"

    private val providers = mutableMapOf<String, ProviderConfig>()

    /** 配置一个 LLM 提供者 */
    fun provider(name: String, block: ProviderConfigBuilder.() -> Unit) {
        providers[name] = ProviderConfigBuilder().apply(block).build()
    }

    fun build(): LlmConfig = LlmConfig(
        defaultProvider = defaultProvider,
        providers = providers.toMap(),
    )
}

/**
 * ProviderConfig DSL 构建器
 */
class ProviderConfigBuilder {
    /** API 密钥 */
    var apiKey: String = ""

    /** 基础 URL */
    var baseUrl: String? = null

    /** 默认模型 */
    var defaultModel: String = ""

    /** 超时时间（毫秒），默认 60,000 */
    var timeoutMs: Long = 60_000

    /** 最大重试次数，默认 3 */
    var maxRetries: Int = 3

    fun build(): ProviderConfig = ProviderConfig(
        apiKey = apiKey,
        baseUrl = baseUrl,
        defaultModel = defaultModel,
        timeoutMs = timeoutMs,
        maxRetries = maxRetries,
    )
}

/**
 * MemoryConfig DSL 构建器
 */
class MemoryConfigBuilder {
    /** 存储路径，默认 "./memory" */
    var storagePath: String = "./memory"

    /** 检索提供者，默认 "keyword" */
    var retrievalProvider: String = "keyword"

    /** 是否启用向量搜索，默认 false */
    var vectorEnabled: Boolean = false

    /** 向量索引路径，默认 "./memory/.vectors" */
    var vectorIndexPath: String = "./memory/.vectors"

    fun build(): MemoryConfig = MemoryConfig(
        storagePath = storagePath,
        retrievalProvider = retrievalProvider,
        vectorEnabled = vectorEnabled,
        vectorIndexPath = vectorIndexPath,
    )
}

/**
 * ResilienceConfig DSL 构建器
 */
class ResilienceConfigBuilder {
    /** LLM 降级链 */
    var llmFallbackChain: List<String> = listOf("claude-sonnet-4", "claude-haiku-4", "cache")

    /** 内存降级链 */
    var memoryFallbackChain: List<String> = listOf("pageindex", "vector", "keyword", "none")

    private var retryBuilder: RetryConfigBuilder? = null
    private var circuitBreakerBuilder: CircuitBreakerConfigBuilder? = null

    /** 配置重试策略 */
    fun retry(block: RetryConfigBuilder.() -> Unit) {
        retryBuilder = RetryConfigBuilder().apply(block)
    }

    /** 配置熔断器 */
    fun circuitBreaker(block: CircuitBreakerConfigBuilder.() -> Unit) {
        circuitBreakerBuilder = CircuitBreakerConfigBuilder().apply(block)
    }

    fun build(): ResilienceConfig = ResilienceConfig(
        llmFallbackChain = llmFallbackChain,
        memoryFallbackChain = memoryFallbackChain,
        circuitBreaker = circuitBreakerBuilder?.build() ?: CircuitBreakerConfig(),
        retry = retryBuilder?.build() ?: RetryConfig(),
    )
}

/**
 * RetryConfig DSL 构建器
 */
class RetryConfigBuilder {
    /** 最大重试次数，默认 3 */
    var maxAttempts: Int = 3

    /** 初始延迟（毫秒），默认 1,000 */
    var initialDelayMs: Long = 1_000

    /** 最大延迟（毫秒），默认 30,000 */
    var maxDelayMs: Long = 30_000

    /** 退避倍数，默认 2.0 */
    var backoffMultiplier: Double = 2.0

    fun build(): RetryConfig = RetryConfig(
        maxAttempts = maxAttempts,
        initialDelayMs = initialDelayMs,
        maxDelayMs = maxDelayMs,
        backoffMultiplier = backoffMultiplier,
    )
}

/**
 * CircuitBreakerConfig DSL 构建器
 */
class CircuitBreakerConfigBuilder {
    /** 失败阈值，默认 5 */
    var failureThreshold: Int = 5

    /** 重置超时（毫秒），默认 30,000 */
    var resetTimeoutMs: Long = 30_000

    fun build(): CircuitBreakerConfig = CircuitBreakerConfig(
        failureThreshold = failureThreshold,
        resetTimeoutMs = resetTimeoutMs,
    )
}
