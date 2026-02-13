package com.everflow.tools.mcp

import com.everflow.tools.mcp.model.McpInitResult
import com.everflow.tools.mcp.model.McpTool
import com.everflow.tools.mcp.model.McpToolResult
import kotlinx.serialization.json.JsonElement

/**
 * MCP 客户端接口 — 端口
 *
 * 定义与 MCP 服务器通信的方法。
 * 支持 JSON-RPC 2.0 协议的 initialize、listTools、callTool 操作。
 */
interface McpClient {

    /** 服务器名称标识 */
    val serverName: String

    /** 是否已连接 */
    val isConnected: Boolean

    /** 初始化连接，完成 JSON-RPC 握手 */
    suspend fun initialize(): McpInitResult

    /** 列出服务器提供的所有工具 */
    suspend fun listTools(): List<McpTool>

    /** 调用指定工具 */
    suspend fun callTool(name: String, arguments: JsonElement): McpToolResult

    /** 关闭连接，释放资源 */
    suspend fun close()
}
