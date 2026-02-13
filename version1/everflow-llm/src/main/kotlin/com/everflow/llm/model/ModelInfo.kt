package com.everflow.llm.model

import kotlinx.serialization.Serializable

/**
 * 模型信息 — 值对象
 *
 * 描述一个 LLM 模型的元数据和能力。
 */
@Serializable
data class ModelInfo(
    val id: String,
    val provider: String,
    val displayName: String,
    val maxContextTokens: Int,
    val maxOutputTokens: Int,
    val supportsTools: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsThinking: Boolean = false,
)

/**
 * 工具调用能力 — 值对象
 *
 * 描述 LLM 提供者的工具调用能力边界。
 */
@Serializable
data class ToolCallCapabilities(
    val supportsParallelCalls: Boolean = false,
    val maxToolsPerRequest: Int = 64,
    val supportedToolTypes: Set<String> = emptySet(),
)
