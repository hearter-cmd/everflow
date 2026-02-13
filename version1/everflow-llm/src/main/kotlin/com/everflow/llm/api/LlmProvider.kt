package com.everflow.llm.api

import com.everflow.core.model.Message
import com.everflow.llm.model.*
import kotlinx.coroutines.flow.Flow

/**
 * LLM 提供者接口 — 端口
 *
 * 定义与 LLM 服务交互的核心操作。
 * 框架无关，所有实现通过 PluginManifest 注册。
 */
interface LlmProvider {
    /** 提供者名称（如 "anthropic", "openai"） */
    val name: String

    /** 同步补全 */
    suspend fun complete(request: CompletionRequest): CompletionResponse

    /** 流式补全 */
    fun stream(request: CompletionRequest): Flow<CompletionChunk>

    /** 估算 token 数量 */
    suspend fun countTokens(messages: List<Message>, model: String): Int
}

/**
 * 支持工具调用的 LLM 提供者
 *
 * 扩展 LlmProvider，声明工具调用能力。
 */
interface ToolCallableLlmProvider : LlmProvider {
    /** 工具调用能力描述 */
    val capabilities: ToolCallCapabilities
}
