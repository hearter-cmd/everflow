package com.everflow.memory.store

import com.everflow.core.util.IdGenerator
import com.everflow.memory.api.WisdomStore
import com.everflow.memory.model.WisdomCategory
import com.everflow.memory.model.WisdomEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Paths

/**
 * 文件智慧存储实现
 *
 * 将智慧条目以 JSON 格式持久化到 wisdom.json 文件。
 * 启动时从 wisdom.json 加载已有条目到内存缓存。
 */
class FileWisdomStore(private val basePath: String) : WisdomStore {

    private val logger = LoggerFactory.getLogger(FileWisdomStore::class.java)
    private val cache = mutableListOf<WisdomEntry>()
    private val wisdomFile = Paths.get(basePath, "wisdom.json")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    init {
        Files.createDirectories(Paths.get(basePath))
        loadFromFile()
    }

    override suspend fun save(entry: WisdomEntry): String {
        val id = entry.id.ifBlank { IdGenerator.withPrefix("wis") }
        val saved = entry.copy(id = id)
        cache.add(saved)
        persistToFile()
        return id
    }

    override suspend fun get(id: String): WisdomEntry? = cache.find { it.id == id }

    override suspend fun search(query: String, category: WisdomCategory?, limit: Int): List<WisdomEntry> =
        cache
            .filter { (category == null || it.category == category) && it.content.contains(query, ignoreCase = true) }
            .sortedByDescending { it.confidence }
            .take(limit)

    override suspend fun list(category: WisdomCategory?, limit: Int): List<WisdomEntry> =
        cache
            .filter { category == null || it.category == category }
            .sortedByDescending { it.createdAt }
            .take(limit)

    private fun loadFromFile() {
        if (!Files.exists(wisdomFile)) return
        try {
            val content = Files.readString(wisdomFile)
            val entries = json.decodeFromString<List<WisdomEntry>>(content)
            cache.addAll(entries)
        } catch (e: Exception) {
            logger.error("Failed to load wisdom.json", e)
        }
    }

    private fun persistToFile() {
        try {
            Files.writeString(wisdomFile, json.encodeToString(cache.toList()))
        } catch (e: Exception) {
            logger.error("Failed to persist wisdom.json", e)
        }
    }
}
