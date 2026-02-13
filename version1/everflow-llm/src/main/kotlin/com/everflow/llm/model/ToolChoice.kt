package com.everflow.llm.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 工具选择策略 — 密封接口
 *
 * 控制 LLM 如何选择是否调用工具。
 * 使用多态序列化支持 JSON round-trip。
 */
@Serializable
sealed interface ToolChoice {
    /** 由模型自动决定是否调用工具 */
    @Serializable
    @SerialName("auto")
    data object Auto : ToolChoice

    /** 禁止调用任何工具 */
    @Serializable
    @SerialName("none")
    data object None : ToolChoice

    /** 强制模型必须调用工具 */
    @Serializable
    @SerialName("required")
    data object Required : ToolChoice

    /** 强制调用指定名称的工具 */
    @Serializable
    @SerialName("specific")
    data class Specific(val toolName: String) : ToolChoice
}
