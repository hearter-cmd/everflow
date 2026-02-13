package com.everflow.core.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * JSON 工具类
 *
 * 基于 kotlinx.serialization 提供统一的 JSON 配置和便捷操作。
 * 单例模式，确保全局一致的序列化行为。
 */
object JsonUtils {

    /** 默认 JSON 配置：宽松模式，适用于外部数据解析 */
    val lenient: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        prettyPrint = false
        coerceInputValues = true
    }

    /** 严格 JSON 配置：用于内部序列化 */
    val strict: Json = Json {
        ignoreUnknownKeys = false
        isLenient = false
        encodeDefaults = true
        prettyPrint = false
    }

    /** 美化输出 JSON 配置：用于调试和日志 */
    val pretty: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    /** 解析 JSON 字符串为 JsonElement */
    fun parseToElement(jsonString: String): JsonElement =
        lenient.parseToJsonElement(jsonString)

    /** 解析 JSON 字符串为 JsonObject */
    fun parseToObject(jsonString: String): JsonObject =
        lenient.parseToJsonElement(jsonString).jsonObject

    /** 将对象序列化为美化的 JSON 字符串 */
    inline fun <reified T> toPrettyJson(value: T): String =
        pretty.encodeToString(kotlinx.serialization.serializer<T>(), value)

    /** 将对象序列化为紧凑的 JSON 字符串 */
    inline fun <reified T> toJson(value: T): String =
        lenient.encodeToString(kotlinx.serialization.serializer<T>(), value)

    /** 从 JSON 字符串反序列化 */
    inline fun <reified T> fromJson(jsonString: String): T =
        lenient.decodeFromString<T>(jsonString)
}
