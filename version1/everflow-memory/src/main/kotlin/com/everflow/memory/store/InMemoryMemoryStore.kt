package com.everflow.memory.store

import com.everflow.core.util.IdGenerator
import com.everflow.memory.api.MemoryStore
import com.everflow.memory.model.MemoryEntry
import com.everflow.memory.model.MemoryType
import com.everflow.memory.model.SearchResult
import java.util.concurrent.ConcurrentHashMap

/**
 * 内存记忆存储实现
 *
 * 使用 ConcurrentHashMap 存储，搜索使用简单的内容包含匹配。
 */
class InMemoryMemoryStore : MemoryStore {

    private val entries = ConcurrentHashMap<String, MemoryEntry>()

    override suspend fun save(entry: MemoryEntry): String {
        val id = entry.id.ifBlank { IdGenerator.withPrefix("mem") }
        val saved = entry.copy(id = id)
        entries[id] = saved
        return id
    }

    override suspend fun get(id: String): MemoryEntry? = entries[id]

    override suspend fun search(query: String, type: MemoryType?, limit: Int): List<SearchResult> {
        return entries.values
            .filter { entry ->
                (type == null || entry.type == type) && entry.content.contains(query, ignoreCase = true)
            }
            .map { entry ->
                val score = calculateScore(entry.content, query)
                SearchResult(entry = entry, score = score)
            }
            .sortedByDescending { it.score }
            .take(limit)
    }

    override suspend fun list(type: MemoryType?, limit: Int, offset: Int): List<MemoryEntry> {
        return entries.values
            .filter { type == null || it.type == type }
            .sortedByDescending { it.updatedAt }
            .drop(offset)
            .take(limit)
    }

    override suspend fun delete(id: String): Boolean = entries.remove(id) != null

    override suspend fun update(id: String, content: String): Boolean {
        val existing = entries[id] ?: return false
        entries[id] = existing.copy(content = content, updatedAt = System.currentTimeMillis())
        return true
    }

    override suspend fun cleanup(olderThan: Long): Int {
        val toRemove = entries.values.filter { it.updatedAt < olderThan }.map { it.id }
        toRemove.forEach { entries.remove(it) }
        return toRemove.size
    }

    /**
     * 简单的匹配度计算：基于查询词在内容中出现的频率
     */
    private fun calculateScore(content: String, query: String): Double {
        if (query.isBlank()) return 0.0
        val lowerContent = content.lowercase()
        val lowerQuery = query.lowercase()
        val count = lowerContent.windowed(lowerQuery.length) { it.toString() }
            .count { it == lowerQuery }
        return count.toDouble() / maxOf(lowerContent.length.toDouble(), 1.0)
    }
}
