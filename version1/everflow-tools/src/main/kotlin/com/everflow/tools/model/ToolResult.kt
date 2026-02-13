package com.everflow.tools.model

import kotlinx.serialization.Serializable

/**
 * 工具执行结果 — 密封接口
 *
 * 表示工具执行的三种可能结果。
 */
@Serializable
sealed interface ToolResult {
    /** 执行成功 */
    @Serializable
    data class Success(
        val output: String,
        val metadata: Map<String, String> = emptyMap(),
    ) : ToolResult

    /** 执行失败 */
    @Serializable
    data class Error(
        val error: String,
        val code: String? = null,
    ) : ToolResult

    /** 需要审批 */
    @Serializable
    data class NeedsApproval(
        val reason: String,
        val tool: String,
    ) : ToolResult
}
