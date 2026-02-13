# Design Document: Everflow Phase 1 — LLM与工具基础

## Overview

本设计文档覆盖 Everflow Phase 1 的 4 个新 Gradle 模块的核心接口、数据模型和基础实现。聚焦 P0 优先级：建立所有模块的类型系统和接口契约，提供内存级基础实现，不包含外部 HTTP 集成。

### 模块依赖关系

```mermaid
graph TD
    A[everflow-core] --> B[everflow-llm]
    A --> C[everflow-tools]
    A --> D[everflow-skill]
    A --> E[everflow-memory]
    B --> C
    C -.->|compileOnly| D
    B -.->|compileOnly| E
```

### 设计原则

- **DDD 架构**：每个模块对应一个限界上下文，包内按 api/model/exception/impl 组织
- **框架无关**：主代码零框架依赖，纯 Kotlin + kotlinx 生态
- **接口驱动**：所有核心能力通过接口定义，实现可替换
- **值对象不可变**：所有 data class 使用 val，init 块做防御性校验
- **线程安全**：共享可变状态使用 ConcurrentHashMap、@Volatile、@Synchronized

## Architecture

### 模块结构

```
version1/
├── everflow-core/          # Phase 0（已完成）
├── everflow-llm/           # LLM 提供者抽象
│   └── src/main/kotlin/com/everflow/llm/
│       ├── api/            # LlmProvider, EmbeddingProvider 接口
│       ├── model/          # CompletionRequest/Response, ToolDefinition 等值对象
│       ├── exception/      # LlmException 层次
│       └── manager/        # LlmManager 实现
├── everflow-tools/         # 工具注册与执行
│   └── src/main/kotlin/com/everflow/tools/
│       ├── api/            # Tool, ToolRegistry, ToolExecutor 接口
│       ├── model/          # ToolResult, ToolCategory, ToolParameters 等
│       ├── policy/         # ToolPolicy, PolicyChecker
│       └── registry/       # DefaultToolRegistry, DefaultToolExecutor 实现
├── everflow-skill/         # 技能发现与激活
│   └── src/main/kotlin/com/everflow/skill/
│       ├── api/            # SkillRegistry, SkillActivator, SkillScanner 接口
│       ├── model/          # Skill, SkillSource, SkillTriggerConfig 等
│       ├── parser/         # SkillMdParser, SkillMdPrinter
│       └── registry/       # DefaultSkillRegistry, DefaultSkillActivator 实现
└── everflow-memory/        # 记忆存储与检索
    └── src/main/kotlin/com/everflow/memory/
        ├── api/            # MemoryStore, WisdomStore, DocumentRetriever 接口
        ├── model/          # MemoryEntry, WisdomEntry, SearchResult 等
        └── store/          # FileMemoryStore, FileWisdomStore 基础实现
```

### 构建配置

libs.versions.toml 新增：

```toml
[versions]
ktor = "3.1.3"

[libraries]
ktor-client-core = { module = "io.ktor:ktor-client-core", version.ref = "ktor" }
ktor-client-cio = { module = "io.ktor:ktor-client-cio", version.ref = "ktor" }
ktor-client-content-negotiation = { module = "io.ktor:ktor-client-content-negotiation", version.ref = "ktor" }
ktor-serialization-json = { module = "io.ktor:ktor-serialization-kotlinx-json", version.ref = "ktor" }
ktor-client-logging = { module = "io.ktor:ktor-client-logging", version.ref = "ktor" }
```

settings.gradle.kts 更新：

```kotlin
include(
    "everflow-core",
    "everflow-llm",
    "everflow-tools",
    "everflow-skill",
    "everflow-memory"
)
```

## Components and Interfaces

### Module: everflow-llm

#### LlmProvider 接口

```kotlin
package com.everflow.llm.api

/**
 * LLM 提供者接口 — 端口
 *
 * 定义与 LLM 服务交互的核心操作。
 * 框架无关，所有实现通过 PluginManifest 注册。
 */
interface LlmProvider {
    /** 提供者名称（如 "anthropic", "openai"） */
    val name: String

    /** 同步补全 */
    suspend fun complete(request: CompletionRequest): CompletionResponse

    /** 流式补全 */
    fun stream(request: CompletionRequest): Flow<CompletionChunk>

    /** 估算 token 数量 */
    suspend fun countTokens(messages: List<Message>, model: String): Int
}

/**
 * 支持工具调用的 LLM 提供者
 */
interface ToolCallableLlmProvider : LlmProvider {
    /** 工具调用能力描述 */
    val capabilities: ToolCallCapabilities
}

/**
 * 嵌入模型提供者接口
 */
interface EmbeddingProvider {
    val name: String
    suspend fun embed(text: String): FloatArray
    suspend fun embedBatch(texts: List<String>): List<FloatArray>
    fun similarity(a: FloatArray, b: FloatArray): Double
}
```

#### LlmManager

```kotlin
package com.everflow.llm.manager

/**
 * LLM 管理器 — 管理多个 LLM 提供者
 *
 * 提供统一的提供者注册、查找和路由能力。
 * 实现 Lifecycle 接口，支持启动/停止管理。
 */
class LlmManager(
    private val defaultProviderName: String = "anthropic"
) : AbstractLifecycle() {

    private val providers = ConcurrentHashMap<String, LlmProvider>()

    fun registerProvider(name: String, provider: LlmProvider)
    fun unregisterProvider(name: String)
    fun getProvider(name: String): LlmProvider
    fun getDefaultProvider(): LlmProvider
    fun listProviders(): Map<String, LlmProvider>

    override suspend fun doStart() { /* 初始化已注册的提供者 */ }
    override suspend fun doStop() { /* 清理资源 */ }
}
```

### Module: everflow-tools

#### Tool 接口

```kotlin
package com.everflow.tools.api

/**
 * 工具接口 — 端口
 *
 * 所有工具的统一抽象。工具是 Agent 与外部世界交互的桥梁。
 */
interface Tool {
    val name: String
    val description: String
    val category: ToolCategory
    val parameters: ToolParameters

    /** 执行工具 */
    suspend fun execute(arguments: Map<String, Any?>): ToolResult

    /** 验证参数 */
    fun validate(arguments: Map<String, Any?>): ValidationResult
}
```

#### ToolRegistry 与 ToolExecutor

```kotlin
package com.everflow.tools.api

/**
 * 工具注册表 — 管理工具的注册与查找
 */
interface ToolRegistry {
    fun register(tool: Tool)
    fun unregister(name: String)
    fun get(name: String): Tool?
    fun list(): List<Tool>
    fun listByCategory(category: ToolCategory): List<Tool>
}

/**
 * 工具执行器 — 执行工具并检查策略
 */
interface ToolExecutor {
    suspend fun execute(
        toolName: String,
        arguments: Map<String, Any?>,
        agentId: String
    ): ToolResult
}
```

#### PolicyChecker

```kotlin
package com.everflow.tools.policy

/**
 * 策略检查器 — 检查工具执行权限
 */
interface PolicyChecker {
    fun check(
        toolName: String,
        agentId: String,
        arguments: Map<String, Any?>
    ): PolicyDecision
}
```

### Module: everflow-skill

#### SkillRegistry 与 SkillActivator

```kotlin
package com.everflow.skill.api

/**
 * 技能注册表 — 管理技能的注册与发现
 */
interface SkillRegistry {
    fun register(skill: Skill)
    fun unregister(name: String)
    fun get(name: String): Skill?
    fun list(): List<Skill>
    fun findByTrigger(context: String): List<Skill>
}

/**
 * 技能激活器 — 管理技能的激活与停用
 */
interface SkillActivator {
    suspend fun activate(skillName: String, reason: ActivationReason): SkillActivation
    suspend fun deactivate(skillName: String)
    fun getActiveSkills(): List<SkillActivation>
}

/**
 * 技能扫描器 — 从不同来源发现技能
 */
interface SkillScanner {
    suspend fun scan(): List<Skill>
}
```

#### SkillMdParser

```kotlin
package com.everflow.skill.parser

/**
 * SKILL.md 解析器
 *
 * 解析 YAML frontmatter + markdown body 格式的技能定义文件。
 * 格式：
 * ```
 * ---
 * name: skill-name
 * description: 技能描述
 * triggers:
 *   - type: KEYWORD
 *     pattern: "关键词"
 * ---
 * # 技能指令内容（markdown body）
 * ```
 */
object SkillMdParser {
    fun parse(content: String): Result<Skill>
}

/**
 * SKILL.md 格式化输出器
 */
object SkillMdPrinter {
    fun print(skill: Skill): String
}
```

### Module: everflow-memory

#### MemoryStore

```kotlin
package com.everflow.memory.api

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

/**
 * 智慧存储接口
 */
interface WisdomStore {
    suspend fun save(entry: WisdomEntry): String
    suspend fun get(id: String): WisdomEntry?
    suspend fun search(query: String, category: WisdomCategory? = null, limit: Int = 10): List<WisdomEntry>
    suspend fun list(category: WisdomCategory? = null, limit: Int = 50): List<WisdomEntry>
}

/**
 * 文档检索器接口
 */
interface DocumentRetriever {
    suspend fun retrieve(query: String, limit: Int = 10): List<RetrievalResult>
    suspend fun getStatus(): IndexStatus
}
```

#### MemoryManager

```kotlin
package com.everflow.memory

/**
 * 记忆管理器 — 统一访问入口
 */
class MemoryManager(
    val memoryStore: MemoryStore,
    val documentRetriever: DocumentRetriever? = null,
    val wisdomStore: WisdomStore? = null
) : AbstractLifecycle() {

    override suspend fun doStart() { /* 初始化存储 */ }
    override suspend fun doStop() { /* 清理资源 */ }
}
```



## Data Models

### everflow-llm 值对象

```kotlin
package com.everflow.llm.model

@Serializable
data class CompletionRequest(
    val model: String,
    val messages: List<Message>,
    val temperature: Double? = null,
    val maxTokens: Int? = null,
    val stopSequences: List<String> = emptyList(),
    val tools: List<ToolDefinition> = emptyList(),
    val toolChoice: ToolChoice? = null,
    val thinkingConfig: ThinkingConfig? = null,
    val systemPrompt: String? = null,
) {
    init {
        require(model.isNotBlank()) { "model must not be blank" }
        require(messages.isNotEmpty()) { "messages must not be empty" }
        temperature?.let { require(it in 0.0..2.0) { "temperature must be in [0.0, 2.0]" } }
        maxTokens?.let { require(it > 0) { "maxTokens must be positive" } }
    }
}

@Serializable
data class CompletionResponse(
    val content: String,
    val stopReason: StopReason,
    val tokenUsage: TokenUsage,
    val model: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val thinkingContent: String? = null,
)

@Serializable
data class CompletionChunk(
    val content: String? = null,
    val stopReason: StopReason? = null,
    val tokenUsage: TokenUsage? = null,
    val toolCalls: List<ToolCall>? = null,
)

@Serializable
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonSchema,
) {
    init {
        require(name.isNotBlank()) { "Tool name must not be blank" }
    }
}

@Serializable
data class JsonSchema(
    val type: String = "object",
    val properties: Map<String, PropertySchema> = emptyMap(),
    val required: List<String> = emptyList(),
    val description: String? = null,
)

@Serializable
data class PropertySchema(
    val type: String,
    val description: String? = null,
    val enum: List<String>? = null,
    val items: PropertySchema? = null,
    val default: String? = null,
)

@Serializable
sealed interface ToolChoice {
    @Serializable @SerialName("auto")
    data object Auto : ToolChoice
    @Serializable @SerialName("none")
    data object None : ToolChoice
    @Serializable @SerialName("required")
    data object Required : ToolChoice
    @Serializable @SerialName("specific")
    data class Specific(val toolName: String) : ToolChoice
}

@Serializable
enum class StopReason {
    @SerialName("stop") STOP,
    @SerialName("max_tokens") MAX_TOKENS,
    @SerialName("tool_call") TOOL_CALL,
    @SerialName("content_filter") CONTENT_FILTER,
}

@Serializable
data class ThinkingConfig(
    val enabled: Boolean = false,
    val budgetTokens: Int? = null,
) {
    init {
        budgetTokens?.let { require(it > 0) { "budgetTokens must be positive" } }
    }
}

@Serializable
data class ModelInfo(
    val id: String,
    val provider: String,
    val displayName: String,
    val maxContextTokens: Int,
    val maxOutputTokens: Int,
    val supportsTools: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsThinking: Boolean = false,
)

@Serializable
data class ToolCallCapabilities(
    val supportsParallelCalls: Boolean = false,
    val maxToolsPerRequest: Int = 64,
    val supportedToolTypes: Set<String> = emptySet(),
)
```

### everflow-tools 值对象

```kotlin
package com.everflow.tools.model

@Serializable
enum class ToolCategory {
    FILE, SEARCH, SHELL, WEB, LSP, AGENT, GIT, SKILL, OTHER
}

@Serializable
sealed interface ToolResult {
    @Serializable
    data class Success(
        val output: String,
        val metadata: Map<String, String> = emptyMap(),
    ) : ToolResult

    @Serializable
    data class Error(
        val error: String,
        val code: String? = null,
    ) : ToolResult

    @Serializable
    data class NeedsApproval(
        val reason: String,
        val tool: String,
    ) : ToolResult
}

sealed interface ValidationResult {
    data object Valid : ValidationResult
    data class Invalid(val errors: List<String>) : ValidationResult
}

sealed interface PolicyDecision {
    data object Allow : PolicyDecision
    data class Deny(val reason: String) : PolicyDecision
    data class RequireApproval(val reason: String) : PolicyDecision
}

@Serializable
data class ToolPolicy(
    val allowedTools: Set<String> = emptySet(),
    val deniedTools: Set<String> = emptySet(),
    val requireApprovalTools: Set<String> = emptySet(),
    val pathRestrictions: PathRestrictions? = null,
    val dangerousOps: DangerousOperationsConfig? = null,
)

@Serializable
data class PathRestrictions(
    val allowedPaths: List<String> = emptyList(),
    val deniedPatterns: List<String> = emptyList(),
)

@Serializable
data class DangerousOperationsConfig(
    val allowDangerous: Boolean = false,
    val requireConfirmation: Boolean = true,
    val patterns: List<String> = emptyList(),
)
```

#### ToolParameters DSL

```kotlin
package com.everflow.tools.model

/**
 * 工具参数定义 — 值对象
 */
data class ToolParameters(
    val properties: Map<String, ParameterDef> = emptyMap(),
    val required: List<String> = emptyList(),
) {
    /** 转换为 JsonSchema */
    fun toJsonSchema(): JsonSchema

    /** 转换为 ToolDefinition */
    fun toToolDefinition(name: String, description: String): ToolDefinition
}

data class ParameterDef(
    val type: String,
    val description: String,
    val enum: List<String>? = null,
    val items: ParameterDef? = null,
    val default: String? = null,
)

/**
 * ToolParameters DSL 构建器
 *
 * 用法：
 * ```kotlin
 * val params = toolParameters {
 *     string("path", "文件路径") { required() }
 *     integer("lineNumber", "行号")
 *     boolean("recursive", "是否递归")
 *     array("patterns", "匹配模式列表") { items("string") }
 * }
 * ```
 */
class ToolParametersBuilder {
    fun string(name: String, description: String, block: ParameterBuilder.() -> Unit = {})
    fun integer(name: String, description: String, block: ParameterBuilder.() -> Unit = {})
    fun boolean(name: String, description: String, block: ParameterBuilder.() -> Unit = {})
    fun number(name: String, description: String, block: ParameterBuilder.() -> Unit = {})
    fun array(name: String, description: String, block: ParameterBuilder.() -> Unit = {})
    fun obj(name: String, description: String, block: ParameterBuilder.() -> Unit = {})
    fun build(): ToolParameters
}

class ParameterBuilder {
    fun required()
    fun enum(vararg values: String)
    fun items(type: String)
    fun default(value: String)
}

fun toolParameters(block: ToolParametersBuilder.() -> Unit): ToolParameters
```

### everflow-skill 值对象

```kotlin
package com.everflow.skill.model

@Serializable
data class Skill(
    val name: String,
    val description: String,
    val instructions: String = "",
    val source: SkillSource = SkillSource.BUNDLED,
    val triggers: List<SkillTriggerConfig> = emptyList(),
    val mcpServers: List<McpServerRef> = emptyList(),
    val tools: List<String> = emptyList(),
    val enabled: Boolean = true,
) {
    init {
        require(name.isNotBlank()) { "Skill name must not be blank" }
    }
}

@Serializable
enum class SkillSource(val priority: Int) {
    BUNDLED(0),
    MANAGED(10),
    WORKSPACE(20),
}

@Serializable
data class SkillTriggerConfig(
    val type: TriggerType,
    val pattern: String? = null,
)

@Serializable
enum class TriggerType {
    KEYWORD, GLOB, MANUAL, ALWAYS
}

@Serializable
data class McpServerRef(
    val name: String,
    val command: String,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
)

data class SkillActivation(
    val skill: Skill,
    val activatedAt: Long,
    val reason: ActivationReason,
    val active: Boolean = true,
)

@Serializable
enum class ActivationReason {
    MANUAL, TRIGGER_MATCH, ALWAYS_ON, PROJECT_CONTEXT
}

/**
 * SKILL.md frontmatter 模型
 */
@Serializable
data class SkillFrontmatter(
    val name: String,
    val description: String = "",
    val triggers: List<SkillTriggerConfig> = emptyList(),
    @SerialName("mcp_servers")
    val mcpServers: List<McpServerRef> = emptyList(),
    val tools: List<String> = emptyList(),
    val enabled: Boolean = true,
)
```

### everflow-memory 值对象

```kotlin
package com.everflow.memory.model

@Serializable
data class MemoryEntry(
    val id: String = "",
    val type: MemoryType,
    val content: String,
    val metadata: Map<String, String> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val tags: List<String> = emptyList(),
)

@Serializable
enum class MemoryType {
    CONVERSATION, TASK_RESULT, CODE_CONTEXT, USER_PREFERENCE, SYSTEM
}

data class SearchResult(
    val entry: MemoryEntry,
    val score: Double,
    val highlights: List<String> = emptyList(),
)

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

@Serializable
enum class WisdomCategory {
    CODING_PATTERN, ERROR_SOLUTION, BEST_PRACTICE, PROJECT_CONVENTION, TOOL_USAGE
}

data class RetrievalResult(
    val content: String,
    val source: String,
    val score: Double,
    val metadata: Map<String, String> = emptyMap(),
)

data class IndexStatus(
    val indexed: Boolean,
    val documentCount: Int,
    val lastUpdated: Long? = null,
)
```


## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

### Property 1: CompletionRequest 拒绝非法参数

*For any* model string that is blank, or *for any* empty messages list, or *for any* temperature outside [0.0, 2.0], or *for any* maxTokens <= 0, constructing a CompletionRequest SHALL throw IllegalArgumentException.

**Validates: Requirements 2.3**

### Property 2: ToolDefinition 和 ThinkingConfig 拒绝非法参数

*For any* blank tool name, constructing a ToolDefinition SHALL throw IllegalArgumentException. *For any* ThinkingConfig with budgetTokens <= 0, construction SHALL throw IllegalArgumentException.

**Validates: Requirements 2.6, 2.11**

### Property 3: 值对象 init 校验 — Skill 和 WisdomEntry

*For any* blank skill name, constructing a Skill SHALL throw IllegalArgumentException. *For any* confidence value outside [0.0, 1.0], constructing a WisdomEntry SHALL throw IllegalArgumentException. *For any* valid values, construction SHALL succeed.

**Validates: Requirements 8.1, 13.2**

### Property 4: LlmManager 注册后可检索

*For any* provider name and provider instance, registering the provider with LlmManager then calling getProvider with the same name SHALL return the same provider instance.

**Validates: Requirements 4.2, 4.3**

### Property 5: LlmManager 获取不存在的提供者抛出异常

*For any* provider name that has not been registered (or has been unregistered), calling getProvider SHALL throw NotFoundException.

**Validates: Requirements 4.4, 4.6**

### Property 6: ToolRegistry 注册替换与空查询

*For any* two tools with the same name, registering the second tool SHALL make get return the second tool. *For any* name not registered, get SHALL return null.

**Validates: Requirements 5.6, 5.7**

### Property 7: ToolExecutor 策略拒绝返回 Error

*For any* tool name and agent ID where PolicyChecker returns Deny, the ToolExecutor SHALL return ToolResult.Error without executing the tool.

**Validates: Requirements 5.10**

### Property 8: ToolParameters DSL 构建正确性

*For any* set of parameter declarations（包含 string、integer、boolean 等类型），通过 DSL 构建的 ToolParameters SHALL 包含所有声明的参数，且标记为 required 的参数 SHALL 出现在 required 列表中。

**Validates: Requirements 7.3, 7.4**

### Property 9: ToolParameters 转换为 ToolDefinition

*For any* ToolParameters、name 和 description，调用 toToolDefinition SHALL 产生一个 ToolDefinition，其 parameters JsonSchema 的 properties 与原始 ToolParameters 的 properties 一一对应。

**Validates: Requirements 7.5, 7.6**

### Property 10: SkillRegistry 基于优先级的覆盖

*For any* two skills with the same name but different SkillSource, registering both SHALL result in the higher-priority source's skill being retained. WORKSPACE (20) > MANAGED (10) > BUNDLED (0).

**Validates: Requirements 8.7, 8.8**

### Property 11: SKILL.md 解析/打印 round-trip

*For any* valid Skill object, printing it via SkillMdPrinter then parsing the result via SkillMdParser SHALL produce a Skill equivalent to the original（name、description、triggers、instructions 字段一致）。

**Validates: Requirements 9.5**

### Property 12: SkillActivator 激活/停用 round-trip

*For any* skill, activating it SHALL make it appear in getActiveSkills(). Subsequently deactivating it SHALL remove it from getActiveSkills().

**Validates: Requirements 10.5, 10.6**

### Property 13: MemoryStore 保存后可检索

*For any* MemoryEntry, saving it to the MemoryStore then getting by the returned ID SHALL return an entry with the same content and type.

**Validates: Requirements 11.5**

### Property 14: MemoryStore 搜索结果按分数降序

*For any* search query on a MemoryStore, the returned SearchResult list SHALL have scores in non-increasing order.

**Validates: Requirements 11.6**

### Property 15: MemoryStore cleanup 删除旧条目

*For any* set of MemoryEntries and *for any* olderThan timestamp, after calling cleanup, no remaining entries SHALL have updatedAt before the timestamp.

**Validates: Requirements 11.7**

### Property 16: MemoryEntry 序列化 round-trip

*For any* valid MemoryEntry, serializing to JSON then deserializing SHALL produce an equivalent MemoryEntry.

**Validates: Requirements 12.3**

### Property 17: ToolChoice 序列化 round-trip

*For any* ToolChoice subtype (Auto, None, Required, Specific), serializing to JSON then deserializing SHALL produce an equivalent ToolChoice.

**Validates: Requirements 2.9**

## Error Handling

### everflow-llm 异常层次

```
EverflowException
└── LlmException (provider, model)
    ├── LlmApiException (statusCode, responseBody)
    ├── RateLimitException (retryAfterMs)
    ├── ContextTooLongException (tokenCount, maxTokens)
    └── ModelUnavailableException
```

- `LlmException` 使用 `ErrorCode.LLM_API_ERROR`，携带 provider 和 model 信息
- `RateLimitException` 使用 `ErrorCode.LLM_RATE_LIMIT`，携带 retryAfterMs 供重试策略使用
- `ContextTooLongException` 使用 `ErrorCode.LLM_CONTEXT_TOO_LONG`，携带 tokenCount 和 maxTokens
- `ModelUnavailableException` 使用 `ErrorCode.LLM_MODEL_UNAVAILABLE`
- 所有异常继承 `EverflowException` 的 `retryable` 属性，由 ErrorCode 决定

### everflow-tools 错误处理

- `ToolResult.Error` — 工具执行失败时返回，不抛异常
- `ToolResult.NeedsApproval` — 策略要求审批时返回
- `ValidationResult.Invalid` — 参数校验失败时返回，携带错误列表
- 工具注册表操作使用防御性编程，get 返回 null 而非抛异常

### everflow-skill 错误处理

- `SkillMdParser.parse` 返回 `Result<Skill>`，解析失败返回 Failure
- 技能注册使用 init 块校验 name 非空
- 技能激活器在技能不存在时抛出 `NotFoundException`

### everflow-memory 错误处理

- `MemoryStore` 操作返回值表示成功/失败（delete 返回 Boolean，cleanup 返回 Int）
- `WisdomEntry` 使用 init 块校验 confidence 范围
- 序列化失败抛出 `SerializationException`

## Testing Strategy

### 测试框架

- **Kotest 5.9.1** — FunSpec 风格，中文测试名
- **Kotest Property Testing** — `kotest-property` 用于属性测试
- **kotlinx-coroutines-test** — 用于测试协程
- **MockK** — 用于 mock 接口（如 PolicyChecker、LlmProvider）

### 双轨测试策略

**单元测试（Unit Tests）**：
- 验证具体示例、边界条件、错误场景
- 每个测试文件使用 Kotest FunSpec 风格
- 中文测试名，清晰描述测试意图

**属性测试（Property-Based Tests）**：
- 使用 `kotest-property` 的 `checkAll` / `forAll` API
- 每个属性测试至少运行 100 次迭代
- 每个属性测试通过注释引用设计文档中的属性编号
- 注释格式：`// Feature: everflow-phase1-llm-tools, Property N: {property_text}`
- 每个 correctness property 对应一个独立的属性测试

### 属性测试库

使用 `kotest-property`（已在项目中声明），提供：
- `Arb` 生成器（Arb.string(), Arb.int(), Arb.enum() 等）
- `checkAll` / `forAll` 断言
- 自定义生成器通过 `arbitrary { }` DSL

### 测试文件规划

| 模块 | 测试文件 | 覆盖内容 | 测试类型 |
|------|---------|---------|---------|
| everflow-llm | `model/CompletionModelsTest.kt` | CompletionRequest/Response 值对象校验 | 单元 + 属性 |
| everflow-llm | `model/ToolDefinitionTest.kt` | ToolDefinition、JsonSchema、ToolChoice 序列化 | 单元 + 属性 |
| everflow-llm | `exception/LlmExceptionTest.kt` | 异常层次结构 | 单元 |
| everflow-llm | `manager/LlmManagerTest.kt` | 提供者注册/查找/路由 | 单元 + 属性 |
| everflow-tools | `model/ToolModelsTest.kt` | ToolResult、ToolCategory、ToolPolicy | 单元 |
| everflow-tools | `model/ToolParametersTest.kt` | ToolParameters DSL、toJsonSchema | 单元 + 属性 |
| everflow-tools | `registry/DefaultToolRegistryTest.kt` | 工具注册/查找/替换 | 单元 + 属性 |
| everflow-tools | `registry/DefaultToolExecutorTest.kt` | 工具执行、策略检查 | 单元 + 属性 |
| everflow-skill | `model/SkillModelsTest.kt` | Skill、SkillSource 值对象 | 单元 + 属性 |
| everflow-skill | `parser/SkillMdParserTest.kt` | SKILL.md 解析/打印/round-trip | 单元 + 属性 |
| everflow-skill | `registry/DefaultSkillRegistryTest.kt` | 技能注册/优先级覆盖 | 单元 + 属性 |
| everflow-skill | `registry/DefaultSkillActivatorTest.kt` | 技能激活/停用 | 单元 + 属性 |
| everflow-memory | `model/MemoryModelsTest.kt` | MemoryEntry、WisdomEntry 值对象 | 单元 + 属性 |
| everflow-memory | `store/InMemoryStoreTest.kt` | 内存存储 save/get/search/cleanup | 单元 + 属性 |
