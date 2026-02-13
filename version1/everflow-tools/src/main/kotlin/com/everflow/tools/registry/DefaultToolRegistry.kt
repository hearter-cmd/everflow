package com.everflow.tools.registry

import com.everflow.tools.api.Tool
import com.everflow.tools.api.ToolRegistry
import com.everflow.tools.model.ToolCategory
import java.util.concurrent.ConcurrentHashMap

/**
 * 默认工具注册表实现
 *
 * 使用 ConcurrentHashMap 保证线程安全。
 * 同名注册覆盖旧工具，get 不存在返回 null。
 */
class DefaultToolRegistry : ToolRegistry {

    private val tools = ConcurrentHashMap<String, Tool>()

    override fun register(tool: Tool) {
        tools[tool.name] = tool
    }

    override fun unregister(name: String) {
        tools.remove(name)
    }

    override fun get(name: String): Tool? = tools[name]

    override fun list(): List<Tool> = tools.values.toList()

    override fun listByCategory(category: ToolCategory): List<Tool> =
        tools.values.filter { it.category == category }
}
