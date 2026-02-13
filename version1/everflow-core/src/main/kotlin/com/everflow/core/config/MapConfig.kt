package com.everflow.core.config

/**
 * 基于 Map 的配置实现
 *
 * 将扁平或嵌套的 Map 适配为 Config 接口。
 * 支持点号分隔的层次化键路径。
 */
class MapConfig(
    private val data: Map<String, Any?>,
) : Config {

    override fun getString(key: String): String? = resolve(key)?.toString()

    override fun getInt(key: String): Int? = when (val v = resolve(key)) {
        is Int -> v
        is Long -> v.toInt()
        is Number -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }

    override fun getLong(key: String): Long? = when (val v = resolve(key)) {
        is Long -> v
        is Int -> v.toLong()
        is Number -> v.toLong()
        is String -> v.toLongOrNull()
        else -> null
    }

    override fun getDouble(key: String): Double? = when (val v = resolve(key)) {
        is Double -> v
        is Float -> v.toDouble()
        is Number -> v.toDouble()
        is String -> v.toDoubleOrNull()
        else -> null
    }

    override fun getBoolean(key: String): Boolean? = when (val v = resolve(key)) {
        is Boolean -> v
        is String -> v.toBooleanStrictOrNull()
        else -> null
    }

    @Suppress("UNCHECKED_CAST")
    override fun getConfig(key: String): Config? {
        val value = resolve(key) ?: return null
        return when (value) {
            is Map<*, *> -> MapConfig(value as Map<String, Any?>)
            else -> null
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun getStringList(key: String): List<String> {
        val value = resolve(key) ?: return emptyList()
        return when (value) {
            is List<*> -> value.map { it.toString() }
            else -> emptyList()
        }
    }

    override fun hasPath(key: String): Boolean = resolve(key) != null

    override fun keys(): Set<String> = data.keys

    override fun toMap(): Map<String, Any?> = data.toMap()

    /**
     * 解析层次化键路径
     * 例: "llm.providers.anthropic" → data["llm"]["providers"]["anthropic"]
     */
    @Suppress("UNCHECKED_CAST")
    private fun resolve(key: String): Any? {
        // 尝试直接查找
        data[key]?.let { return it }

        // 尝试层次化路径
        val parts = key.split(".")
        var current: Any? = data
        for (part in parts) {
            current = when (current) {
                is Map<*, *> -> current[part]
                else -> return null
            }
        }
        return current
    }
}

/**
 * 合并多个配置的配置实现
 *
 * 按优先级从高到低查询，第一个命中的值被返回。
 * 用于实现配置层叠（环境变量 > 配置文件 > 默认值）。
 *
 * 设计模式：责任链模式（Chain of Responsibility）
 */
class MergedConfig(
    private val configs: List<Config>,
) : Config {

    override fun getString(key: String): String? =
        configs.firstNotNullOfOrNull { it.getString(key) }

    override fun getInt(key: String): Int? =
        configs.firstNotNullOfOrNull { it.getInt(key) }

    override fun getLong(key: String): Long? =
        configs.firstNotNullOfOrNull { it.getLong(key) }

    override fun getDouble(key: String): Double? =
        configs.firstNotNullOfOrNull { it.getDouble(key) }

    override fun getBoolean(key: String): Boolean? =
        configs.firstNotNullOfOrNull { it.getBoolean(key) }

    override fun getConfig(key: String): Config? =
        configs.firstNotNullOfOrNull { it.getConfig(key) }

    override fun getStringList(key: String): List<String> =
        configs.firstOrNull { it.hasPath(key) }?.getStringList(key) ?: emptyList()

    override fun hasPath(key: String): Boolean =
        configs.any { it.hasPath(key) }

    override fun keys(): Set<String> =
        configs.flatMap { it.keys() }.toSet()

    override fun toMap(): Map<String, Any?> {
        val result = mutableMapOf<String, Any?>()
        configs.asReversed().forEach { result.putAll(it.toMap()) }
        return result
    }
}
