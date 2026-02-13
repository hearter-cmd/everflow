package com.everflow.memory.api

import com.everflow.memory.model.IndexStatus
import com.everflow.memory.model.RetrievalResult

/**
 * 文档检索器接口 — 端口
 */
interface DocumentRetriever {
    suspend fun retrieve(query: String, limit: Int = 10): List<RetrievalResult>
    suspend fun getStatus(): IndexStatus
}
