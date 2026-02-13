package com.everflow.tools.model

import com.everflow.llm.model.JsonSchema
import com.everflow.llm.model.PropertySchema
import com.everflow.llm.model.ToolDefinition

/**
 * 工具参数定义 — 值对象
 *
 * 以类型安全的方式描述工具的参数 schema。
 */
data class ToolParameters(
    val properties: Map<String, ParameterDef> = emptyMap(),
    val required: List<String> = emptyList(),
) {
    /** 转换为 JsonSchema */
    fun toJsonSchema(): JsonSchema = JsonSchema(
        type = "object",
        properties = properties.mapValues { (_, def) -> def.toPropertySchema() },
        required = required,
    )

    /** 转换为 ToolDefinition */
    fun toToolDefinition(name: String, description: String): ToolDefinition =
        ToolDefinition(name = name, description = description, parameters = toJsonSchema())
}

/**
 * 参数定义 — 值对象
 */
data class ParameterDef(
    val type: String,
    val description: String,
    val enum: List<String>? = null,
    val items: ParameterDef? = null,
    val default: String? = null,
) {
    internal fun toPropertySchema(): PropertySchema = PropertySchema(
        type = type,
        description = description,
        enum = enum,
        items = items?.toPropertySchema(),
        default = default,
    )
}

/**
 * ToolParameters DSL 构建器
 */
@DslMarker
annotation class ToolParametersDsl

@ToolParametersDsl
class ToolParametersBuilder {
    private val props = mutableMapOf<String, ParameterDef>()
    private val requiredList = mutableListOf<String>()

    fun string(name: String, description: String, block: ParameterBuilder.() -> Unit = {}) =
        addParam(name, "string", description, block)

    fun integer(name: String, description: String, block: ParameterBuilder.() -> Unit = {}) =
        addParam(name, "integer", description, block)

    fun boolean(name: String, description: String, block: ParameterBuilder.() -> Unit = {}) =
        addParam(name, "boolean", description, block)

    fun number(name: String, description: String, block: ParameterBuilder.() -> Unit = {}) =
        addParam(name, "number", description, block)

    fun array(name: String, description: String, block: ParameterBuilder.() -> Unit = {}) =
        addParam(name, "array", description, block)

    fun obj(name: String, description: String, block: ParameterBuilder.() -> Unit = {}) =
        addParam(name, "object", description, block)

    private fun addParam(name: String, type: String, description: String, block: ParameterBuilder.() -> Unit) {
        val builder = ParameterBuilder(type, description).apply(block)
        props[name] = builder.build()
        if (builder.isRequired) requiredList.add(name)
    }

    fun build(): ToolParameters = ToolParameters(
        properties = props.toMap(),
        required = requiredList.toList(),
    )
}

@ToolParametersDsl
class ParameterBuilder(
    private val type: String,
    private val description: String,
) {
    internal var isRequired: Boolean = false
    private var enumValues: List<String>? = null
    private var itemsDef: ParameterDef? = null
    private var defaultValue: String? = null

    fun required() { isRequired = true }
    fun enum(vararg values: String) { enumValues = values.toList() }
    fun items(type: String) { itemsDef = ParameterDef(type = type, description = "") }
    fun default(value: String) { defaultValue = value }

    internal fun build(): ParameterDef = ParameterDef(
        type = type,
        description = description,
        enum = enumValues,
        items = itemsDef,
        default = defaultValue,
    )
}

/** 顶层 DSL 函数 */
fun toolParameters(block: ToolParametersBuilder.() -> Unit): ToolParameters =
    ToolParametersBuilder().apply(block).build()
