package com.everflow.agent.executor

import kotlinx.serialization.json.*

/**
 * LLM 响应解析结果 — 密封类
 *
 * 四种变体：纯文本、工具调用、混合（文本+工具调用）、降级（解析失败）。
 */
sealed class ParsedResponse {
    data class Text(val content: String) : ParsedResponse()
    data class ToolCall(
        val toolName: String,
        val arguments: Map<String, Any?>,
        val rawText: String = "",
    ) : ParsedResponse()
    data class Mixed(
        val textParts: List<String>,
        val toolCalls: List<ToolCall>,
    ) : ParsedResponse()
    data class Degraded(val rawText: String, val parseError: String) : ParsedResponse()
}

/**
 * LLM 响应解析器
 *
 * 从 LLM 文本响应中提取结构化内容。
 * 工具调用标记格式: `<tool_call>{"name":"toolName","arguments":{"key":"value"}}</tool_call>`
 *
 * - 纯文本 → ParsedResponse.Text
 * - 单个工具调用（无其他文本）→ ParsedResponse.ToolCall
 * - 文本 + 工具调用混合 → ParsedResponse.Mixed
 * - 解析失败 → ParsedResponse.Degraded（不抛异常）
 */
class ResponseParser {

    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private val TOOL_CALL_PATTERN = Regex("<tool_call>(.*?)</tool_call>", RegexOption.DOT_MATCHES_ALL)
    }

    fun parse(rawResponse: String): ParsedResponse {
        return try {
            doParse(rawResponse)
        } catch (e: Exception) {
            ParsedResponse.Degraded(rawText = rawResponse, parseError = e.message ?: "Unknown parse error")
        }
    }

    private fun doParse(rawResponse: String): ParsedResponse {
        val matches = TOOL_CALL_PATTERN.findAll(rawResponse).toList()

        // 无工具调用标记 → 纯文本
        if (matches.isEmpty()) {
            return ParsedResponse.Text(content = rawResponse)
        }

        // 提取工具调用和文本片段
        val toolCalls = mutableListOf<ParsedResponse.ToolCall>()
        val textParts = mutableListOf<String>()
        var lastEnd = 0

        for (match in matches) {
            // 收集工具调用标记之前的文本
            val textBefore = rawResponse.substring(lastEnd, match.range.first)
            if (textBefore.isNotBlank()) {
                textParts.add(textBefore.trim())
            }
            lastEnd = match.range.last + 1

            // 解析工具调用 JSON
            val jsonContent = match.groupValues[1].trim()
            val toolCall = parseToolCall(jsonContent)
                ?: return ParsedResponse.Degraded(
                    rawText = rawResponse,
                    parseError = "Invalid tool call JSON: $jsonContent",
                )
            toolCalls.add(toolCall)
        }

        // 收集最后一个工具调用标记之后的文本
        val textAfter = rawResponse.substring(lastEnd)
        if (textAfter.isNotBlank()) {
            textParts.add(textAfter.trim())
        }

        // 单个工具调用且无其他文本 → ToolCall
        if (toolCalls.size == 1 && textParts.isEmpty()) {
            return toolCalls.first()
        }

        // 混合内容
        return ParsedResponse.Mixed(textParts = textParts, toolCalls = toolCalls)
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseToolCall(jsonContent: String): ParsedResponse.ToolCall? {
        return try {
            val element = json.parseToJsonElement(jsonContent)
            if (element !is JsonObject) return null

            val name = element["name"]?.jsonPrimitive?.content ?: return null
            val argsElement = element["arguments"]
            val arguments: Map<String, Any?> = if (argsElement is JsonObject) {
                jsonObjectToMap(argsElement)
            } else {
                emptyMap()
            }

            ParsedResponse.ToolCall(toolName = name, arguments = arguments)
        } catch (_: Exception) {
            null
        }
    }

    private fun jsonObjectToMap(obj: JsonObject): Map<String, Any?> {
        return obj.mapValues { (_, value) -> jsonElementToValue(value) }
    }

    private fun jsonElementToValue(element: JsonElement): Any? {
        return when (element) {
            is JsonPrimitive -> {
                when {
                    element.isString -> element.content
                    element.content == "true" -> true
                    element.content == "false" -> false
                    element.content == "null" -> null
                    element.content.contains('.') -> element.content.toDoubleOrNull()
                    else -> element.content.toLongOrNull() ?: element.content
                }
            }
            is JsonArray -> element.map { jsonElementToValue(it) }
            is JsonObject -> jsonObjectToMap(element)
            else -> null
        }
    }
}

/**
 * ParsedResponse 格式化输出器
 *
 * 将 ParsedResponse 格式化为文本字符串。
 * 与 ResponseParser 构成往返一致性。
 */
class ResponseParserPrinter {

    private val json = Json { prettyPrint = false }

    fun print(response: ParsedResponse): String {
        return when (response) {
            is ParsedResponse.Text -> response.content
            is ParsedResponse.ToolCall -> formatToolCall(response)
            is ParsedResponse.Mixed -> formatMixed(response)
            is ParsedResponse.Degraded -> response.rawText
        }
    }

    private fun formatToolCall(toolCall: ParsedResponse.ToolCall): String {
        val jsonObj = buildJsonObject {
            put("name", toolCall.toolName)
            put("arguments", mapToJsonObject(toolCall.arguments))
        }
        return "<tool_call>${json.encodeToString(JsonElement.serializer(), jsonObj)}</tool_call>"
    }

    private fun formatMixed(mixed: ParsedResponse.Mixed): String {
        val parts = mutableListOf<String>()
        var textIndex = 0
        var toolIndex = 0

        // Interleave: text parts come first, then tool calls, alternating
        // The original parse order is: text before first tool, tool, text before second tool, tool, ...
        // So we reconstruct: textPart[0] toolCall[0] textPart[1] toolCall[1] ... remaining texts
        while (textIndex < mixed.textParts.size || toolIndex < mixed.toolCalls.size) {
            if (textIndex < mixed.textParts.size && textIndex <= toolIndex) {
                parts.add(mixed.textParts[textIndex])
                textIndex++
            }
            if (toolIndex < mixed.toolCalls.size) {
                parts.add(formatToolCall(mixed.toolCalls[toolIndex]))
                toolIndex++
            }
            // If we still have text parts remaining after all tool calls
            if (toolIndex >= mixed.toolCalls.size && textIndex < mixed.textParts.size) {
                parts.add(mixed.textParts[textIndex])
                textIndex++
            }
        }

        return parts.joinToString("\n")
    }

    private fun mapToJsonObject(map: Map<String, Any?>): JsonObject {
        return buildJsonObject {
            for ((key, value) in map) {
                put(key, valueToJsonElement(value))
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun valueToJsonElement(value: Any?): JsonElement {
        return when (value) {
            null -> JsonNull
            is String -> JsonPrimitive(value)
            is Boolean -> JsonPrimitive(value)
            is Int -> JsonPrimitive(value)
            is Long -> JsonPrimitive(value)
            is Double -> JsonPrimitive(value)
            is Float -> JsonPrimitive(value)
            is Map<*, *> -> mapToJsonObject(value as Map<String, Any?>)
            is List<*> -> buildJsonArray {
                for (item in value) {
                    add(valueToJsonElement(item))
                }
            }
            else -> JsonPrimitive(value.toString())
        }
    }
}
