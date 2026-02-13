package com.everflow.agent.model

import com.everflow.core.model.TokenUsage

enum class SessionState {
    CREATED, RUNNING, COMPLETED, FAILED, CANCELLED, TIMEOUT, WAITING
}

data class SessionResult(
    val sessionId: String,
    val state: SessionState,
    val output: String? = null,
    val learnings: List<String> = emptyList(),
    val duration: Long = 0L,
    val tokenUsage: TokenUsage = TokenUsage.ZERO,
    val error: String? = null,
)

data class SessionOptions(
    val timeout: Long = 1_800_000L,
    val keepHistory: Boolean = true,
    val wisdomEnabled: Boolean = true,
)
