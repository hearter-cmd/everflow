package com.everflow.memory.model

/**
 * 文档检索结果 — 值对象
 */
data class RetrievalResult(
    val content: String,
    val source: String,
    val score: Double,
    val metadata: Map<String, String> = emptyMap(),
)

/**
 * 索引状态 — 值对象
 */
data class IndexStatus(
    val indexed: Boolean,
    val documentCount: Int,
    val lastUpdated: Long? = null,
)
