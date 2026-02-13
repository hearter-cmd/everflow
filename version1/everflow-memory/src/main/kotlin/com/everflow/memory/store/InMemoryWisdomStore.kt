package com.everflow.memory.store

import com.everflow.core.util.IdGenerator
import com.everflow.memory.api.WisdomStore
import com.everflow.memory.model.WisdomCategory
import com.everflow.memory.model.WisdomEntry
import java.util.concurrent.ConcurrentHashMap

/**
 * 内存智慧存储实现
 *
 * 使用 ConcurrentHashMap 存储，支持关键词搜索和分类过滤。
 */
class InMemoryWisdomStore : WisdomStore {

    private val entries = ConcurrentHashMap<String, WisdomEntry>()

    override suspend fun save(entry: WisdomEntry): String {
        val id = entry.id.ifBlank { IdGenerator.withPrefix("wis") }
        entries[id] = entry.copy(id = id)
        return id
    }

    override suspend fun get(id: String): WisdomEntry? = entries[id]

    override suspend fun search(query: String, category: WisdomCategory?, limit: Int): List<WisdomEntry> =
        entries.values
            .filter { (category == null || it.category == category) && it.content.contains(query, ignoreCase = true) }
            .sortedByDescending { it.confidence }
            .take(limit)

    override suspend fun list(category: WisdomCategory?, limit: Int): List<WisdomEntry> =
        entries.values
            .filter { category == null || it.category == category }
            .sortedByDescending { it.createdAt }
            .take(limit)
}
