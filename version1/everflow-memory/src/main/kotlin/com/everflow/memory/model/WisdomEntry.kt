package com.everflow.memory.model

import kotlinx.serialization.Serializable

/**
 * 智慧条目 — 值对象
 *
 * 从任务中提取的经验教训。
 */
@Serializable
data class WisdomEntry(
    val id: String = "",
    val category: WisdomCategory,
    val content: String,
    val source: String,
    val confidence: Double,
    val createdAt: Long = System.currentTimeMillis(),
    val tags: List<String> = emptyList(),
) {
    init {
        require(confidence in 0.0..1.0) { "confidence must be in [0.0, 1.0]" }
    }
}

/**
 * 智慧分类枚举
 */
@Serializable
enum class WisdomCategory {
    CODING_PATTERN, ERROR_SOLUTION, BEST_PRACTICE, PROJECT_CONVENTION, TOOL_USAGE,
}
