package com.everflow.tools.mcp

import com.everflow.core.api.AbstractLifecycle
import com.everflow.tools.api.ToolRegistry
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * MCP 服务管理器
 *
 * 实现 AbstractLifecycle，管理多个 MCP 服务器连接的生命周期。
 * start 时连接所有配置的服务器并同步工具到 ToolRegistry。
 * 支持 addServer/removeServer 动态管理。
 */
class McpManager(
    private val toolRegistry: ToolRegistry,
    private val initialServers: List<McpClient> = emptyList(),
) : AbstractLifecycle() {

    private val logger = LoggerFactory.getLogger(McpManager::class.java)
    private val clients = ConcurrentHashMap<String, McpClient>()

    override suspend fun doStart() {
        for (client in initialServers) {
            connectAndSync(client)
        }
        logger.info("McpManager started with {} server(s)", clients.size)
    }

    override suspend fun doStop() {
        val serverNames = clients.keys.toList()
        for (name in serverNames) {
            removeServer(name)
        }
        logger.info("McpManager stopped")
    }

    /**
     * 动态添加 MCP 服务器
     *
     * 连接服务器并将其工具同步到 ToolRegistry。
     */
    suspend fun addServer(client: McpClient) {
        connectAndSync(client)
    }

    /**
     * 动态移除 MCP 服务器
     *
     * 关闭连接并从 ToolRegistry 注销该服务器的所有工具。
     */
    suspend fun removeServer(serverName: String) {
        val client = clients.remove(serverName) ?: return
        try {
            // 注销该服务器的所有工具
            val tools = toolRegistry.list().filter { it.name.startsWith("${serverName}__") }
            for (tool in tools) {
                toolRegistry.unregister(tool.name)
            }
            client.close()
            logger.info("Removed MCP server '{}'", serverName)
        } catch (e: Exception) {
            logger.error("Error removing MCP server '{}': {}", serverName, e.message)
        }
    }

    /** 获取所有已连接的客户端 */
    fun getClients(): Map<String, McpClient> = clients.toMap()

    /** 按名称获取客户端 */
    fun getClient(serverName: String): McpClient? = clients[serverName]

    private suspend fun connectAndSync(client: McpClient) {
        try {
            client.initialize()
            clients[client.serverName] = client

            val tools = client.listTools()
            for (mcpTool in tools) {
                val bridge = McpToolBridge(client, mcpTool)
                toolRegistry.register(bridge)
            }
            logger.info(
                "Connected MCP server '{}' with {} tool(s)",
                client.serverName,
                tools.size,
            )
        } catch (e: Exception) {
            logger.error("Failed to connect MCP server '{}': {}", client.serverName, e.message)
            throw e
        }
    }
}
