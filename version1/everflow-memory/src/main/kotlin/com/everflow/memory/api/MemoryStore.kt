package com.everflow.memory.api

import com.everflow.memory.model.MemoryEntry
import com.everflow.memory.model.MemoryType
import com.everflow.memory.model.SearchResult

/**
 * 记忆存储接口 — 端口
 */
interface MemoryStore {
    suspend fun save(entry: MemoryEntry): String
    suspend fun get(id: String): MemoryEntry?
    suspend fun search(query: String, type: MemoryType? = null, limit: Int = 10): List<SearchResult>
    suspend fun list(type: MemoryType? = null, limit: Int = 50, offset: Int = 0): List<MemoryEntry>
    suspend fun delete(id: String): Boolean
    suspend fun update(id: String, content: String): Boolean
    suspend fun cleanup(olderThan: Long): Int
}
