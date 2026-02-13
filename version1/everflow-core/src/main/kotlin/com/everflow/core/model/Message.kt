package com.everflow.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 消息角色
 * 对应 protocols/core/common.proto 中的 Role 枚举
 */
@Serializable
enum class Role {
    @SerialName("system") SYSTEM,
    @SerialName("user") USER,
    @SerialName("assistant") ASSISTANT,
    @SerialName("tool") TOOL,
}

/**
 * 消息 — 值对象
 *
 * 对应 protocols/core/common.proto 中的 Message。
 * 作为 DDD 值对象，不可变且通过属性值判等。
 *
 * 使用工厂方法模式提供便捷的创建方式。
 */
@Serializable
data class Message(
    val role: Role,
    val content: String,
    val name: String? = null,
    @SerialName("tool_call_id")
    val toolCallId: String? = null,
    @SerialName("tool_calls")
    val toolCalls: List<ToolCall>? = null,
) {
    companion object {
        fun system(content: String): Message = Message(Role.SYSTEM, content)
        fun user(content: String): Message = Message(Role.USER, content)
        fun assistant(content: String): Message = Message(Role.ASSISTANT, content)
        fun assistant(content: String, toolCalls: List<ToolCall>): Message =
            Message(Role.ASSISTANT, content, toolCalls = toolCalls)

        fun tool(content: String, toolCallId: String): Message =
            Message(Role.TOOL, content, toolCallId = toolCallId)
    }
}

/**
 * 工具调用 — 值对象
 * 对应 protocols/core/common.proto 中的 ToolCall
 */
@Serializable
data class ToolCall(
    val id: String,
    val name: String,
    @SerialName("arguments_json")
    val argumentsJson: String,
)

/**
 * Token 使用量 — 值对象
 * 对应 protocols/core/common.proto 中的 TokenUsage
 */
@Serializable
data class TokenUsage(
    @SerialName("prompt_tokens")
    val promptTokens: Int,
    @SerialName("completion_tokens")
    val completionTokens: Int,
    @SerialName("total_tokens")
    val totalTokens: Int,
) {
    init {
        require(promptTokens >= 0) { "promptTokens must be non-negative" }
        require(completionTokens >= 0) { "completionTokens must be non-negative" }
        require(totalTokens >= 0) { "totalTokens must be non-negative" }
    }

    operator fun plus(other: TokenUsage): TokenUsage = TokenUsage(
        promptTokens = this.promptTokens + other.promptTokens,
        completionTokens = this.completionTokens + other.completionTokens,
        totalTokens = this.totalTokens + other.totalTokens,
    )

    companion object {
        val ZERO = TokenUsage(0, 0, 0)
    }
}
