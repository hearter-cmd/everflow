package com.everflow.task.timeout

/**
 * 超时配置 — 值对象
 *
 * 为任务、LLM 请求和工具执行配置独立的超时时间。
 * 不可变，init 块做防御性校验。
 */
data class TimeoutConfig(
    val taskTimeoutMs: Long = 30 * 60 * 1000L,       // 30 分钟
    val llmRequestTimeoutMs: Long = 2 * 60 * 1000L,  // 2 分钟
    val toolExecutionTimeoutMs: Long = 5 * 60 * 1000L, // 5 分钟
) {
    init {
        require(taskTimeoutMs > 0) { "taskTimeoutMs must be positive" }
        require(llmRequestTimeoutMs > 0) { "llmRequestTimeoutMs must be positive" }
        require(toolExecutionTimeoutMs > 0) { "toolExecutionTimeoutMs must be positive" }
    }
}
