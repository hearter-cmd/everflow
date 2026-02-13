package com.everflow.agent.model

import com.everflow.core.model.ToolCall
import com.everflow.core.model.TokenUsage

sealed interface AgentResult {
    data class Success(
        val content: String,
        val toolCalls: List<ToolCall> = emptyList(),
        val usage: TokenUsage = TokenUsage.ZERO,
        val learnings: List<String> = emptyList(),
    ) : AgentResult

    data class Error(
        val message: String,
        val code: String? = null,
        val retryable: Boolean = false,
        val cause: Throwable? = null,
    ) : AgentResult
}

data class AgentChunk(
    val content: String? = null,
    val toolCalls: List<ToolCall>? = null,
    val done: Boolean = false,
)
