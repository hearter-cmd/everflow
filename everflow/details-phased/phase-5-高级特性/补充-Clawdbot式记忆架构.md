# 补充 - Clawdbot 式记忆架构

> 本地无限上下文 + Markdown + 持久记忆 + 向量索引

## 1. 设计理念

参考 Clawdbot 的记忆系统设计，实现以下核心理念：

| 理念 | 描述 |
|------|------|
| 无限上下文 | 突破 LLM token 限制，支持任意长度的历史上下文 |
| Markdown 优先 | 使用人类可读的 Markdown 作为存储格式 |
| 本地持久化 | 所有记忆存储在本地文件系统，离线可用 |
| 向量增强 | 混合搜索：关键词 + 语义向量 + BM25 |
| 人类可编辑 | 记忆文件可直接编辑，透明可控 |

---

## 2. 架构概览

```
┌──────────────────────────────────────────────────────────────────────────────┐
│                          Clawdbot-Style Memory System                         │
│                                                                              │
│   ┌─────────────────────────────────────────────────────────────────────┐   │
│   │                         MemoryFacade                                │   │
│   │  • 统一记忆操作入口                                                   │   │
│   │  • memory_search / memory_update                                    │   │
│   └─────────────────────────────────────────────────────────────────────┘   │
│                                    │                                         │
│          ┌─────────────────────────┼─────────────────────────────────┐      │
│          │                         │                                 │      │
│          ▼                         ▼                                 ▼      │
│   ┌──────────────┐         ┌──────────────┐                 ┌──────────────┐│
│   │  DailyNotes  │         │ LongTermMem  │                 │ WisdomStore  ││
│   │   日记系统    │         │   长期记忆    │                 │   智慧库     ││
│   │  YYYY-MM-DD  │         │  MEMORY.md   │                 │  wisdom/     ││
│   └──────┬───────┘         └──────┬───────┘                 └──────┬───────┘│
│          │                        │                                 │       │
├──────────┼────────────────────────┼─────────────────────────────────┼───────┤
│          │                        │                                 │       │
│          ▼                        ▼                                 ▼       │
│   ┌──────────────────────────────────────────────────────────────────────┐  │
│   │                        HybridSearch Engine                           │  │
│   │  • BM25 关键词搜索                                                    │  │
│   │  • Vector 语义搜索                                                   │  │
│   │  • 时间衰减排序                                                       │  │
│   └──────────────────────────────────────────────────────────────────────┘  │
│                                    │                                         │
│          ┌─────────────────────────┼─────────────────────────────────┐      │
│          │                         │                                 │      │
│          ▼                         ▼                                 ▼      │
│   ┌──────────────┐         ┌──────────────┐                 ┌──────────────┐│
│   │  LanceDB     │         │   SQLite     │                 │  Markdown    ││
│   │  向量索引     │         │   全文索引    │                 │   Files      ││
│   └──────────────┘         └──────────────┘                 └──────────────┘│
│                                                                              │
└──────────────────────────────────────────────────────────────────────────────┘
```

---

## 3. 目录结构

```
memory/
├── daily/                    # 日记目录
│   ├── 2026-02-01.md
│   ├── 2026-02-02.md
│   ├── 2026-02-03.md
│   ├── 2026-02-04.md
│   └── 2026-02-05.md        # 今日日记
│
├── MEMORY.md                 # 长期记忆（策展的重要知识）
│
├── wisdom/                   # 智慧库
│   ├── patterns.md          # 代码模式
│   ├── conventions.md       # 项目约定
│   ├── pitfalls.md          # 常见陷阱
│   └── best-practices.md    # 最佳实践
│
├── context/                  # 上下文缓存
│   ├── current-task.md      # 当前任务上下文
│   └── project-summary.md   # 项目概要
│
└── .index/                   # 索引目录
    ├── vectors.lance/       # LanceDB 向量索引
    ├── fulltext.db          # SQLite 全文索引
    └── metadata.json        # 索引元数据
```

---

## 4. 日记系统 (Daily Notes)

### 4.1 日记管理器

```kotlin
package dev.everflow.memory.daily

import dev.everflow.core.util.IdGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 日记管理器
 * 每日一个 Markdown 文件，Append-Only 追加模式
 */
class DailyNotesManager(
    private val basePath: File,
    private val indexer: MemoryIndexer? = null
) {
    
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val dailyDir = File(basePath, "daily")
    
    init {
        dailyDir.mkdirs()
    }
    
    /**
     * 追加日记条目
     */
    suspend fun append(
        content: String,
        type: EntryType = EntryType.NOTE,
        tags: Set<String> = emptySet(),
        source: String? = null
    ): String = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val file = getDailyFile(today)
        
        // 如果是新文件，写入头部
        if (!file.exists()) {
            file.writeText(formatDailyHeader(today))
        }
        
        val entryId = IdGenerator.shortId()
        val entry = formatEntry(entryId, content, type, tags, source)
        
        file.appendText(entry)
        
        // 更新索引
        indexer?.index(MemoryDocument(
            id = entryId,
            path = file.relativeTo(basePath).path,
            content = content,
            type = type.name,
            tags = tags,
            timestamp = System.currentTimeMillis(),
            source = source
        ))
        
        entryId
    }
    
    /**
     * 读取指定日期的日记
     */
    suspend fun read(date: LocalDate): String? = withContext(Dispatchers.IO) {
        val file = getDailyFile(date)
        if (file.exists()) file.readText() else null
    }
    
    /**
     * 读取今日日记
     */
    suspend fun readToday(): String? = read(LocalDate.now())
    
    /**
     * 读取最近 N 天的日记
     */
    suspend fun readRecent(days: Int): List<DailyNote> = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        (0 until days).mapNotNull { offset ->
            val date = today.minusDays(offset.toLong())
            val file = getDailyFile(date)
            if (file.exists()) {
                DailyNote(
                    date = date,
                    content = file.readText(),
                    path = file.relativeTo(basePath).path
                )
            } else null
        }
    }
    
    /**
     * 搜索日记
     */
    suspend fun search(query: String, limit: Int = 10): List<DailySearchResult> {
        return indexer?.search(query, limit, filter = mapOf("path_prefix" to "daily/"))
            ?: localSearch(query, limit)
    }
    
    /**
     * 获取日记统计
     */
    suspend fun getStats(): DailyStats = withContext(Dispatchers.IO) {
        val files = dailyDir.listFiles()?.filter { it.extension == "md" } ?: emptyList()
        
        DailyStats(
            totalDays = files.size,
            totalEntries = files.sumOf { countEntries(it) },
            oldestDate = files.minOfOrNull { parseDate(it.nameWithoutExtension) },
            newestDate = files.maxOfOrNull { parseDate(it.nameWithoutExtension) },
            totalSizeBytes = files.sumOf { it.length() }
        )
    }
    
    // ========== 私有方法 ==========
    
    private fun getDailyFile(date: LocalDate): File {
        return File(dailyDir, "${date.format(dateFormatter)}.md")
    }
    
    private fun formatDailyHeader(date: LocalDate): String {
        return """
            # ${date.format(dateFormatter)}
            
            ---
            
        """.trimIndent() + "\n"
    }
    
    private fun formatEntry(
        id: String,
        content: String,
        type: EntryType,
        tags: Set<String>,
        source: String?
    ): String {
        val now = LocalDateTime.now()
        val timeStr = now.format(timeFormatter)
        
        return buildString {
            appendLine()
            appendLine("## [$timeStr] ${type.emoji} ${type.name}")
            if (tags.isNotEmpty()) {
                appendLine("Tags: ${tags.joinToString(", ") { "#$it" }}")
            }
            if (source != null) {
                appendLine("Source: $source")
            }
            appendLine("ID: $id")
            appendLine()
            appendLine(content)
            appendLine()
            appendLine("---")
        }
    }
    
    private fun localSearch(query: String, limit: Int): List<DailySearchResult> {
        val keywords = query.lowercase().split(" ")
        val results = mutableListOf<DailySearchResult>()
        
        dailyDir.listFiles()?.filter { it.extension == "md" }?.forEach { file ->
            val content = file.readText().lowercase()
            val matchCount = keywords.count { content.contains(it) }
            
            if (matchCount > 0) {
                results.add(DailySearchResult(
                    date = parseDate(file.nameWithoutExtension),
                    snippet = extractSnippet(file.readText(), keywords),
                    score = matchCount.toFloat() / keywords.size,
                    path = file.relativeTo(basePath).path
                ))
            }
        }
        
        return results.sortedByDescending { it.score }.take(limit)
    }
    
    private fun extractSnippet(content: String, keywords: List<String>): String {
        for (keyword in keywords) {
            val idx = content.lowercase().indexOf(keyword)
            if (idx >= 0) {
                val start = maxOf(0, idx - 50)
                val end = minOf(content.length, idx + keyword.length + 100)
                return "..." + content.substring(start, end).trim() + "..."
            }
        }
        return content.take(150) + "..."
    }
    
    private fun countEntries(file: File): Int {
        return file.readText().split("## [").size - 1
    }
    
    private fun parseDate(str: String): LocalDate? {
        return try {
            LocalDate.parse(str, dateFormatter)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * 日记条目类型
 */
enum class EntryType(val emoji: String) {
    NOTE("📝"),           // 普通笔记
    TASK("✅"),           // 任务记录
    CONVERSATION("💬"),   // 对话记录
    DECISION("⚖️"),       // 决策记录
    LEARNING("📚"),       // 学习记录
    ERROR("❌"),          // 错误记录
    INSIGHT("💡"),        // 洞察
    TODO("📋")            // 待办事项
}

/**
 * 日记
 */
data class DailyNote(
    val date: LocalDate,
    val content: String,
    val path: String
)

/**
 * 日记搜索结果
 */
data class DailySearchResult(
    val date: LocalDate?,
    val snippet: String,
    val score: Float,
    val path: String
)

/**
 * 日记统计
 */
data class DailyStats(
    val totalDays: Int,
    val totalEntries: Int,
    val oldestDate: LocalDate?,
    val newestDate: LocalDate?,
    val totalSizeBytes: Long
)
```

---

## 5. 长期记忆 (MEMORY.md)

### 5.1 长期记忆管理器

```kotlin
package dev.everflow.memory.longterm

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 长期记忆管理器
 * 管理 MEMORY.md 文件，存储策展的重要知识
 */
class LongTermMemoryManager(
    private val basePath: File,
    private val indexer: MemoryIndexer? = null
) {
    
    private val memoryFile = File(basePath, "MEMORY.md")
    
    init {
        if (!memoryFile.exists()) {
            memoryFile.writeText(INITIAL_TEMPLATE)
        }
    }
    
    /**
     * 读取完整的长期记忆
     */
    suspend fun read(): String = withContext(Dispatchers.IO) {
        memoryFile.readText()
    }
    
    /**
     * 读取指定章节
     */
    suspend fun readSection(sectionName: String): String? = withContext(Dispatchers.IO) {
        val content = memoryFile.readText()
        extractSection(content, sectionName)
    }
    
    /**
     * 更新整个记忆文件
     */
    suspend fun update(content: String) = withContext(Dispatchers.IO) {
        memoryFile.writeText(content)
        indexer?.reindexFile(memoryFile)
    }
    
    /**
     * 追加到指定章节
     */
    suspend fun appendToSection(sectionName: String, content: String) = withContext(Dispatchers.IO) {
        val fullContent = memoryFile.readText()
        val updatedContent = appendToSectionContent(fullContent, sectionName, content)
        memoryFile.writeText(updatedContent)
        indexer?.reindexFile(memoryFile)
    }
    
    /**
     * 添加新章节
     */
    suspend fun addSection(sectionName: String, content: String) = withContext(Dispatchers.IO) {
        val fullContent = memoryFile.readText()
        val newSection = "\n\n## $sectionName\n\n$content"
        memoryFile.appendText(newSection)
        indexer?.reindexFile(memoryFile)
    }
    
    /**
     * 获取所有章节名称
     */
    suspend fun getSections(): List<String> = withContext(Dispatchers.IO) {
        val content = memoryFile.readText()
        val sectionPattern = Regex("""^## (.+)$""", RegexOption.MULTILINE)
        sectionPattern.findAll(content).map { it.groupValues[1].trim() }.toList()
    }
    
    /**
     * 智能更新
     * 使用 LLM 合并新信息到现有记忆
     */
    suspend fun intelligentUpdate(
        newInfo: String,
        llmProvider: dev.everflow.llm.api.LlmProvider? = null
    ) = withContext(Dispatchers.IO) {
        if (llmProvider == null) {
            // 简单追加
            appendToSection("Recent Learnings", "- $newInfo")
            return@withContext
        }
        
        val currentContent = memoryFile.readText()
        
        // 使用 LLM 决定如何整合
        val prompt = """
            你是一个记忆管理助手。请将新信息整合到现有的长期记忆中。
            
            当前记忆内容：
            ```markdown
            $currentContent
            ```
            
            新信息：
            $newInfo
            
            请输出更新后的完整记忆内容（Markdown 格式）。
            规则：
            1. 如果新信息属于现有章节，整合进去
            2. 如果是全新类别，创建新章节
            3. 避免重复
            4. 保持简洁
        """.trimIndent()
        
        val response = llmProvider.complete(dev.everflow.llm.model.CompletionRequest(
            model = "claude-haiku-4",
            messages = listOf(dev.everflow.llm.model.Message.user(prompt)),
            maxTokens = 4000
        ))
        
        // 提取 Markdown 内容
        val updatedContent = extractMarkdown(response.content) ?: response.content
        memoryFile.writeText(updatedContent)
        indexer?.reindexFile(memoryFile)
    }
    
    // ========== 私有方法 ==========
    
    private fun extractSection(content: String, sectionName: String): String? {
        val pattern = Regex(
            """## ${Regex.escape(sectionName)}\s*\n([\s\S]*?)(?=\n## |\z)""",
            RegexOption.IGNORE_CASE
        )
        return pattern.find(content)?.groupValues?.get(1)?.trim()
    }
    
    private fun appendToSectionContent(
        fullContent: String,
        sectionName: String,
        newContent: String
    ): String {
        val pattern = Regex(
            """(## ${Regex.escape(sectionName)}\s*\n[\s\S]*?)(\n## |\z)""",
            RegexOption.IGNORE_CASE
        )
        
        return pattern.replace(fullContent) { match ->
            val section = match.groupValues[1]
            val terminator = match.groupValues[2]
            "$section\n$newContent$terminator"
        }
    }
    
    private fun extractMarkdown(content: String): String? {
        val pattern = Regex("""```markdown\s*([\s\S]*?)```""")
        return pattern.find(content)?.groupValues?.get(1)?.trim()
    }
    
    companion object {
        private val INITIAL_TEMPLATE = """
            # Long-Term Memory
            
            This file contains curated knowledge that persists across sessions.
            Edit this file directly to add or modify long-term memories.
            
            ## Project Overview
            
            <!-- Add project-specific knowledge here -->
            
            ## Key Decisions
            
            <!-- Document important decisions and their rationale -->
            
            ## Conventions
            
            <!-- Project conventions and standards -->
            
            ## Important Contacts
            
            <!-- Key people and their roles -->
            
            ## Recent Learnings
            
            <!-- New insights that should be retained -->
            
        """.trimIndent()
    }
}
```

---

## 6. 混合搜索引擎

### 6.1 搜索引擎

```kotlin
package dev.everflow.memory.search

import dev.everflow.memory.index.LanceDbIndex
import dev.everflow.memory.index.SQLiteFullTextIndex
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * 混合搜索引擎
 * 结合 BM25 全文搜索 + 向量语义搜索
 */
class HybridSearchEngine(
    private val vectorIndex: LanceDbIndex,
    private val fullTextIndex: SQLiteFullTextIndex,
    private val config: SearchConfig = SearchConfig()
) {
    
    /**
     * 执行混合搜索
     */
    suspend fun search(
        query: String,
        limit: Int = 10,
        filter: SearchFilter? = null
    ): List<SearchResult> = coroutineScope {
        
        // 并行执行两种搜索
        val vectorResultsDeferred = async {
            vectorIndex.search(query, limit * 2, filter)
        }
        
        val fullTextResultsDeferred = async {
            fullTextIndex.search(query, limit * 2, filter)
        }
        
        val vectorResults = vectorResultsDeferred.await()
        val fullTextResults = fullTextResultsDeferred.await()
        
        // 合并结果
        val merged = mergeResults(vectorResults, fullTextResults, query)
        
        // 应用时间衰减
        val withTimeDecay = applyTimeDecay(merged)
        
        // 返回 top-K
        withTimeDecay.take(limit)
    }
    
    /**
     * 仅向量搜索
     */
    suspend fun vectorSearch(query: String, limit: Int = 10): List<SearchResult> {
        return vectorIndex.search(query, limit, null)
    }
    
    /**
     * 仅全文搜索
     */
    suspend fun fullTextSearch(query: String, limit: Int = 10): List<SearchResult> {
        return fullTextIndex.search(query, limit, null)
    }
    
    /**
     * 合并两种搜索结果
     */
    private fun mergeResults(
        vectorResults: List<SearchResult>,
        fullTextResults: List<SearchResult>,
        query: String
    ): List<SearchResult> {
        val resultMap = mutableMapOf<String, SearchResult>()
        
        // 处理向量结果
        for ((rank, result) in vectorResults.withIndex()) {
            val normalizedScore = normalizeScore(result.score, vectorResults.size, rank)
            resultMap[result.id] = result.copy(
                score = normalizedScore * config.vectorWeight,
                matchType = MatchType.VECTOR
            )
        }
        
        // 处理全文结果
        for ((rank, result) in fullTextResults.withIndex()) {
            val normalizedScore = normalizeScore(result.score, fullTextResults.size, rank)
            val existing = resultMap[result.id]
            
            if (existing != null) {
                // 两种搜索都命中，分数相加
                resultMap[result.id] = existing.copy(
                    score = existing.score + normalizedScore * config.fullTextWeight,
                    matchType = MatchType.HYBRID
                )
            } else {
                resultMap[result.id] = result.copy(
                    score = normalizedScore * config.fullTextWeight,
                    matchType = MatchType.FULLTEXT
                )
            }
        }
        
        return resultMap.values.sortedByDescending { it.score }
    }
    
    /**
     * 应用时间衰减
     * 最近的记忆得分更高
     */
    private fun applyTimeDecay(results: List<SearchResult>): List<SearchResult> {
        if (!config.enableTimeDecay) return results
        
        val now = System.currentTimeMillis()
        val decayHalfLife = config.decayHalfLifeDays * 24 * 60 * 60 * 1000L
        
        return results.map { result ->
            val age = now - result.timestamp
            val decayFactor = Math.pow(0.5, age.toDouble() / decayHalfLife)
            result.copy(
                score = result.score * (1 - config.maxDecay * (1 - decayFactor)).toFloat()
            )
        }.sortedByDescending { it.score }
    }
    
    /**
     * 归一化分数
     */
    private fun normalizeScore(score: Float, totalResults: Int, rank: Int): Float {
        // 使用 RRF (Reciprocal Rank Fusion) 风格的归一化
        val rrfScore = 1.0f / (config.rrfK + rank)
        return (score * 0.5f + rrfScore * 0.5f)
    }
}

/**
 * 搜索配置
 */
data class SearchConfig(
    val vectorWeight: Float = 0.6f,      // 向量搜索权重
    val fullTextWeight: Float = 0.4f,    // 全文搜索权重
    val enableTimeDecay: Boolean = true,  // 启用时间衰减
    val decayHalfLifeDays: Int = 30,     // 衰减半衰期（天）
    val maxDecay: Float = 0.3f,          // 最大衰减比例
    val rrfK: Int = 60                   // RRF 参数
)

/**
 * 搜索过滤器
 */
data class SearchFilter(
    val pathPrefix: String? = null,
    val types: Set<String>? = null,
    val tags: Set<String>? = null,
    val dateRange: LongRange? = null
)

/**
 * 搜索结果
 */
data class SearchResult(
    val id: String,
    val path: String,
    val content: String,
    val score: Float,
    val timestamp: Long,
    val matchType: MatchType = MatchType.UNKNOWN,
    val highlights: List<String> = emptyList(),
    val metadata: Map<String, Any> = emptyMap()
)

enum class MatchType {
    VECTOR, FULLTEXT, HYBRID, UNKNOWN
}
```

### 6.2 LanceDB 向量索引

```kotlin
package dev.everflow.memory.index

import dev.everflow.llm.api.EmbeddingProvider
import dev.everflow.memory.search.SearchFilter
import dev.everflow.memory.search.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * LanceDB 向量索引
 * 嵌入式向量数据库，支持语义搜索
 */
class LanceDbIndex(
    private val indexPath: File,
    private val embeddingProvider: EmbeddingProvider,
    private val dimensions: Int = 1536
) {
    
    private val tableName = "memories"
    
    init {
        indexPath.mkdirs()
        initializeDatabase()
    }
    
    /**
     * 索引文档
     */
    suspend fun index(doc: MemoryDocument) = withContext(Dispatchers.IO) {
        val embedding = embeddingProvider.embed(doc.content)
        
        upsert(tableName, mapOf(
            "id" to doc.id,
            "path" to doc.path,
            "content" to doc.content,
            "type" to doc.type,
            "tags" to doc.tags.joinToString(","),
            "timestamp" to doc.timestamp,
            "source" to (doc.source ?: ""),
            "vector" to embedding.toList()
        ))
    }
    
    /**
     * 批量索引
     */
    suspend fun indexBatch(docs: List<MemoryDocument>) = withContext(Dispatchers.IO) {
        val records = docs.map { doc ->
            val embedding = embeddingProvider.embed(doc.content)
            mapOf(
                "id" to doc.id,
                "path" to doc.path,
                "content" to doc.content,
                "type" to doc.type,
                "tags" to doc.tags.joinToString(","),
                "timestamp" to doc.timestamp,
                "source" to (doc.source ?: ""),
                "vector" to embedding.toList()
            )
        }
        upsertBatch(tableName, records)
    }
    
    /**
     * 语义搜索
     */
    suspend fun search(
        query: String,
        limit: Int,
        filter: SearchFilter?
    ): List<SearchResult> = withContext(Dispatchers.IO) {
        val queryEmbedding = embeddingProvider.embed(query)
        
        val results = vectorSearch(tableName, queryEmbedding, limit, filter)
        
        results.map { row ->
            SearchResult(
                id = row["id"] as String,
                path = row["path"] as String,
                content = row["content"] as String,
                score = 1 - (row["_distance"] as Float),  // 距离转相似度
                timestamp = row["timestamp"] as Long,
                metadata = mapOf(
                    "type" to (row["type"] as String),
                    "tags" to (row["tags"] as String),
                    "source" to (row["source"] as String)
                )
            )
        }
    }
    
    /**
     * 删除文档
     */
    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        deleteByPredicate(tableName, "id = '$id'")
    }
    
    /**
     * 重建索引
     */
    suspend fun rebuild() = withContext(Dispatchers.IO) {
        // 删除旧索引，重新创建
        File(indexPath, tableName).deleteRecursively()
        initializeDatabase()
    }
    
    // ========== LanceDB 操作封装 ==========
    
    private fun initializeDatabase() {
        // TODO: 使用 LanceDB Kotlin/JVM 绑定
        // lance.connect(indexPath.absolutePath)
    }
    
    private fun upsert(table: String, data: Map<String, Any>) {
        // TODO: 实现 LanceDB upsert
    }
    
    private fun upsertBatch(table: String, data: List<Map<String, Any>>) {
        // TODO: 实现 LanceDB 批量 upsert
    }
    
    private fun vectorSearch(
        table: String,
        query: FloatArray,
        limit: Int,
        filter: SearchFilter?
    ): List<Map<String, Any>> {
        // TODO: 实现 LanceDB 向量搜索
        // 支持过滤条件
        return emptyList()
    }
    
    private fun deleteByPredicate(table: String, predicate: String) {
        // TODO: 实现 LanceDB 删除
    }
}

/**
 * 内存文档
 */
data class MemoryDocument(
    val id: String,
    val path: String,
    val content: String,
    val type: String,
    val tags: Set<String> = emptySet(),
    val timestamp: Long = System.currentTimeMillis(),
    val source: String? = null
)
```

### 6.3 SQLite 全文索引

```kotlin
package dev.everflow.memory.index

import dev.everflow.memory.search.SearchFilter
import dev.everflow.memory.search.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.sql.Connection
import java.sql.DriverManager

/**
 * SQLite FTS5 全文索引
 * 使用 BM25 算法进行关键词搜索
 */
class SQLiteFullTextIndex(
    private val dbFile: File
) {
    
    private val connection: Connection by lazy {
        DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
    }
    
    init {
        initializeDatabase()
    }
    
    /**
     * 索引文档
     */
    suspend fun index(doc: MemoryDocument) = withContext(Dispatchers.IO) {
        val sql = """
            INSERT OR REPLACE INTO memories_fts (id, path, content, type, tags, timestamp, source)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """
        connection.prepareStatement(sql).use { stmt ->
            stmt.setString(1, doc.id)
            stmt.setString(2, doc.path)
            stmt.setString(3, doc.content)
            stmt.setString(4, doc.type)
            stmt.setString(5, doc.tags.joinToString(","))
            stmt.setLong(6, doc.timestamp)
            stmt.setString(7, doc.source ?: "")
            stmt.executeUpdate()
        }
    }
    
    /**
     * 全文搜索
     */
    suspend fun search(
        query: String,
        limit: Int,
        filter: SearchFilter?
    ): List<SearchResult> = withContext(Dispatchers.IO) {
        val sql = buildSearchSql(query, filter, limit)
        val results = mutableListOf<SearchResult>()
        
        connection.prepareStatement(sql).use { stmt ->
            val rs = stmt.executeQuery()
            while (rs.next()) {
                results.add(SearchResult(
                    id = rs.getString("id"),
                    path = rs.getString("path"),
                    content = rs.getString("content"),
                    score = rs.getFloat("rank"),
                    timestamp = rs.getLong("timestamp"),
                    highlights = extractHighlights(rs.getString("snippet")),
                    metadata = mapOf(
                        "type" to rs.getString("type"),
                        "tags" to rs.getString("tags")
                    )
                ))
            }
        }
        
        results
    }
    
    /**
     * 删除文档
     */
    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        connection.prepareStatement("DELETE FROM memories_fts WHERE id = ?").use { stmt ->
            stmt.setString(1, id)
            stmt.executeUpdate()
        }
    }
    
    /**
     * 重建索引
     */
    suspend fun rebuild() = withContext(Dispatchers.IO) {
        connection.createStatement().use { stmt ->
            stmt.execute("INSERT INTO memories_fts(memories_fts) VALUES('rebuild')")
        }
    }
    
    /**
     * 优化索引
     */
    suspend fun optimize() = withContext(Dispatchers.IO) {
        connection.createStatement().use { stmt ->
            stmt.execute("INSERT INTO memories_fts(memories_fts) VALUES('optimize')")
        }
    }
    
    // ========== 私有方法 ==========
    
    private fun initializeDatabase() {
        connection.createStatement().use { stmt ->
            // 创建 FTS5 虚拟表
            stmt.execute("""
                CREATE VIRTUAL TABLE IF NOT EXISTS memories_fts USING fts5(
                    id,
                    path,
                    content,
                    type,
                    tags,
                    timestamp UNINDEXED,
                    source,
                    tokenize='porter unicode61'
                )
            """)
            
            // 创建普通表用于过滤
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS memories_meta (
                    id TEXT PRIMARY KEY,
                    path TEXT,
                    type TEXT,
                    timestamp INTEGER
                )
            """)
            
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_path ON memories_meta(path)")
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_type ON memories_meta(type)")
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_timestamp ON memories_meta(timestamp)")
        }
    }
    
    private fun buildSearchSql(query: String, filter: SearchFilter?, limit: Int): String {
        val escapedQuery = query.replace("'", "''")
        
        val whereClause = buildWhereClause(filter)
        
        return """
            SELECT 
                id, path, content, type, tags, timestamp,
                bm25(memories_fts) as rank,
                snippet(memories_fts, 2, '<mark>', '</mark>', '...', 32) as snippet
            FROM memories_fts
            WHERE memories_fts MATCH '$escapedQuery'
            $whereClause
            ORDER BY rank
            LIMIT $limit
        """
    }
    
    private fun buildWhereClause(filter: SearchFilter?): String {
        if (filter == null) return ""
        
        val conditions = mutableListOf<String>()
        
        filter.pathPrefix?.let {
            conditions.add("path LIKE '${it.replace("'", "''")}%'")
        }
        
        filter.types?.let { types ->
            val typeList = types.joinToString("','") { it.replace("'", "''") }
            conditions.add("type IN ('$typeList')")
        }
        
        filter.dateRange?.let { range ->
            conditions.add("timestamp >= ${range.first} AND timestamp <= ${range.last}")
        }
        
        return if (conditions.isNotEmpty()) {
            " AND " + conditions.joinToString(" AND ")
        } else ""
    }
    
    private fun extractHighlights(snippet: String): List<String> {
        val pattern = Regex("""<mark>(.+?)</mark>""")
        return pattern.findAll(snippet).map { it.groupValues[1] }.toList()
    }
}
```

---

## 7. 记忆门面 (Memory Facade)

### 7.1 统一记忆接口

```kotlin
package dev.everflow.memory

import dev.everflow.core.api.Lifecycle
import dev.everflow.memory.daily.DailyNotesManager
import dev.everflow.memory.daily.EntryType
import dev.everflow.memory.longterm.LongTermMemoryManager
import dev.everflow.memory.search.HybridSearchEngine
import dev.everflow.memory.search.SearchResult
import dev.everflow.memory.wisdom.WisdomStore
import java.io.File

/**
 * 记忆门面
 * 提供 memory_search 和 memory_update 两个核心操作
 * 参考 Clawdbot 的简洁设计
 */
class MemoryFacade(
    private val basePath: File,
    private val searchEngine: HybridSearchEngine,
    private val dailyNotes: DailyNotesManager,
    private val longTermMemory: LongTermMemoryManager,
    private val wisdomStore: WisdomStore
) : Lifecycle {
    
    override suspend fun start() {
        // 初始化
    }
    
    override suspend fun stop() {
        // 清理
    }
    
    override fun isRunning(): Boolean = true
    
    // ==================== 核心操作 ====================
    
    /**
     * 搜索记忆
     * 混合搜索：向量语义 + BM25 关键词
     */
    suspend fun search(
        query: String,
        limit: Int = 10,
        scope: SearchScope = SearchScope.ALL
    ): List<SearchResult> {
        val filter = when (scope) {
            SearchScope.ALL -> null
            SearchScope.DAILY -> dev.everflow.memory.search.SearchFilter(pathPrefix = "daily/")
            SearchScope.LONG_TERM -> dev.everflow.memory.search.SearchFilter(pathPrefix = "MEMORY.md")
            SearchScope.WISDOM -> dev.everflow.memory.search.SearchFilter(pathPrefix = "wisdom/")
        }
        
        return searchEngine.search(query, limit, filter)
    }
    
    /**
     * 更新记忆
     * 根据内容自动分类存储
     */
    suspend fun update(
        content: String,
        type: MemoryType = MemoryType.AUTO,
        tags: Set<String> = emptySet(),
        source: String? = null
    ): String {
        return when (type) {
            MemoryType.AUTO -> autoClassifyAndStore(content, tags, source)
            MemoryType.DAILY -> dailyNotes.append(content, EntryType.NOTE, tags, source)
            MemoryType.LONG_TERM -> {
                longTermMemory.appendToSection("Recent Learnings", "- $content")
                "long-term-updated"
            }
            MemoryType.WISDOM -> {
                wisdomStore.save(content, tags)
                "wisdom-saved"
            }
        }
    }
    
    // ==================== 便捷方法 ====================
    
    /**
     * 记录今日笔记
     */
    suspend fun logToday(content: String, tags: Set<String> = emptySet()): String {
        return dailyNotes.append(content, EntryType.NOTE, tags)
    }
    
    /**
     * 记录任务执行结果
     */
    suspend fun logTaskResult(
        taskId: String,
        result: String,
        success: Boolean,
        agentId: String
    ): String {
        val type = if (success) EntryType.TASK else EntryType.ERROR
        return dailyNotes.append(
            content = "**Task:** $taskId\n**Agent:** $agentId\n**Result:** $result",
            type = type,
            tags = setOf("task", agentId, if (success) "success" else "failed"),
            source = "task:$taskId"
        )
    }
    
    /**
     * 记录对话
     */
    suspend fun logConversation(
        sessionId: String,
        userMessage: String,
        assistantResponse: String
    ): String {
        return dailyNotes.append(
            content = "**User:** $userMessage\n\n**Assistant:** $assistantResponse",
            type = EntryType.CONVERSATION,
            tags = setOf("conversation"),
            source = "session:$sessionId"
        )
    }
    
    /**
     * 记录决策
     */
    suspend fun logDecision(
        decision: String,
        rationale: String,
        context: String? = null
    ): String {
        val content = buildString {
            appendLine("**Decision:** $decision")
            appendLine()
            appendLine("**Rationale:** $rationale")
            if (context != null) {
                appendLine()
                appendLine("**Context:** $context")
            }
        }
        
        return dailyNotes.append(
            content = content,
            type = EntryType.DECISION,
            tags = setOf("decision")
        )
    }
    
    /**
     * 获取上下文
     * 用于构建 Agent 的背景知识
     */
    suspend fun getContext(
        query: String,
        maxTokens: Int = 4000
    ): String {
        val results = search(query, limit = 10)
        
        return buildString {
            appendLine("## 相关记忆")
            appendLine()
            
            var totalLength = 0
            for (result in results) {
                val snippet = if (result.content.length > 500) {
                    result.content.take(500) + "..."
                } else {
                    result.content
                }
                
                if (totalLength + snippet.length > maxTokens) break
                
                appendLine("### ${result.path}")
                appendLine(snippet)
                appendLine()
                
                totalLength += snippet.length
            }
            
            // 添加相关智慧
            val wisdom = wisdomStore.getRelevant(query, 5)
            if (wisdom.isNotEmpty()) {
                appendLine("## 相关智慧")
                for (w in wisdom) {
                    appendLine("- ${w.content}")
                }
            }
        }
    }
    
    /**
     * 获取最近活动摘要
     */
    suspend fun getRecentSummary(days: Int = 7): String {
        val recentNotes = dailyNotes.readRecent(days)
        
        return buildString {
            appendLine("## 最近 $days 天活动摘要")
            appendLine()
            
            for (note in recentNotes) {
                appendLine("### ${note.date}")
                // 提取条目数量
                val entryCount = note.content.split("## [").size - 1
                appendLine("共 $entryCount 条记录")
                appendLine()
            }
        }
    }
    
    // ==================== 私有方法 ====================
    
    private suspend fun autoClassifyAndStore(
        content: String,
        tags: Set<String>,
        source: String?
    ): String {
        // 简单的自动分类逻辑
        val contentLower = content.lowercase()
        
        return when {
            // 包含规则、约定等关键词 → 长期记忆
            contentLower.contains("规则") ||
            contentLower.contains("约定") ||
            contentLower.contains("规范") ||
            contentLower.contains("convention") ||
            contentLower.contains("rule") -> {
                longTermMemory.appendToSection("Conventions", "- $content")
                "long-term:conventions"
            }
            
            // 包含教训、经验等 → 智慧库
            contentLower.contains("教训") ||
            contentLower.contains("经验") ||
            contentLower.contains("lesson") ||
            contentLower.contains("insight") -> {
                wisdomStore.save(content, tags)
                "wisdom"
            }
            
            // 默认 → 日记
            else -> {
                dailyNotes.append(content, EntryType.NOTE, tags, source)
            }
        }
    }
}

/**
 * 搜索范围
 */
enum class SearchScope {
    ALL,        // 全部
    DAILY,      // 仅日记
    LONG_TERM,  // 仅长期记忆
    WISDOM      // 仅智慧库
}

/**
 * 记忆类型
 */
enum class MemoryType {
    AUTO,       // 自动分类
    DAILY,      // 日记
    LONG_TERM,  // 长期记忆
    WISDOM      // 智慧
}
```

---

## 8. 记忆工具

### 8.1 Memory Search Tool

```kotlin
package dev.everflow.tools.builtin.memory

import dev.everflow.core.spi.SpiImplementation
import dev.everflow.memory.MemoryFacade
import dev.everflow.memory.SearchScope
import dev.everflow.tools.api.*
import dev.everflow.tools.schema.ToolParameters
import kotlinx.serialization.json.*

/**
 * 记忆搜索工具
 * 对应 Clawdbot 的 memory_search
 */
@SpiImplementation("memory_search")
class MemorySearchTool(
    private val memoryFacade: MemoryFacade
) : Tool {
    
    override val name = "memory_search"
    override val spiName = "memory_search"
    override val category = ToolCategory.OTHER
    
    override val description = """
        搜索记忆系统中的相关内容。
        
        使用混合搜索：
        - 语义搜索：理解查询意图，找到语义相关的内容
        - 关键词搜索：精确匹配特定术语
        
        搜索范围：
        - all: 搜索所有记忆
        - daily: 仅搜索日记
        - long_term: 仅搜索长期记忆
        - wisdom: 仅搜索智慧库
    """.trimIndent()
    
    override val parameters = ToolParameters {
        required("query", "string", "搜索查询")
        optional("limit", "integer", "返回结果数量，默认 10")
        optional("scope", "string", "搜索范围: all, daily, long_term, wisdom")
    }
    
    override suspend fun execute(args: JsonObject): ToolResult {
        val query = args["query"]?.jsonPrimitive?.content
            ?: return ToolResult.Error("Missing query parameter")
        
        val limit = args["limit"]?.jsonPrimitive?.intOrNull ?: 10
        val scopeStr = args["scope"]?.jsonPrimitive?.content ?: "all"
        
        val scope = when (scopeStr.lowercase()) {
            "daily" -> SearchScope.DAILY
            "long_term", "longterm" -> SearchScope.LONG_TERM
            "wisdom" -> SearchScope.WISDOM
            else -> SearchScope.ALL
        }
        
        val results = memoryFacade.search(query, limit, scope)
        
        if (results.isEmpty()) {
            return ToolResult.Success("No matching memories found for: $query")
        }
        
        val output = buildString {
            appendLine("Found ${results.size} matching memories:")
            appendLine()
            
            for ((index, result) in results.withIndex()) {
                appendLine("### ${index + 1}. ${result.path}")
                appendLine("Score: ${String.format("%.2f", result.score)} | Type: ${result.matchType}")
                appendLine()
                appendLine(result.content.take(500))
                if (result.content.length > 500) appendLine("...")
                appendLine()
                appendLine("---")
            }
        }
        
        return ToolResult.Success(
            output = output,
            metadata = mapOf(
                "resultCount" to results.size,
                "scope" to scope.name
            )
        )
    }
}
```

### 8.2 Memory Update Tool

```kotlin
package dev.everflow.tools.builtin.memory

import dev.everflow.core.spi.SpiImplementation
import dev.everflow.memory.MemoryFacade
import dev.everflow.memory.MemoryType
import dev.everflow.tools.api.*
import dev.everflow.tools.schema.ToolParameters
import kotlinx.serialization.json.*

/**
 * 记忆更新工具
 * 对应 Clawdbot 的 memory_update
 */
@SpiImplementation("memory_update")
class MemoryUpdateTool(
    private val memoryFacade: MemoryFacade
) : Tool {
    
    override val name = "memory_update"
    override val spiName = "memory_update"
    override val category = ToolCategory.OTHER
    
    override val description = """
        更新记忆系统。
        
        存储类型：
        - auto: 自动分类存储（默认）
        - daily: 存储到今日日记
        - long_term: 存储到长期记忆
        - wisdom: 存储到智慧库
        
        使用场景：
        - 记录重要信息
        - 保存学习到的知识
        - 记录决策和理由
        - 保存代码模式和最佳实践
    """.trimIndent()
    
    override val parameters = ToolParameters {
        required("content", "string", "要存储的内容")
        optional("type", "string", "存储类型: auto, daily, long_term, wisdom")
        optional("tags", "string", "标签，逗号分隔")
        optional("source", "string", "来源标识")
    }
    
    override suspend fun execute(args: JsonObject): ToolResult {
        val content = args["content"]?.jsonPrimitive?.content
            ?: return ToolResult.Error("Missing content parameter")
        
        val typeStr = args["type"]?.jsonPrimitive?.content ?: "auto"
        val tagsStr = args["tags"]?.jsonPrimitive?.content ?: ""
        val source = args["source"]?.jsonPrimitive?.content
        
        val type = when (typeStr.lowercase()) {
            "daily" -> MemoryType.DAILY
            "long_term", "longterm" -> MemoryType.LONG_TERM
            "wisdom" -> MemoryType.WISDOM
            else -> MemoryType.AUTO
        }
        
        val tags = tagsStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        
        val result = memoryFacade.update(content, type, tags, source)
        
        return ToolResult.Success(
            output = "Memory updated successfully.\nType: $type\nID: $result",
            metadata = mapOf(
                "memoryId" to result,
                "type" to type.name,
                "tags" to tags
            )
        )
    }
}
```

---

## 9. 配置示例

```yaml
# everflow.yaml - 记忆配置
everflow:
  memory:
    # 基础路径
    base-path: ~/.everflow/memory
    
    # 日记配置
    daily:
      enabled: true
      auto-cleanup: true
      retention-days: 365      # 保留一年
    
    # 长期记忆配置
    long-term:
      file: MEMORY.md
      max-size-kb: 1024        # 最大 1MB
    
    # 智慧库配置
    wisdom:
      enabled: true
      auto-extract: true       # 自动从任务结果中提取
    
    # 索引配置
    index:
      # 向量索引
      vector:
        enabled: true
        provider: lancedb
        embedding-model: text-embedding-3-small
        dimensions: 1536
      
      # 全文索引
      fulltext:
        enabled: true
        provider: sqlite
        tokenizer: porter
    
    # 搜索配置
    search:
      vector-weight: 0.6
      fulltext-weight: 0.4
      enable-time-decay: true
      decay-half-life-days: 30
```

---

## 10. 测试覆盖目标

| 类/接口 | 测试文件 | 覆盖率目标 |
|---------|----------|-----------|
| DailyNotesManager | DailyNotesManagerTest.kt | 90% |
| LongTermMemoryManager | LongTermMemoryManagerTest.kt | 85% |
| HybridSearchEngine | HybridSearchEngineTest.kt | 85% |
| LanceDbIndex | LanceDbIndexTest.kt | 80% |
| SQLiteFullTextIndex | SQLiteFullTextIndexTest.kt | 85% |
| MemoryFacade | MemoryFacadeTest.kt | 90% |
| MemorySearchTool | MemorySearchToolTest.kt | 90% |
| MemoryUpdateTool | MemoryUpdateToolTest.kt | 90% |

---

下一篇: [补充-审计回放与追踪系统](./补充-审计回放与追踪系统.md)
