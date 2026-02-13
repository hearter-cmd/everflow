package com.everflow.tools.api

import com.everflow.tools.model.ToolResult

/**
 * 工具执行器接口 — 端口
 *
 * 执行工具并检查策略。
 */
interface ToolExecutor {
    /**
     * 执行指定工具
     *
     * @param toolName 工具名称
     * @param arguments 工具参数
     * @param agentId 调用方 Agent ID
     * @return 执行结果
     */
    suspend fun execute(
        toolName: String,
        arguments: Map<String, Any?>,
        agentId: String,
    ): ToolResult
}
