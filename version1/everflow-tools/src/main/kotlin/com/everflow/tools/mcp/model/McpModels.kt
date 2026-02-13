package com.everflow.tools.mcp.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * MCP JSON-RPC 请求
 */
@Serializable
data class McpRequest(
    val jsonrpc: String = "2.0",
    val id: String,
    val method: String,
    val params: JsonElement? = null,
)

/**
 * MCP JSON-RPC 响应
 */
@Serializable
data class McpResponse(
    val jsonrpc: String = "2.0",
    val id: String? = null,
    val result: JsonElement? = null,
    val error: McpError? = null,
)

/**
 * MCP JSON-RPC 错误
 */
@Serializable
data class McpError(
    val code: Int,
    val message: String,
    val data: JsonElement? = null,
)

/**
 * MCP 工具定义
 */
@Serializable
data class McpTool(
    val name: String,
    val description: String = "",
    val inputSchema: JsonElement,
)

/**
 * MCP 工具调用结果
 */
@Serializable
data class McpToolResult(
    val content: List<McpContent> = emptyList(),
    val isError: Boolean = false,
)

/**
 * MCP 内容块
 */
@Serializable
data class McpContent(
    val type: String,
    val text: String? = null,
)

/**
 * MCP 初始化结果
 */
data class McpInitResult(
    val protocolVersion: String,
    val serverName: String,
    val serverVersion: String,
)
