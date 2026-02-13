package com.everflow.tools.mcp

import com.everflow.tools.api.Tool
import com.everflow.tools.mcp.model.McpTool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ToolResult
import com.everflow.tools.model.ValidationResult
import kotlinx.serialization.json.*

/**
 * MCP 工具桥接器
 *
 * 将 MCP 工具转换为 Everflow Tool 接口，
 * 使 MCP 服务器提供的工具可通过 ToolRegistry 统一管理。
 * 名称格式: {serverName}__{toolName}
 */
class McpToolBridge(
    private val client: McpClient,
    private val mcpTool: McpTool,
) : Tool {

    override val name: String = "${client.serverName}__${mcpTool.name}"

    override val description: String = mcpTool.description

    override val category: ToolCategory = ToolCategory.OTHER

    override val parameters: ToolParameters = ToolParameters()

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        return try {
            val jsonArgs = mapToJsonElement(arguments)
            val mcpResult = client.callTool(mcpTool.name, jsonArgs)
            if (mcpResult.isError) {
                val errorText = mcpResult.content
                    .mapNotNull { it.text }
                    .joinToString("\n")
                    .ifEmpty { "MCP tool execution failed" }
                ToolResult.Error(error = errorText)
            } else {
                val output = mcpResult.content
                    .mapNotNull { it.text }
                    .joinToString("\n")
                ToolResult.Success(output = output)
            }
        } catch (e: Exception) {
            ToolResult.Error(error = "MCP tool call failed: ${e.message}")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult = ValidationResult.Valid

    private fun mapToJsonElement(map: Map<String, Any?>): JsonElement = buildJsonObject {
        for ((key, value) in map) {
            put(key, anyToJsonElement(value))
        }
    }

    private fun anyToJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is String -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Map<*, *> -> buildJsonObject {
            @Suppress("UNCHECKED_CAST")
            for ((k, v) in value as Map<String, Any?>) {
                put(k, anyToJsonElement(v))
            }
        }
        is List<*> -> buildJsonArray {
            for (item in value) {
                add(anyToJsonElement(item))
            }
        }
        is JsonElement -> value
        else -> JsonPrimitive(value.toString())
    }
}
