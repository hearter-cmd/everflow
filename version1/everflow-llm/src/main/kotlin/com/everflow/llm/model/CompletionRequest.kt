package com.everflow.llm.model

import com.everflow.core.model.Message
import kotlinx.serialization.Serializable

/**
 * LLM 补全请求 — 值对象
 *
 * 封装发送给 LLM 提供者的所有参数。
 * init 块执行防御性校验，确保参数合法。
 */
@Serializable
data class CompletionRequest(
    val model: String,
    val messages: List<Message>,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
    val stopSequences: List<String> = emptyList(),
    val tools: List<ToolDefinition> = emptyList(),
    val toolChoice: ToolChoice? = null,
    val thinkingConfig: ThinkingConfig? = null,
    val systemPrompt: String? = null,
) {
    init {
        require(model.isNotBlank()) { "model must not be blank" }
        require(messages.isNotEmpty()) { "messages must not be empty" }
        temperature?.let { require(it in 0.0..2.0) { "temperature must be in [0.0, 2.0]" } }
        maxTokens?.let { require(it > 0) { "maxTokens must be positive" } }
    }
}
