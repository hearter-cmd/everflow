package com.everflow.llm.model

import com.everflow.core.model.TokenUsage
import com.everflow.core.model.ToolCall
import kotlinx.serialization.Serializable

/**
 * LLM 补全响应 — 值对象
 *
 * 封装 LLM 提供者返回的完整响应。
 */
@Serializable
data class CompletionResponse(
    val content: String,
    val stopReason: StopReason,
    val tokenUsage: TokenUsage,
    val model: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val thinkingContent: String? = null,
)

/**
 * 流式补全数据块 — 值对象
 *
 * 流式响应中的单个数据块，所有字段可选。
 */
@Serializable
data class CompletionChunk(
    val content: String? = null,
    val stopReason: StopReason? = null,
    val tokenUsage: TokenUsage? = null,
    val toolCalls: List<ToolCall>? = null,
)
