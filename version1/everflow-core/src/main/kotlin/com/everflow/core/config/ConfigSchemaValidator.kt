package com.everflow.core.config

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion

/**
 * JSON Schema 配置校验器
 *
 * 使用 networknt json-schema-validator 库对配置 JSON 做运行时校验。
 * 返回结构化的校验结果，包含 JSON 路径和错误描述。
 */
object ConfigSchemaValidator {

    private val objectMapper = ObjectMapper()

    /**
     * 校验配置 JSON 是否符合给定的 JSON Schema
     *
     * @param configJson 待校验的配置 JSON 字符串
     * @param schemaJson JSON Schema 字符串
     * @return 校验结果
     */
    fun validate(configJson: String, schemaJson: String): SchemaValidationResult {
        val schemaNode: JsonNode = objectMapper.readTree(schemaJson)
        val configNode: JsonNode = objectMapper.readTree(configJson)

        val factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7)
        val schema = factory.getSchema(schemaNode)
        val errors = schema.validate(configNode)

        return if (errors.isEmpty()) {
            SchemaValidationResult.Valid
        } else {
            SchemaValidationResult.Invalid(
                errors.map { error ->
                    SchemaValidationError(
                        path = error.instanceLocation?.toString() ?: "$",
                        message = error.message,
                        keyword = error.type ?: "unknown",
                    )
                }
            )
        }
    }
}

/**
 * Schema 校验结果 — 密封接口
 */
sealed interface SchemaValidationResult {
    /** 校验通过 */
    data object Valid : SchemaValidationResult

    /** 校验失败，包含错误列表 */
    data class Invalid(val errors: List<SchemaValidationError>) : SchemaValidationResult
}

/**
 * Schema 校验错误
 */
data class SchemaValidationError(
    val path: String,
    val message: String,
    val keyword: String,
)
