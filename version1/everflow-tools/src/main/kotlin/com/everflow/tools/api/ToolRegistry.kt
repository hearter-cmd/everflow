package com.everflow.tools.api

import com.everflow.tools.model.ToolCategory

/**
 * 工具注册表接口 — 端口
 *
 * 管理工具的注册与查找。
 */
interface ToolRegistry {
    /** 注册工具（同名覆盖） */
    fun register(tool: Tool)

    /** 注销工具 */
    fun unregister(name: String)

    /** 按名称获取工具，不存在返回 null */
    fun get(name: String): Tool?

    /** 列出所有已注册工具 */
    fun list(): List<Tool>

    /** 按分类列出工具 */
    fun listByCategory(category: ToolCategory): List<Tool>
}
