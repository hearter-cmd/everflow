package com.everflow.core.model

import kotlinx.serialization.Serializable

/**
 * 实体标识 — 值对象
 *
 * 对应 protocols/core/common.proto 中的 EntityId。
 * 采用 「前缀 + UUID」 的形式，具有自描述性。
 *
 * 例: agent_a1b2c3d4, task_e5f6g7h8, session_i9j0k1l2
 */
@Serializable
data class EntityId(
    val value: String,
    val prefix: String = "",
) {
    init {
        require(value.isNotBlank()) { "Entity ID value must not be blank" }
    }

    override fun toString(): String = value

    companion object {
        /** 从带前缀的 ID 字符串解析 */
        fun parse(idString: String): EntityId {
            val parts = idString.split("_", limit = 2)
            return if (parts.size == 2) {
                EntityId(value = idString, prefix = parts[0])
            } else {
                EntityId(value = idString)
            }
        }
    }
}

/**
 * 元数据 — 值对象
 *
 * 对应 protocols/core/common.proto 中的 Metadata。
 * 提供类型安全的键值对存储，不可变。
 */
@Serializable
data class Metadata(
    val entries: Map<String, String> = emptyMap(),
) {
    operator fun get(key: String): String? = entries[key]

    fun with(key: String, value: String): Metadata =
        copy(entries = entries + (key to value))

    fun with(vararg pairs: Pair<String, String>): Metadata =
        copy(entries = entries + pairs)

    fun merge(other: Metadata): Metadata =
        copy(entries = entries + other.entries)

    val isEmpty: Boolean get() = entries.isEmpty()
    val isNotEmpty: Boolean get() = entries.isNotEmpty()

    companion object {
        val EMPTY = Metadata()
    }
}
