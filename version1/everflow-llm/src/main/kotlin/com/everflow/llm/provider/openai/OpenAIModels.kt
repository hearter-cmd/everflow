package com.everflow.llm.provider.openai

import com.everflow.llm.model.ModelInfo
import com.everflow.llm.model.Models

/**
 * OpenAI 预定义模型信息
 *
 * 包含 GPT-4o、GPT-4o Mini 的完整模型元数据。
 */
object OpenAIModels {
    val GPT_4O = ModelInfo(
        id = Models.GPT_4O,
        provider = "openai",
        displayName = "GPT-4o",
        maxContextTokens = 128_000,
        maxOutputTokens = 16_384,
        supportsTools = true,
    )

    val GPT_4O_MINI = ModelInfo(
        id = Models.GPT_4O_MINI,
        provider = "openai",
        displayName = "GPT-4o Mini",
        maxContextTokens = 128_000,
        maxOutputTokens = 16_384,
        supportsTools = true,
    )

    val all: List<ModelInfo> = listOf(GPT_4O, GPT_4O_MINI)
}
