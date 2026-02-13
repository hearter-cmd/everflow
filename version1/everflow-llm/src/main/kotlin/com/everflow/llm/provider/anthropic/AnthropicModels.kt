package com.everflow.llm.provider.anthropic

import com.everflow.llm.model.ModelInfo
import com.everflow.llm.model.Models

/**
 * Anthropic 预定义模型信息
 *
 * 包含 Claude Opus 4、Sonnet 4、Haiku 4 的完整模型元数据。
 */
object AnthropicModels {
    val CLAUDE_OPUS_4 = ModelInfo(
        id = Models.CLAUDE_OPUS_4,
        provider = "anthropic",
        displayName = "Claude Opus 4",
        maxContextTokens = 200_000,
        maxOutputTokens = 32_000,
        supportsTools = true,
        supportsThinking = true,
    )

    val CLAUDE_SONNET_4 = ModelInfo(
        id = Models.CLAUDE_SONNET_4,
        provider = "anthropic",
        displayName = "Claude Sonnet 4",
        maxContextTokens = 200_000,
        maxOutputTokens = 16_000,
        supportsTools = true,
        supportsThinking = true,
    )

    val CLAUDE_HAIKU_4 = ModelInfo(
        id = Models.CLAUDE_HAIKU_4,
        provider = "anthropic",
        displayName = "Claude Haiku 4",
        maxContextTokens = 200_000,
        maxOutputTokens = 8_192,
        supportsTools = true,
        supportsThinking = false,
    )

    val all: List<ModelInfo> = listOf(CLAUDE_OPUS_4, CLAUDE_SONNET_4, CLAUDE_HAIKU_4)
}
