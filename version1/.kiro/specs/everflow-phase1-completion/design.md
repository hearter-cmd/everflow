# 设计文档：Everflow Phase 1 补全

## 概述

本设计文档覆盖 Everflow Phase 1 中 P0 规格完成后的全部剩余实现和测试。设计原则延续 P0：DDD 架构、框架无关、接口驱动、值对象不可变、线程安全。

本文档涵盖六大类工作：
1. **测试设计**：为已有代码编写单元测试和属性测试（4 个模块零测试）
2. **LLM 工具类**：RetryHandler、RateLimiter、Models 常量、AnthropicModels/OpenAIModels、LlmProviderConfig
3. **工具模块补全**：DefaultPolicyChecker、ParameterValidator、PathValidator、内置工具（Read/Write/Edit/Glob/Grep/Bash）
4. **技能模块补全**：SkillValidator、触发器匹配器、扫描器、内置技能、SkillMcpBridge
5. **记忆模块补全**：InMemoryWisdomStore、FileMemoryStore、FileWisdomStore
6. **MCP 集成**（跨模块）：McpClient、StdioMcpClient、McpToolBridge、McpManager

### 与 P0 规格的关系

P0 规格（everflow-phase1-llm-tools）定义了 17 个正确性属性（Property 1-17）。本设计新增属性从 Property 18 开始编号。

## 架构

### 新增组件位置

```
version1/
├── everflow-llm/src/
│   ├── main/kotlin/com/everflow/llm/
│   │   ├── util/RetryHandler.kt
│   │   ├── util/RateLimiter.kt
│   │   ├── model/Models.kt
│   │   ├── config/LlmProviderConfig.kt
│   │   ├── provider/anthropic/AnthropicModels.kt
│   │   └── provider/openai/OpenAIModels.kt
│   └── test/kotlin/com/everflow/llm/
│       ├── model/CompletionModelsTest.kt
│       ├── model/ToolChoiceTest.kt
│       ├── exception/LlmExceptionTest.kt
│       ├── manager/LlmManagerTest.kt
│       └── util/RetryHandlerTest.kt
│
├── everflow-tools/src/
│   ├── main/kotlin/com/everflow/tools/
│   │   ├── policy/DefaultPolicyChecker.kt
│   │   ├── schema/ParameterValidator.kt
│   │   ├── util/PathValidator.kt
│   │   ├── builtin/file/ReadTool.kt
│   │   ├── builtin/file/WriteTool.kt
│   │   ├── builtin/file/EditTool.kt
│   │   ├── builtin/file/GlobTool.kt
│   │   ├── builtin/search/GrepTool.kt
│   │   ├── builtin/shell/BashTool.kt
│   │   └── mcp/
│   │       ├── McpClient.kt
│   │       ├── StdioMcpClient.kt
│   │       ├── McpToolBridge.kt
│   │       ├── McpManager.kt
│   │       └── model/McpModels.kt
│   └── test/kotlin/com/everflow/tools/
│       ├── model/ToolParametersTest.kt
│       ├── registry/DefaultToolRegistryTest.kt
│       ├── registry/DefaultToolExecutorTest.kt
│       └── policy/DefaultPolicyCheckerTest.kt
│
├── everflow-skill/src/
│   ├── main/kotlin/com/everflow/skill/
│   │   ├── spec/SkillValidator.kt
│   │   ├── trigger/SkillTrigger.kt
│   │   ├── trigger/KeywordTrigger.kt
│   │   ├── trigger/GlobTrigger.kt
│   │   ├── trigger/AlwaysOnTrigger.kt
│   │   ├── discovery/WorkspaceSkillScanner.kt
│   │   ├── discovery/BundledSkillScanner.kt
│   │   ├── discovery/ManagedSkillScanner.kt
│   │   ├── builtin/BuiltinSkills.kt
│   │   └── mcp/SkillMcpBridge.kt
│   └── test/kotlin/com/everflow/skill/
│       ├── model/SkillModelsTest.kt
│       ├── parser/SkillMdParserTest.kt
│       ├── registry/DefaultSkillRegistryTest.kt
│       └── registry/DefaultSkillActivatorTest.kt
│
└── everflow-memory/src/
    ├── main/kotlin/com/everflow/memory/
    │   ├── store/InMemoryWisdomStore.kt
    │   ├── store/FileMemoryStore.kt
    │   └── store/FileWisdomStore.kt
    └── test/kotlin/com/everflow/memory/
        ├── model/MemoryModelsTest.kt
        ├── store/InMemoryMemoryStoreTest.kt
        └── store/InMemoryWisdomStoreTest.kt
```

### 依赖关系

```mermaid
graph TD
    LLM[everflow-llm] --> CORE[everflow-core]
    TOOLS[everflow-tools] --> CORE
    TOOLS --> LLM
    SKILL[everflow-skill] --> CORE
    SKILL --> TOOLS
    MEMORY[everflow-memory] --> CORE
    MEMORY --> LLM
```

## 组件与接口

### RetryHandler（everflow-llm/util）

```kotlin
package com.everflow.llm.util

/**
 * 指数退避重试处理器
 *
 * 延迟计算: delay = min(initialDelayMs * multiplier^attempt + jitter, maxDelayMs)
 */
class RetryHandler(
    private val maxRetries: Int = 3,
    private val initialDelayMs: Long = 1000,
    private val maxDelayMs: Long = 30000,
    private val backoffMultiplier: Double = 2.0,
) {
    init {
        require(maxRetries >= 0) { "maxRetries must be >= 0" }
        require(initialDelayMs > 0) { "initialDelayMs must be > 0" }
        require(maxDelayMs >= initialDelayMs) { "maxDelayMs must be >= initialDelayMs" }
        require(backoffMultiplier >= 1.0) { "backoffMultiplier must be >= 1.0" }
    }

    suspend fun <T> execute(
        isRetryable: (Throwable) -> Boolean = { true },
        operation: suspend () -> T,
    ): T {
        var lastException: Throwable? = null
        var currentDelay = initialDelayMs

        repeat(maxRetries + 1) { attempt ->
            try {
                return operation()
            } catch (e: Throwable) {
                lastException = e
                if (attempt >= maxRetries || !isRetryable(e)) throw e
                delay(currentDelay + Random.nextLong(0, maxOf(1, currentDelay / 4)))
                currentDelay = min((currentDelay * backoffMultiplier).toLong(), maxDelayMs)
            }
        }
        throw lastException!!
    }
}
```

### RateLimiter（everflow-llm/util）

```kotlin
package com.everflow.llm.util

/**
 * 令牌桶速率限制器
 */
class RateLimiter(
    private val permitsPerSecond: Double,
    private val burstCapacity: Int = 1,
) {
    init {
        require(permitsPerSecond > 0) { "permitsPerSecond must be > 0" }
        require(burstCapacity >= 1) { "burstCapacity must be >= 1" }
    }

    private val mutex = Mutex()
    private var availableTokens: Double = burstCapacity.toDouble()
    private var lastRefillTime: Long = System.nanoTime()

    suspend fun acquire() {
        mutex.withLock {
            refill()
            if (availableTokens < 1.0) {
                val waitMs = ((1.0 - availableTokens) / permitsPerSecond * 1000).toLong()
                delay(maxOf(1, waitMs))
                refill()
            }
            availableTokens -= 1.0
        }
    }

    private fun refill() {
        val now = System.nanoTime()
        val elapsed = (now - lastRefillTime) / 1_000_000_000.0
        availableTokens = minOf(burstCapacity.toDouble(), availableTokens + elapsed * permitsPerSecond)
        lastRefillTime = now
    }
}
```

### Models 常量与预定义模型信息（everflow-llm/model, provider/）

```kotlin
// everflow-llm/model/Models.kt
package com.everflow.llm.model

object Models {
    const val CLAUDE_OPUS_4 = "claude-opus-4-20250514"
    const val CLAUDE_SONNET_4 = "claude-sonnet-4-20250514"
    const val CLAUDE_HAIKU_4 = "claude-haiku-4-20250514"
    const val GPT_4O = "gpt-4o"
    const val GPT_4O_MINI = "gpt-4o-mini"
    const val GPT_4_TURBO = "gpt-4-turbo"
    const val GEMINI_2_FLASH = "gemini-2.0-flash"
    const val GEMINI_2_PRO = "gemini-2.0-pro"
}

// everflow-llm/provider/anthropic/AnthropicModels.kt
object AnthropicModels {
    val CLAUDE_OPUS_4 = ModelInfo(
        id = Models.CLAUDE_OPUS_4, provider = "anthropic",
        displayName = "Claude Opus 4",
        maxContextTokens = 200_000, maxOutputTokens = 32_000,
        supportsTools = true, supportsThinking = true,
    )
    val CLAUDE_SONNET_4 = ModelInfo(
        id = Models.CLAUDE_SONNET_4, provider = "anthropic",
        displayName = "Claude Sonnet 4",
        maxContextTokens = 200_000, maxOutputTokens = 16_000,
        supportsTools = true, supportsThinking = true,
    )
    val CLAUDE_HAIKU_4 = ModelInfo(
        id = Models.CLAUDE_HAIKU_4, provider = "anthropic",
        displayName = "Claude Haiku 4",
        maxContextTokens = 200_000, maxOutputTokens = 8_192,
        supportsTools = true, supportsThinking = false,
    )
    val all: List<ModelInfo> = listOf(CLAUDE_OPUS_4, CLAUDE_SONNET_4, CLAUDE_HAIKU_4)
}

// everflow-llm/provider/openai/OpenAIModels.kt
object OpenAIModels {
    val GPT_4O = ModelInfo(
        id = Models.GPT_4O, provider = "openai",
        displayName = "GPT-4o",
        maxContextTokens = 128_000, maxOutputTokens = 16_384,
        supportsTools = true,
    )
    val GPT_4O_MINI = ModelInfo(
        id = Models.GPT_4O_MINI, provider = "openai",
        displayName = "GPT-4o Mini",
        maxContextTokens = 128_000, maxOutputTokens = 16_384,
        supportsTools = true,
    )
    val all: List<ModelInfo> = listOf(GPT_4O, GPT_4O_MINI)
}
```

### LlmProviderConfig（everflow-llm/config）

```kotlin
data class LlmProviderConfig(
    val defaultProvider: String = "anthropic",
    val providers: Map<String, ProviderSettings> = emptyMap(),
)

data class ProviderSettings(
    val apiKey: String,
    val baseUrl: String? = null,
    val timeout: Long = 60_000,
    val maxRetries: Int = 3,
)
```

### DefaultPolicyChecker（everflow-tools/policy）

```kotlin
class DefaultPolicyChecker(
    private val globalPolicy: ToolPolicy = ToolPolicy(),
    private val agentPolicies: Map<String, ToolPolicy> = emptyMap(),
) : PolicyChecker {
    override fun check(toolName: String, agentId: String, arguments: Map<String, Any?>): PolicyDecision {
        val policy = agentPolicies[agentId] ?: globalPolicy
        if (toolName in policy.deniedTools) return PolicyDecision.Deny("denied by policy")
        if (toolName in policy.requireApprovalTools) return PolicyDecision.RequireApproval("requires approval")
        if (policy.allowedTools.isNotEmpty() && toolName !in policy.allowedTools)
            return PolicyDecision.Deny("not in allowed list")
        return PolicyDecision.Allow
    }
}
```

### ParameterValidator（everflow-tools/schema）

```kotlin
object ParameterValidator {
    fun validate(params: ToolParameters, args: Map<String, Any?>): ValidationResult {
        val errors = mutableListOf<String>()
        // 检查必需参数存在性
        for (name in params.required) {
            if (!args.containsKey(name) || args[name] == null) {
                errors.add("Missing required parameter: $name")
            }
        }
        // 检查枚举值合法性
        for ((name, def) in params.properties) {
            val value = args[name] ?: continue
            if (def.enum != null && value.toString() !in def.enum) {
                errors.add("Invalid enum value for $name: $value. Allowed: ${def.enum}")
            }
        }
        return if (errors.isEmpty()) ValidationResult.Valid else ValidationResult.Invalid(errors)
    }
}
```

### PathValidator（everflow-tools/util）

```kotlin
object PathValidator {
    fun isAllowed(path: String, restrictions: PathRestrictions): Boolean {
        val normalized = java.nio.file.Paths.get(path).normalize().toString()
        for (pattern in restrictions.deniedPatterns) {
            if (Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(normalized)) return false
        }
        if (restrictions.allowedPaths.isNotEmpty()) {
            return restrictions.allowedPaths.any { normalized.startsWith(it) }
        }
        return true
    }
}
```

### 内置工具（everflow-tools/builtin）

所有内置工具实现 `Tool` 接口，使用 `ToolParameters` DSL 定义参数。

**ReadTool**: 读取文件内容，支持 offset/limit 行范围，输出带行号前缀。

```kotlin
class ReadTool : Tool {
    override val name = "read"
    override val category = ToolCategory.FILE
    override val parameters = toolParameters {
        string("path", "文件路径") { required() }
        integer("offset", "起始行号（从1开始）")
        integer("limit", "读取行数")
    }
    // execute: 读取文件 → 按行切片 → 添加行号前缀 → 返回 Success
    // 文件不存在 → 返回 Error
}
```

**WriteTool**: 创建或覆盖文件，自动创建父目录。

```kotlin
class WriteTool : Tool {
    override val name = "write"
    override val category = ToolCategory.FILE
    override val parameters = toolParameters {
        string("path", "文件路径") { required() }
        string("content", "文件内容") { required() }
    }
    // execute: 创建父目录 → 写入内容 → 返回 Success
}
```

**EditTool**: 精确字符串替换。old_string 必须唯一（除非 replace_all=true）。

```kotlin
class EditTool : Tool {
    override val name = "edit"
    override val category = ToolCategory.FILE
    override val parameters = toolParameters {
        string("path", "文件路径") { required() }
        string("old_string", "要替换的字符串") { required() }
        string("new_string", "替换后的字符串") { required() }
        boolean("replace_all", "是否替换所有匹配")
    }
    // execute: 读取文件 → 检查 old_string 出现次数 → 替换 → 写回 → 返回 Success
    // old_string 不存在 → Error; 多次出现且非 replace_all → Error
}
```

**GlobTool**: 使用 `java.nio.file.PathMatcher` 按 glob 模式搜索文件。

```kotlin
class GlobTool : Tool {
    override val name = "glob"
    override val category = ToolCategory.FILE
    override val parameters = toolParameters {
        string("pattern", "Glob 模式") { required() }
        string("path", "搜索根目录")
    }
}
```

**GrepTool**: 使用 `Regex` 按正则搜索文件内容，返回 `file:line:content` 格式。

```kotlin
class GrepTool : Tool {
    override val name = "grep"
    override val category = ToolCategory.SEARCH
    override val parameters = toolParameters {
        string("pattern", "正则表达式") { required() }
        string("path", "搜索目录")
        string("include", "文件名 glob 过滤")
    }
}
```

**BashTool**: 执行 Shell 命令。内置危险命令模式检测，可配置 allowDangerous。

```kotlin
class BashTool(
    private val dangerousPatterns: List<Regex> = DEFAULT_DANGEROUS_PATTERNS,
    private val allowDangerous: Boolean = false,
    private val defaultTimeoutMs: Long = 30_000,
) : Tool {
    override val name = "bash"
    override val category = ToolCategory.SHELL
    override val parameters = toolParameters {
        string("command", "Shell 命令") { required() }
        string("working_directory", "工作目录")
        integer("timeout_ms", "超时毫秒数")
    }

    companion object {
        val DEFAULT_DANGEROUS_PATTERNS = listOf(
            Regex("""rm\s+-rf\s+/"""),
            Regex("""mkfs"""),
            Regex(""":\(\)\{.*\|.*&\s*\}"""),  // fork bomb
            Regex("""dd\s+.*of=/dev/"""),
            Regex("""chmod\s+-R\s+777\s+/"""),
        )
    }
    // execute: 检查危险命令 → ProcessBuilder 执行 → withTimeoutOrNull → 返回结果
}
```

### 触发器匹配器（everflow-skill/trigger）

```kotlin
interface SkillTrigger {
    fun matches(input: String): Boolean
}

class KeywordTrigger(private val keyword: String) : SkillTrigger {
    override fun matches(input: String) = input.contains(keyword, ignoreCase = true)
}

class GlobTrigger(private val pattern: String) : SkillTrigger {
    private val regex: Regex by lazy {
        pattern.replace(".", "\\.").replace("**/", "(.*/)?")
            .replace("*", "[^/]*").replace("?", "[^/]").let { Regex(it) }
    }
    override fun matches(input: String) = regex.containsMatchIn(input)
}

class AlwaysOnTrigger : SkillTrigger {
    override fun matches(input: String) = true
}
```

### SkillValidator（everflow-skill/spec）

```kotlin
object SkillValidator {
    private val NAME_PATTERN = Regex("^[a-z][a-z0-9-]*[a-z0-9]$")

    fun validate(name: String?, description: String?): List<String> {
        val errors = mutableListOf<String>()
        // name 校验
        if (name.isNullOrBlank()) {
            errors.add("name must not be blank")
        } else {
            if (name.length > 64) errors.add("name must not exceed 64 characters")
            if (!NAME_PATTERN.matches(name) && name.length > 1) errors.add("name must match pattern: lowercase letters, digits, hyphens; start with letter, end with letter/digit")
            if (name.length == 1 && !name[0].isLetter()) errors.add("single-char name must be a letter")
            if (name.endsWith("-")) errors.add("name must not end with hyphen")
            if (name.contains("--")) errors.add("name must not contain consecutive hyphens")
        }
        // description 校验
        if (description.isNullOrBlank()) {
            errors.add("description must not be blank")
        } else if (description.length > 1024) {
            errors.add("description must not exceed 1024 characters")
        }
        return errors
    }
}
```

### 技能发现扫描器（everflow-skill/discovery）

- **WorkspaceSkillScanner**: 扫描 `{workspace}/.everflow/skills/*/SKILL.md`，使用 SkillMdParser 解析，source=WORKSPACE
- **BundledSkillScanner**: 直接返回 `BuiltinSkills.all()`
- **ManagedSkillScanner**: 扫描 `{installDir}/*/SKILL.md`，source=MANAGED

```kotlin
class WorkspaceSkillScanner(private val workspacePath: String) : SkillScanner {
    override suspend fun scan(): List<Skill> {
        val skillsDir = Paths.get(workspacePath, ".everflow", "skills")
        if (!Files.exists(skillsDir)) return emptyList()
        return Files.list(skillsDir)
            .filter { Files.isDirectory(it) }
            .map { it.resolve("SKILL.md") }
            .filter { Files.exists(it) }
            .map { SkillMdParser.parse(Files.readString(it), SkillSource.WORKSPACE) }
            .filter { it.isSuccess }
            .map { it.getOrThrow() }
            .toList()
    }
}

class BundledSkillScanner : SkillScanner {
    override suspend fun scan(): List<Skill> = BuiltinSkills.all()
}

class ManagedSkillScanner(private val installDir: String) : SkillScanner {
    override suspend fun scan(): List<Skill> {
        val dir = Paths.get(installDir)
        if (!Files.exists(dir)) return emptyList()
        // 类似 WorkspaceSkillScanner，source=MANAGED
    }
}
```

### BuiltinSkills（everflow-skill/builtin）

```kotlin
object BuiltinSkills {
    fun all(): List<Skill> = listOf(
        gitMaster(), codeReview(), frontendDesign(),
        springBoot(), docWriting(), testExpert(),
    )

    private fun gitMaster() = Skill(
        name = "git-master", description = "Git 版本控制专家",
        source = SkillSource.BUNDLED,
        triggers = listOf(SkillTriggerConfig(TriggerType.KEYWORD, "git"),
                          SkillTriggerConfig(TriggerType.GLOB, "**/.gitignore")),
        instructions = "你是 Git 版本控制专家..."
    )
    // 其他技能类似定义
}
```

### SkillMcpBridge（everflow-skill/mcp）

```kotlin
class SkillMcpBridge(private val mcpClientFactory: (McpServerRef) -> McpClient) {
    private val activeServers = ConcurrentHashMap<String, McpClient>()

    suspend fun startServer(name: String, ref: McpServerRef): List<Tool> {
        val client = mcpClientFactory(ref)
        client.initialize()
        activeServers[name] = client
        val tools = client.listTools()
        return tools.map { McpToolBridge(client, it) }
    }

    suspend fun stopServer(name: String) {
        activeServers.remove(name)?.close()
    }

    fun getActiveServers(): Map<String, McpClient> = activeServers.toMap()
}
```

### InMemoryWisdomStore（everflow-memory/store）

```kotlin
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
```

### FileMemoryStore（everflow-memory/store）

```kotlin
class FileMemoryStore(private val basePath: String) : MemoryStore {
    private val metadataDir = "$basePath/.metadata"
    // save: 生成 ID → 写入日期目录 Markdown 文件 → 保存 JSON 元数据
    // search: 遍历元数据 JSON → 关键词匹配 → 按分数排序
    // cleanup: 遍历元数据 → 删除过期条目
    // 日期路径格式: {basePath}/2024/01/15/entries.md
    // 元数据格式: {basePath}/.metadata/{id}.json
}
```

### FileWisdomStore（everflow-memory/store）

```kotlin
class FileWisdomStore(private val basePath: String) : WisdomStore {
    private val cache = mutableListOf<WisdomEntry>()
    private val wisdomFile = "$basePath/wisdom.json"

    // 构造时从 wisdom.json 加载（如果存在）
    // save: 添加到 cache → 持久化到 wisdom.json
    // search: 在 cache 中关键词匹配
    // list: 在 cache 中按分类过滤
    // 持久化: kotlinx.serialization JSON 编码整个列表
}
```

### MCP 集成（everflow-tools/mcp）

```kotlin
// McpClient 接口
interface McpClient {
    val serverName: String
    val isConnected: Boolean
    suspend fun initialize(): McpInitResult
    suspend fun listTools(): List<McpTool>
    suspend fun callTool(name: String, arguments: JsonElement): McpToolResult
    suspend fun close()
}

// StdioMcpClient — 通过 stdio 与 MCP 服务器进程通信
class StdioMcpClient(
    override val serverName: String,
    private val command: List<String>,
    private val workingDir: String? = null,
    private val env: Map<String, String> = emptyMap(),
) : McpClient {
    // initialize: ProcessBuilder 启动进程 → JSON-RPC initialize 握手
    // listTools: JSON-RPC tools/list
    // callTool: JSON-RPC tools/call
    // 内部: pendingRequests: ConcurrentHashMap<String, CompletableDeferred<McpResponse>>
    // 后台协程读取 stdout 并分发响应
}

// McpToolBridge — 将 MCP 工具转为 Everflow Tool
class McpToolBridge(private val client: McpClient, private val mcpTool: McpTool) : Tool {
    override val name = "${client.serverName}__${mcpTool.name}"
    override val category = ToolCategory.OTHER
    // execute: 将 arguments 转为 JsonElement → client.callTool → 转为 ToolResult
}

// McpManager — 管理多个 MCP 服务器连接
class McpManager(
    private val toolRegistry: ToolRegistry,
) : AbstractLifecycle() {
    private val clients = ConcurrentHashMap<String, McpClient>()
    // start: 连接所有配置的服务器 + 同步工具
    // stop: 关闭所有连接
    // addServer/removeServer: 动态管理
}

// MCP 数据模型
data class McpRequest(val jsonrpc: String = "2.0", val id: String, val method: String, val params: JsonElement?)
data class McpResponse(val jsonrpc: String = "2.0", val id: String, val result: JsonElement?, val error: McpError?)
data class McpError(val code: Int, val message: String, val data: JsonElement? = null)
data class McpTool(val name: String, val description: String, val inputSchema: JsonElement)
data class McpToolResult(val content: List<McpContent>, val isError: Boolean = false)
data class McpContent(val type: String, val text: String? = null)
data class McpInitResult(val protocolVersion: String, val serverName: String, val serverVersion: String)
```

## 数据模型

本设计不引入新的核心数据模型。所有核心数据模型已在 P0 规格中定义并实现（CompletionRequest、ToolDefinition、Skill、MemoryEntry、WisdomEntry 等）。新增组件均操作已有数据模型。

MCP 集成引入的数据模型（McpRequest、McpResponse、McpTool 等）为 MCP 协议的 JSON-RPC 传输层模型，不属于核心领域模型。

## 正确性属性

*正确性属性是系统在所有合法执行中应保持为真的特征或行为——本质上是关于系统应该做什么的形式化陈述。属性是人类可读规格与机器可验证正确性保证之间的桥梁。*

以下属性从 Property 18 开始编号（Property 1-17 已在 P0 规格中定义）。

### Property 18: CompletionRequest 构造不变量

*对任意* model 字符串、messages 列表、temperature 和 maxTokens 值，当 model 非空且 messages 非空且 temperature 在 [0, 2] 范围内（或为 null）且 maxTokens > 0（或为 null）时，CompletionRequest 应成功创建；否则应抛出 IllegalArgumentException。

**验证: 需求 1.1, 1.2**

### Property 19: ToolChoice JSON round-trip

*对任意* ToolChoice 实例（Auto、None、Required、Specific(name)），JSON 序列化后再反序列化应产生与原始实例等价的对象。

**验证: 需求 1.3**

### Property 20: LlmManager 注册/注销一致性

*对任意* LlmProvider 实例和名称，注册后按名称查找应返回同一实例；注销后按名称查找应抛出 NotFoundException。

**验证: 需求 1.7, 1.9**

### Property 21: ToolParameters DSL 构建一致性

*对任意* 参数定义集合（名称、类型、描述、是否必需），通过 DSL 构建 ToolParameters 后，toJsonSchema() 的 properties 应与原始定义一一对应，required 列表应仅包含标记为必需的参数名，toToolDefinition() 应生成正确的 ToolDefinition。

**验证: 需求 2.1, 2.2, 2.3**

### Property 22: DefaultToolRegistry 注册/查找一致性

*对任意* Tool 实例，注册后按名称查找应返回该工具；注册同名工具应覆盖旧工具，查找返回新工具。

**验证: 需求 2.4, 2.5**

### Property 23: DefaultToolExecutor 策略执行一致性

*对任意* 工具和策略配置，当 PolicyChecker 返回 Deny 时工具不应被执行（返回 Error）；当返回 Allow 且参数合法时工具应被执行并返回结果。

**验证: 需求 2.7, 2.8**

### Property 24: SkillMdParser/Printer round-trip

*对任意* 合法 Skill 对象，通过 SkillMdPrinter 打印为 SKILL.md 格式再通过 SkillMdParser 解析，应产生与原始 Skill 在 name、description、source、triggers 字段上等价的对象。

**验证: 需求 3.5**

### Property 25: DefaultSkillRegistry 优先级覆盖规则

*对任意* 两个同名 Skill，当新技能来源优先级 >= 已有技能时，注册后查找应返回新技能；当新技能优先级 < 已有技能时，应保留原有技能。

**验证: 需求 3.6, 3.7**

### Property 26: DefaultSkillActivator activate/deactivate round-trip

*对任意* 已注册的技能名称，激活后该技能应出现在 getActiveSkills() 中；随后停用该技能，该技能应从 getActiveSkills() 中移除。

**验证: 需求 3.8, 3.9**

### Property 27: MemoryEntry JSON round-trip

*对任意* 合法 MemoryEntry 对象，JSON 序列化后再反序列化应产生与原始对象等价的实例。

**验证: 需求 4.2**

### Property 28: InMemoryMemoryStore CRUD 一致性

*对任意* MemoryEntry，保存后按 ID 查找应返回内容一致的条目；更新内容后查找应返回新内容；删除后查找应返回 null。

**验证: 需求 4.3, 4.6, 4.7**

### Property 29: InMemoryMemoryStore 搜索排序不变量

*对任意* InMemoryMemoryStore 中的条目集合和搜索查询，返回的 SearchResult 列表应按 score 降序排列。

**验证: 需求 4.4**

### Property 30: InMemoryMemoryStore cleanup 正确性

*对任意* InMemoryMemoryStore 中的条目集合和时间阈值，cleanup 后所有 updatedAt 早于阈值的条目应被删除，其余条目应保留。

**验证: 需求 4.5**

### Property 31: RetryHandler 重试行为正确性

*对任意* maxRetries 值和操作序列，如果操作在第 K 次（K <= maxRetries+1）成功，RetryHandler 应返回该次结果；如果所有尝试都失败，应抛出最后一次异常；如果异常被判定为不可重试，应立即抛出不再重试。

**验证: 需求 5.2, 5.3, 5.4, 5.5**

### Property 32: DefaultPolicyChecker 策略决策正确性

*对任意* 工具名称和 ToolPolicy 配置，deniedTools 中的工具应返回 Deny；requireApprovalTools 中的工具（不在 deniedTools 中）应返回 RequireApproval；allowedTools 非空时不在其中的工具应返回 Deny；其余应返回 Allow。Agent 策略应优先于全局策略。

**验证: 需求 9.2, 9.3, 9.4, 9.5, 9.6**

### Property 33: ParameterValidator 校验正确性

*对任意* ToolParameters 定义和输入参数映射，当必需参数缺失时应返回 Invalid；当枚举值不合法时应返回 Invalid；当所有参数合法时应返回 Valid。

**验证: 需求 10.2, 10.3, 10.4**

### Property 34: PathValidator 路径校验正确性

*对任意* 文件路径和 PathRestrictions 配置，匹配 deniedPatterns 的路径应返回 false；allowedPaths 非空时不在前缀下的路径应返回 false；allowedPaths 为空且不匹配 denied 的路径应返回 true。

**验证: 需求 11.2, 11.3, 11.4**

### Property 35: EditTool 字符串替换正确性

*对任意* 文件内容和在内容中恰好出现一次的子串，EditTool 替换后文件应包含新串且不包含旧串，文件其余部分不变。

**验证: 需求 12.4**

### Property 36: BashTool 危险命令拦截

*对任意* 匹配内置危险模式的命令字符串，当 allowDangerous 为 false 时，BashTool 应返回 ToolResult.Error 而不执行命令。

**验证: 需求 13.2**

### Property 37: SkillValidator 校验正确性

*对任意* name 和 description 字符串，当 name 符合模式（小写字母开头、仅含小写字母/数字/连字符、不以-结尾、不含--、<=64字符）且 description 非空且 <=1024 字符时，validate 应返回空错误列表；否则应返回非空错误列表。

**验证: 需求 14.1, 14.2, 14.3, 14.4, 14.5**

### Property 38: KeywordTrigger 匹配正确性

*对任意* 关键词和输入文本，当输入文本包含该关键词（不区分大小写）时 matches 应返回 true；否则返回 false。

**验证: 需求 15.1, 15.2, 15.3**

### Property 39: AlwaysOnTrigger 始终匹配

*对任意* 输入文本，AlwaysOnTrigger.matches 应始终返回 true。

**验证: 需求 15.6**

### Property 40: BuiltinSkills 不变量

*对* BuiltinSkills.all() 返回的技能列表，所有技能名称应全部唯一，且每个技能的 name 非空、description 非空、source 为 BUNDLED、triggers 非空。

**验证: 需求 17.1, 17.2, 17.3, 17.4**

### Property 41: InMemoryWisdomStore save/get 一致性

*对任意* 合法 WisdomEntry（id 为空或非空），保存后按返回的 ID 查找应返回内容一致的条目。

**验证: 需求 20.2, 20.3**

### Property 42: InMemoryWisdomStore 搜索正确性

*对任意* InMemoryWisdomStore 中的条目集合和查询词，搜索结果应仅包含内容含查询词的条目。

**验证: 需求 20.4**

### Property 43: InMemoryWisdomStore 分类过滤正确性

*对任意* InMemoryWisdomStore 中的条目集合和分类，按分类列出的结果应仅包含匹配分类的条目。

**验证: 需求 20.5**

### Property 44: FileWisdomStore round-trip

*对任意* 合法 WisdomEntry 列表，保存到 FileWisdomStore 后重新加载应产生等价的列表。

**验证: 需求 21.7**

## 错误处理

- **重试耗尽**: RetryHandler 抛出最后一次异常，调用方可捕获处理
- **工具执行错误**: 所有内置工具在异常时返回 ToolResult.Error，不抛出异常
- **危险命令**: BashTool 根据 DangerousOperationsConfig 决定拦截或允许
- **技能解析错误**: SkillMdParser 解析失败返回 Result.failure
- **MCP 通信错误**: StdioMcpClient 在超时或进程退出时抛出异常
- **文件存储错误**: FileMemoryStore/FileWisdomStore 在 IO 异常时记录日志并返回空结果
- **参数校验错误**: ParameterValidator 返回 ValidationResult.Invalid 携带错误列表
- **路径校验错误**: PathValidator 返回 false，调用方决定处理方式

## 测试策略

### 测试框架

- **单元测试**: Kotest FunSpec，中文测试名
- **属性测试**: kotest-property（Arb 生成器），每个属性最少 100 次迭代
- **Mock**: MockK 用于模拟外部依赖（LlmProvider、文件系统）
- **临时目录**: 文件相关测试使用 `@TempDir` 或 Kotest 的 `tempdir()` 扩展

### 属性测试标注格式

```kotlin
// Feature: everflow-phase1-completion, Property N: {属性描述}
```

### 测试组织

每个模块的测试文件与实现文件对应：
- 单元测试验证具体示例、边界条件、错误处理
- 属性测试验证通用属性（round-trip、不变量、幂等性等）
- 两者互补：单元测试捕获具体 bug，属性测试验证通用正确性

### 属性测试库

使用 `kotest-property` 库，配置每个属性测试最少 100 次迭代。每个正确性属性对应一个独立的属性测试函数。

### 构建命令

```bash
export JAVA_HOME=~/.sdkman/candidates/java/21.0.2-tem && ./gradlew test
```
