package com.everflow.memory.store

import com.everflow.core.util.IdGenerator
import com.everflow.memory.api.MemoryStore
import com.everflow.memory.model.MemoryEntry
import com.everflow.memory.model.MemoryType
import com.everflow.memory.model.SearchResult
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 文件记忆存储实现
 *
 * 按日期路径组织 Markdown 文件，元数据以 JSON 格式存储在 .metadata/ 子目录。
 * 日期路径格式: {basePath}/yyyy/MM/dd/entries.md
 * 元数据格式: {basePath}/.metadata/{id}.json
 */
class FileMemoryStore(private val basePath: String) : MemoryStore {

    private val logger = LoggerFactory.getLogger(FileMemoryStore::class.java)
    private val metadataDir: Path = Paths.get(basePath, ".metadata")
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")

    init {
        Files.createDirectories(metadataDir)
    }

    override suspend fun save(entry: MemoryEntry): String {
        val id = entry.id.ifBlank { IdGenerator.withPrefix("mem") }
        val saved = entry.copy(id = id)

        // 写入日期目录 Markdown 文件
        val datePath = datePathFor(saved.createdAt)
        val entriesFile = datePath.resolve("entries.md")
        Files.createDirectories(datePath)
        val mdContent = "## ${saved.type} — $id\n\n${saved.content}\n\n---\n\n"
        Files.writeString(entriesFile, mdContent, StandardOpenOption.CREATE, StandardOpenOption.APPEND)

        // 保存 JSON 元数据
        val metadataFile = metadataDir.resolve("$id.json")
        Files.writeString(metadataFile, json.encodeToString(saved))

        return id
    }

    override suspend fun get(id: String): MemoryEntry? {
        val metadataFile = metadataDir.resolve("$id.json")
        if (!Files.exists(metadataFile)) return null
        return try {
            json.decodeFromString<MemoryEntry>(Files.readString(metadataFile))
        } catch (e: Exception) {
            logger.error("Failed to read metadata for $id", e)
            null
        }
    }

    override suspend fun search(query: String, type: MemoryType?, limit: Int): List<SearchResult> {
        return loadAllMetadata()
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
        return loadAllMetadata()
            .filter { type == null || it.type == type }
            .sortedByDescending { it.updatedAt }
            .drop(offset)
            .take(limit)
    }

    override suspend fun delete(id: String): Boolean {
        val metadataFile = metadataDir.resolve("$id.json")
        return if (Files.exists(metadataFile)) {
            Files.delete(metadataFile)
            true
        } else {
            false
        }
    }

    override suspend fun update(id: String, content: String): Boolean {
        val existing = get(id) ?: return false
        val updated = existing.copy(content = content, updatedAt = System.currentTimeMillis())
        val metadataFile = metadataDir.resolve("$id.json")
        Files.writeString(metadataFile, json.encodeToString(updated))
        return true
    }

    override suspend fun cleanup(olderThan: Long): Int {
        val toRemove = loadAllMetadata().filter { it.updatedAt < olderThan }
        toRemove.forEach { entry ->
            metadataDir.resolve("${entry.id}.json").let { path ->
                if (Files.exists(path)) Files.delete(path)
            }
        }
        return toRemove.size
    }

    private fun loadAllMetadata(): List<MemoryEntry> {
        if (!Files.exists(metadataDir)) return emptyList()
        return try {
            Files.list(metadataDir)
                .filter { it.toString().endsWith(".json") }
                .map { path ->
                    try {
                        json.decodeFromString<MemoryEntry>(Files.readString(path))
                    } catch (e: Exception) {
                        logger.error("Failed to read metadata: $path", e)
                        null
                    }
                }
                .filter { it != null }
                .map { it!! }
                .toList()
        } catch (e: Exception) {
            logger.error("Failed to list metadata directory", e)
            emptyList()
        }
    }

    private fun datePathFor(epochMillis: Long): Path {
        val date = Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        return Paths.get(basePath, date.format(dateFormatter))
    }

    private fun calculateScore(content: String, query: String): Double {
        if (query.isBlank()) return 0.0
        val lowerContent = content.lowercase()
        val lowerQuery = query.lowercase()
        val count = lowerContent.windowed(lowerQuery.length) { it.toString() }
            .count { it == lowerQuery }
        return count.toDouble() / maxOf(lowerContent.length.toDouble(), 1.0)
    }
}
