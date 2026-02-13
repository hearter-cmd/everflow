package com.everflow.skill.mcp

import com.everflow.skill.model.McpServerRef
import com.everflow.tools.api.Tool
import com.everflow.tools.mcp.McpClient
import com.everflow.tools.mcp.McpToolBridge
import java.util.concurrent.ConcurrentHashMap

/**
 * 技能 MCP 服务器桥接
 *
 * 管理技能内嵌 MCP 服务器的生命周期（启动/停止），
 * 并将 MCP 工具同步到 ToolRegistry。
 */
class SkillMcpBridge(
    private val mcpClientFactory: (McpServerRef) -> McpClient,
) {
    private val activeServers = ConcurrentHashMap<String, McpClient>()

    /**
     * 启动指定名称的 MCP 服务器并返回其提供的工具列表
     *
     * @param name 服务器标识名称
     * @param ref MCP 服务器引用配置
     * @return 该服务器提供的工具列表（已桥接为 Everflow Tool）
     */
    suspend fun startServer(name: String, ref: McpServerRef): List<Tool> {
        val client = mcpClientFactory(ref)
        client.initialize()
        activeServers[name] = client
        val mcpTools = client.listTools()
        return mcpTools.map { McpToolBridge(client, it) }
    }

    /**
     * 停止指定名称的 MCP 服务器
     *
     * @param name 服务器标识名称
     */
    suspend fun stopServer(name: String) {
        activeServers.remove(name)?.close()
    }

    /** 获取当前所有活跃的 MCP 服务器 */
    fun getActiveServers(): Map<String, McpClient> = activeServers.toMap()
}
