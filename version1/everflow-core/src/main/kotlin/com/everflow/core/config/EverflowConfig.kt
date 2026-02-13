package com.everflow.core.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Everflow 主配置 — 值对象
 *
 * 对应 schemas/everflow.schema.json 的定义。
 * 使用 kotlinx.serialization 实现类型安全的配置反序列化。
 *
 * 配置层次：环境变量 > 命令行参数 > 配置文件 > 代码默认值
 */
@Serializable
data class EverflowConfig(
    val engine: EngineConfig = EngineConfig(),
    val llm: LlmConfig = LlmConfig(),
    val memory: MemoryConfig = MemoryConfig(),
    val agents: Map<String, AgentConfig> = emptyMap(),
    val scheduler: SchedulerConfig = SchedulerConfig(),
    val channels: Map<String, ChannelConfig> = emptyMap(),
    val resilience: ResilienceConfig = ResilienceConfig(),
    val distributed: DistributedConfig = DistributedConfig(),
) {
    companion object {
        /** 默认配置 */
        fun default(): EverflowConfig = EverflowConfig()
    }
}

@Serializable
data class EngineConfig(
    val name: String = "everflow",
    val timezone: String = "UTC",
    @SerialName("max_concurrent_agents")
    val maxConcurrentAgents: Int = 5,
    @SerialName("default_timeout_ms")
    val defaultTimeoutMs: Long = 1_800_000,
) {
    init {
        require(maxConcurrentAgents >= 1) { "maxConcurrentAgents must be >= 1" }
        require(defaultTimeoutMs >= 1000) { "defaultTimeoutMs must be >= 1000" }
    }
}

@Serializable
data class LlmConfig(
    @SerialName("default_provider")
    val defaultProvider: String = "anthropic",
    val providers: Map<String, ProviderConfig> = emptyMap(),
)

@Serializable
data class ProviderConfig(
    @SerialName("api_key")
    val apiKey: String = "",
    @SerialName("base_url")
    val baseUrl: String? = null,
    @SerialName("default_model")
    val defaultModel: String = "",
    @SerialName("timeout_ms")
    val timeoutMs: Long = 60_000,
    @SerialName("max_retries")
    val maxRetries: Int = 3,
)

@Serializable
data class MemoryConfig(
    @SerialName("storage_path")
    val storagePath: String = "./memory",
    @SerialName("retrieval_provider")
    val retrievalProvider: String = "keyword",
    @SerialName("vector_enabled")
    val vectorEnabled: Boolean = false,
    @SerialName("vector_index_path")
    val vectorIndexPath: String = "./memory/.vectors",
)

@Serializable
data class AgentConfig(
    val model: String = "claude-sonnet-4",
    val temperature: Double = 0.7,
    @SerialName("max_tokens")
    val maxTokens: Int = 4096,
    val tools: List<String> = emptyList(),
    @SerialName("system_prompt")
    val systemPrompt: String? = null,
    @SerialName("timeout_ms")
    val timeoutMs: Long? = null,
    val role: String = "specialist",
) {
    init {
        require(temperature in 0.0..2.0) { "temperature must be in [0.0, 2.0]" }
        require(maxTokens >= 1) { "maxTokens must be >= 1" }
    }
}

@Serializable
data class SchedulerConfig(
    val enabled: Boolean = true,
    val timezone: String = "Asia/Shanghai",
    @SerialName("heartbeat_interval_ms")
    val heartbeatIntervalMs: Long = 1_800_000,
    val jobs: Map<String, JobConfig> = emptyMap(),
)

@Serializable
data class JobConfig(
    val enabled: Boolean = true,
    val cron: String,
    val agent: String? = null,
    val workflow: String? = null,
    val task: String = "",
)

@Serializable
data class ChannelConfig(
    val type: String,
    val enabled: Boolean = true,
    val config: Map<String, String> = emptyMap(),
)

@Serializable
data class ResilienceConfig(
    @SerialName("llm_fallback_chain")
    val llmFallbackChain: List<String> = listOf("claude-sonnet-4", "claude-haiku-4", "cache"),
    @SerialName("memory_fallback_chain")
    val memoryFallbackChain: List<String> = listOf("pageindex", "vector", "keyword", "none"),
    @SerialName("circuit_breaker")
    val circuitBreaker: CircuitBreakerConfig = CircuitBreakerConfig(),
    val retry: RetryConfig = RetryConfig(),
)

@Serializable
data class CircuitBreakerConfig(
    @SerialName("failure_threshold")
    val failureThreshold: Int = 5,
    @SerialName("reset_timeout_ms")
    val resetTimeoutMs: Long = 30_000,
)

@Serializable
data class RetryConfig(
    @SerialName("max_attempts")
    val maxAttempts: Int = 3,
    @SerialName("initial_delay_ms")
    val initialDelayMs: Long = 1_000,
    @SerialName("max_delay_ms")
    val maxDelayMs: Long = 30_000,
    @SerialName("backoff_multiplier")
    val backoffMultiplier: Double = 2.0,
)

@Serializable
data class DistributedConfig(
    val enabled: Boolean = false,
    @SerialName("state_store")
    val stateStore: String = "memory",
    @SerialName("event_bus")
    val eventBus: String = "memory",
    @SerialName("lock_provider")
    val lockProvider: String = "local",
)
