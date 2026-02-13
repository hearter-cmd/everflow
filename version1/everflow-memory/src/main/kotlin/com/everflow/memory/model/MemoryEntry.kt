package com.everflow.memory.model

import kotlinx.serialization.Serializable

/**
 * 记忆条目 — 值对象
 */
@Serializable
data class MemoryEntry(
    val id: String = "",
    val type: MemoryType,
    val content: String,
    val metadata: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val tags: List<String> = emptyList(),
)

/**
 * 记忆类型枚举
 */
@Serializable
enum class MemoryType {
    CONVERSATION, TASK_RESULT, CODE_CONTEXT, USER_PREFERENCE, SYSTEM,
}

/**
 * 搜索结果 — 值对象
 */
data class SearchResult(
    val entry: MemoryEntry,
    val score: Double,
    val highlights: List<String> = emptyList(),
)
