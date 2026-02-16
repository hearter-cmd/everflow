package com.everflow.agent.config

/**
 * Agent 模块配置 — 值对象
 *
 * 集中管理 Agent 相关的配置参数。
 * 不可变，init 块做防御性校验。
 */
data class AgentConfig(
    val maxConcurrentSessions: Int = 10,
    val defaultTimeoutMs: Long = 1_800_000L,
    val defaultModel: String = "claude-sonnet-4-20250514",
    val defaultTemperature: Double = 0.1,
    val defaultMaxTokens: Int = 4096,
    val maxRetries: Int = 3,
    val retryDelayMs: Long = 1000L,
) {
    init {
        require(maxConcurrentSessions > 0) { "maxConcurrentSessions must be positive" }
        require(defaultTimeoutMs > 0) { "defaultTimeoutMs must be positive" }
        require(defaultModel.isNotBlank()) { "defaultModel must not be blank" }
        require(defaultTemperature in 0.0..2.0) { "defaultTemperature must be in [0.0, 2.0]" }
        require(defaultMaxTokens > 0) { "defaultMaxTokens must be positive" }
        require(maxRetries >= 0) { "maxRetries must be non-negative" }
        require(retryDelayMs >= 0) { "retryDelayMs must be non-negative" }
    }
}
