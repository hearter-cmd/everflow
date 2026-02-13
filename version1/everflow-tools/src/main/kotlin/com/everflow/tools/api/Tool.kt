package com.everflow.tools.api

import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ToolResult
import com.everflow.tools.model.ValidationResult

/**
 * 工具接口 — 端口
 *
 * 所有工具的统一抽象。工具是 Agent 与外部世界交互的桥梁。
 */
interface Tool {
    /** 工具名称（唯一标识） */
    val name: String

    /** 工具描述 */
    val description: String

    /** 工具分类 */
    val category: ToolCategory

    /** 参数定义 */
    val parameters: ToolParameters

    /** 执行工具 */
    suspend fun execute(arguments: Map<String, Any?>): ToolResult

    /** 验证参数 */
    fun validate(arguments: Map<String, Any?>): ValidationResult
}
