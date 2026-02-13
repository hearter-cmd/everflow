package com.everflow.llm.model

import kotlinx.serialization.Serializable

/**
 * 工具定义 — 值对象
 *
 * 描述一个可供 LLM 调用的工具，包含名称、描述和 JSON Schema 参数定义。
 */
@Serializable
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonSchema,
) {
    init {
        require(name.isNotBlank()) { "Tool name must not be blank" }
    }
}

/**
 * JSON Schema — 值对象
 *
 * 工具参数的 JSON Schema 描述。
 */
@Serializable
data class JsonSchema(
    val type: String = "object",
    val properties: Map<String, PropertySchema> = emptyMap(),
    val required: List<String> = emptyList(),
    val description: String? = null,
)

/**
 * 属性 Schema — 值对象
 *
 * JSON Schema 中单个属性的描述。
 */
@Serializable
data class PropertySchema(
    val type: String,
    val description: String? = null,
    val enum: List<String>? = null,
    val items: PropertySchema? = null,
    val default: String? = null,
)
