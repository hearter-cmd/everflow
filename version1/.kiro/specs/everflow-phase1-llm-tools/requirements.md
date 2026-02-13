# Requirements Document

## Introduction

Everflow Phase 1: LLM与工具基础。本阶段新增 4 个 Gradle 模块（`everflow-llm`、`everflow-tools`、`everflow-skill`、`everflow-memory`），建立 LLM 提供者抽象、工具注册与执行、技能发现与激活、记忆存储与检索的核心基础设施。

本需求聚焦 P0 优先级：所有模块的核心接口、数据模型、枚举、异常定义，以及基础内存实现。不包含外部 HTTP 调用（Anthropic/OpenAI/PageIndex API 集成留待 P1/P2）。

所有代码遵循项目三条铁律：DDD 架构、编码规范（KDoc、命名、线程安全、防御性编程）、正确的设计模式。不依赖任何框架（无 Spring 依赖），纯 Kotlin 实现。

## Glossary

- **LlmProvider**: LLM 提供者接口，定义 complete、stream、countTokens 等操作
- **ToolCallableLlmProvider**: 支持工具调用的 LLM 提供者，扩展 LlmProvider
- **EmbeddingProvider**: 嵌入模型提供者接口，提供文本向量化能力
- **LlmManager**: LLM 管理器，管理多个提供者实例，提供统一访问入口
- **CompletionRequest**: LLM 补全请求值对象
- **CompletionResponse**: LLM 补全响应值对象
- **CompletionChunk**: 流式补全的数据块值对象
- **ToolDefinition**: 工具定义值对象，描述工具的 JSON Schema 参数
- **ToolChoice**: 工具选择策略密封类（Auto、None、Required、Specific）
- **Tool**: 工具接口，定义 name、description、parameters、execute、validate 操作
- **ToolRegistry**: 工具注册表接口，管理工具的注册与查找
- **ToolExecutor**: 工具执行器接口，执行工具并检查策略
- **ToolResult**: 工具执行结果密封类（Success、Error、NeedsApproval）
- **ToolPolicy**: 工具策略值对象，定义允许/拒绝/需审批的工具集
- **PolicyChecker**: 策略检查器接口，检查工具执行权限
- **ToolCategory**: 工具分类枚举（FILE、SEARCH、SHELL、WEB 等）
- **ToolParameters**: 工具参数 DSL 构建器
- **Skill**: 技能定义值对象，包含名称、描述、指令、触发器等
- **SkillRegistry**: 技能注册表接口，管理技能的注册与发现
- **SkillActivator**: 技能激活器接口，管理技能的激活与停用
- **SkillScanner**: 技能扫描器接口，从不同来源发现技能
- **SkillMdParser**: SKILL.md 解析器，解析 frontmatter + markdown 格式的技能定义
- **SkillSource**: 技能来源枚举（BUNDLED、MANAGED、WORKSPACE）
- **MemoryStore**: 记忆存储接口，提供 save、get、search、list、delete 等操作
- **MemoryEntry**: 记忆条目值对象
- **MemoryType**: 记忆类型枚举
- **WisdomStore**: 智慧存储接口，管理从任务中提取的经验教训
- **WisdomEntry**: 智慧条目值对象
- **DocumentRetriever**: 文档检索器接口，基于 PageIndex 的检索
- **MemoryManager**: 记忆管理器，统一访问记忆、文档、智慧

## Requirements

### Requirement 1: Gradle 模块结构与构建配置

**User Story:** As a developer, I want 4 new Gradle modules with proper build configuration, so that Phase 1 code is organized by bounded context and builds correctly.

#### Acceptance Criteria

1. THE Build_System SHALL include 4 new modules in settings.gradle.kts: everflow-llm, everflow-tools, everflow-skill, everflow-memory
2. WHEN everflow-llm module is built, THE Build_System SHALL resolve dependencies on everflow-core, kotlinx-coroutines, kotlinx-serialization, and ktor-client
3. WHEN everflow-tools module is built, THE Build_System SHALL resolve dependencies on everflow-core and everflow-llm
4. WHEN everflow-skill module is built, THE Build_System SHALL resolve dependencies on everflow-core, with everflow-tools as compileOnly
5. WHEN everflow-memory module is built, THE Build_System SHALL resolve dependencies on everflow-core, with everflow-llm as compileOnly
6. THE Build_System SHALL declare ktor-client version in libs.versions.toml version catalog
7. WHEN any module's tests are executed, THE Build_System SHALL provide kotest-runner, kotest-assertions, kotest-property, mockk, and coroutines-test as test dependencies

### Requirement 2: LLM 提供者抽象（everflow-llm 核心接口与模型）

**User Story:** As a developer, I want a framework-agnostic LLM provider abstraction, so that the system can support multiple LLM providers (Anthropic, OpenAI, etc.) through a unified interface.

#### Acceptance Criteria

1. THE LlmProvider interface SHALL define suspend functions: complete(request: CompletionRequest): CompletionResponse, stream(request: CompletionRequest): Flow<CompletionChunk>, and countTokens(messages: List<Message>, model: String): Int
2. THE ToolCallableLlmProvider interface SHALL extend LlmProvider and add a capabilities property of type ToolCallCapabilities
3. THE CompletionRequest SHALL contain fields: model (String), messages (List<Message>), temperature (Double?), maxTokens (Int?), stopSequences (List<String>), tools (List<ToolDefinition>), toolChoice (ToolChoice?), thinkingConfig (ThinkingConfig?), and systemPrompt (String?)
4. THE CompletionResponse SHALL contain fields: content (String), stopReason (StopReason), tokenUsage (TokenUsage), model (String), toolCalls (List<ToolCall>), and thinkingContent (String?)
5. THE CompletionChunk SHALL contain fields: content (String?), stopReason (StopReason?), tokenUsage (TokenUsage?), and toolCalls (List<ToolCall>?)
6. THE ToolDefinition SHALL contain fields: name (String), description (String), and parameters (JsonSchema), with init validation requiring name to be non-blank
7. THE JsonSchema SHALL contain fields: type (String), properties (Map<String, PropertySchema>), required (List<String>), and description (String?)
8. THE PropertySchema SHALL contain fields: type (String), description (String?), enum (List<String>?), items (PropertySchema?), and default (String?)
9. THE ToolChoice sealed interface SHALL define exactly 4 subtypes: Auto (object), None (object), Required (object), and Specific (data class with toolName: String)
10. THE StopReason enum SHALL define values: STOP, MAX_TOKENS, TOOL_CALL, and CONTENT_FILTER
11. THE ThinkingConfig SHALL contain fields: enabled (Boolean) and budgetTokens (Int?), with init validation requiring budgetTokens to be positive when provided
12. THE ModelInfo SHALL contain fields: id (String), provider (String), displayName (String), maxContextTokens (Int), maxOutputTokens (Int), supportsTools (Boolean), supportsStreaming (Boolean), and supportsThinking (Boolean)
13. THE ToolCallCapabilities SHALL contain fields: supportsParallelCalls (Boolean), maxToolsPerRequest (Int), and supportedToolTypes (Set<String>)
14. THE EmbeddingProvider interface SHALL define suspend functions: embed(text: String): FloatArray, embedBatch(texts: List<String>): List<FloatArray>, and similarity(a: FloatArray, b: FloatArray): Double

### Requirement 3: LLM 异常体系

**User Story:** As a developer, I want a structured LLM exception hierarchy, so that error handling is consistent and callers can distinguish between different failure modes.

#### Acceptance Criteria

1. THE LlmException class SHALL extend EverflowException with errorCode LLM_API_ERROR and accept provider (String) and model (String?) as additional fields
2. THE LlmApiException class SHALL extend LlmException and accept statusCode (Int) and responseBody (String?) as additional fields
3. THE RateLimitException class SHALL extend LlmException with errorCode LLM_RATE_LIMIT and accept retryAfterMs (Long?) as an additional field
4. THE ContextTooLongException class SHALL extend LlmException with errorCode LLM_CONTEXT_TOO_LONG and accept tokenCount (Int) and maxTokens (Int) as additional fields
5. THE ModelUnavailableException class SHALL extend LlmException with errorCode LLM_MODEL_UNAVAILABLE

### Requirement 4: LLM 管理器

**User Story:** As a developer, I want an LLM manager that routes requests to the correct provider, so that the system can use multiple LLM providers transparently.

#### Acceptance Criteria

1. THE LlmManager SHALL implement the Lifecycle interface for start/stop management
2. WHEN a provider is registered with a name, THE LlmManager SHALL store the provider and make it retrievable by name
3. WHEN a provider is requested by name and the provider exists, THE LlmManager SHALL return the provider instance
4. WHEN a provider is requested by name and the provider does not exist, THE LlmManager SHALL throw NotFoundException
5. WHEN a default provider is configured, THE LlmManager SHALL return the default provider when no specific name is requested
6. WHEN a provider is unregistered, THE LlmManager SHALL remove the provider and make it no longer retrievable

### Requirement 5: 工具接口与模型（everflow-tools 核心）

**User Story:** As a developer, I want a tool abstraction with registry and executor, so that the system can manage and execute tools with policy-based access control.

#### Acceptance Criteria

1. THE Tool interface SHALL define properties: name (String), description (String), category (ToolCategory), and parameters (ToolParameters), and suspend functions: execute(arguments: Map<String, Any?>): ToolResult and validate(arguments: Map<String, Any?>): ValidationResult
2. THE ToolCategory enum SHALL define values: FILE, SEARCH, SHELL, WEB, LSP, AGENT, GIT, SKILL, and OTHER
3. THE ToolResult sealed interface SHALL define exactly 3 subtypes: Success (data class with output: String and metadata: Map<String, Any?>), Error (data class with error: String and code: String?), and NeedsApproval (data class with reason: String and tool: String)
4. THE ValidationResult sealed interface SHALL define exactly 2 subtypes: Valid (object) and Invalid (data class with errors: List<String>)
5. THE ToolRegistry interface SHALL define functions: register(tool: Tool), unregister(name: String), get(name: String): Tool?, list(): List<Tool>, and listByCategory(category: ToolCategory): List<Tool>
6. WHEN a tool is registered with a name that already exists, THE ToolRegistry SHALL replace the existing tool with the new one
7. WHEN a tool is retrieved by name and the tool does not exist, THE ToolRegistry get function SHALL return null
8. THE ToolExecutor interface SHALL define a suspend function: execute(toolName: String, arguments: Map<String, Any?>, agentId: String): ToolResult
9. WHEN the ToolExecutor executes a tool, THE ToolExecutor SHALL first check the policy via PolicyChecker, then validate arguments, then execute the tool
10. WHEN the PolicyChecker denies a tool execution, THE ToolExecutor SHALL return ToolResult.Error with an appropriate message

### Requirement 6: 工具策略系统

**User Story:** As a developer, I want a policy system for tool access control, so that different agents can have different tool permissions.

#### Acceptance Criteria

1. THE ToolPolicy SHALL contain fields: allowedTools (Set<String>), deniedTools (Set<String>), requireApprovalTools (Set<String>), pathRestrictions (PathRestrictions?), and dangerousOps (DangerousOperationsConfig?)
2. THE PathRestrictions SHALL contain fields: allowedPaths (List<String>) and deniedPatterns (List<String>)
3. THE DangerousOperationsConfig SHALL contain fields: allowDangerous (Boolean), requireConfirmation (Boolean), and patterns (List<String>)
4. THE PolicyChecker interface SHALL define a function: check(toolName: String, agentId: String, arguments: Map<String, Any?>): PolicyDecision
5. THE PolicyDecision sealed interface SHALL define exactly 3 subtypes: Allow (object), Deny (data class with reason: String), and RequireApproval (data class with reason: String)

### Requirement 7: 工具参数 DSL

**User Story:** As a developer, I want a DSL for defining tool parameters, so that tool authors can declare parameter schemas in a type-safe, readable way.

#### Acceptance Criteria

1. THE ToolParameters class SHALL contain fields: properties (Map<String, ParameterDef>) and required (List<String>)
2. THE ParameterDef SHALL contain fields: type (String), description (String), enum (List<String>?), items (ParameterDef?), and default (String?)
3. WHEN the toolParameters DSL builder is used, THE ToolParameters SHALL be constructed with the declared string, integer, boolean, array, and object parameters
4. WHEN a parameter is declared as required in the DSL, THE ToolParameters SHALL include the parameter name in the required list
5. WHEN ToolParameters.toJsonSchema() is called, THE ToolParameters SHALL produce a valid JSON Schema object compatible with ToolDefinition
6. WHEN ToolParameters.toToolDefinition(name, description) is called, THE ToolParameters SHALL produce a ToolDefinition with the given name, description, and the converted JsonSchema

### Requirement 8: 技能定义与注册（everflow-skill 核心）

**User Story:** As a developer, I want a skill system for discovering and activating contextual capabilities, so that the system can dynamically load skills based on project context.

#### Acceptance Criteria

1. THE Skill data class SHALL contain fields: name (String), description (String), instructions (String), source (SkillSource), triggers (List<SkillTriggerConfig>), mcpServers (List<McpServerRef>), tools (List<String>), and enabled (Boolean), with init validation requiring name to be non-blank
2. THE SkillSource enum SHALL define values with priority: BUNDLED (priority 0), MANAGED (priority 10), WORKSPACE (priority 20), where higher priority overrides lower
3. THE SkillTriggerConfig SHALL contain fields: type (TriggerType) and pattern (String?)
4. THE TriggerType enum SHALL define values: KEYWORD, GLOB, MANUAL, and ALWAYS
5. THE McpServerRef SHALL contain fields: name (String), command (String), args (List<String>), and env (Map<String, String>)
6. THE SkillRegistry interface SHALL define functions: register(skill: Skill), unregister(name: String), get(name: String): Skill?, list(): List<Skill>, and findByTrigger(context: String): List<Skill>
7. WHEN a skill is registered with a name that already exists from a lower-priority source, THE SkillRegistry SHALL replace the existing skill with the higher-priority one
8. WHEN a skill is registered with a name that already exists from a higher-priority source, THE SkillRegistry SHALL keep the existing skill unchanged

### Requirement 9: SKILL.md 解析

**User Story:** As a developer, I want to parse SKILL.md files, so that skills can be defined in a human-readable markdown format with YAML frontmatter.

#### Acceptance Criteria

1. WHEN a valid SKILL.md content is provided with YAML frontmatter and markdown body, THE SkillMdParser SHALL parse it into a Skill object with correct name, description, triggers, and instructions
2. WHEN the SKILL.md content has no frontmatter delimiter (---), THE SkillMdParser SHALL return a parse error
3. WHEN the SKILL.md frontmatter contains invalid YAML, THE SkillMdParser SHALL return a descriptive parse error
4. THE SkillMdParser SHALL produce a Skill from parsed content, and the SkillMdPrinter SHALL format a Skill back into valid SKILL.md content
5. FOR ALL valid Skill objects, parsing the printed SKILL.md content SHALL produce a Skill equivalent to the original (round-trip property)

### Requirement 10: 技能激活与扫描

**User Story:** As a developer, I want skill activation and scanning capabilities, so that skills can be discovered from different sources and activated based on context.

#### Acceptance Criteria

1. THE SkillActivator interface SHALL define suspend functions: activate(skillName: String, reason: ActivationReason): SkillActivation, deactivate(skillName: String), and getActiveSkills(): List<SkillActivation>
2. THE SkillActivation SHALL contain fields: skill (Skill), activatedAt (Long), reason (ActivationReason), and active (Boolean)
3. THE ActivationReason enum SHALL define values: MANUAL, TRIGGER_MATCH, ALWAYS_ON, and PROJECT_CONTEXT
4. THE SkillScanner interface SHALL define a suspend function: scan(): List<Skill>
5. WHEN a skill is activated, THE SkillActivator SHALL create a SkillActivation record and make the skill available via getActiveSkills()
6. WHEN a skill is deactivated, THE SkillActivator SHALL mark the activation as inactive and remove the skill from getActiveSkills()

### Requirement 11: 记忆存储（everflow-memory 核心）

**User Story:** As a developer, I want a memory storage system, so that the system can persist and retrieve contextual information across sessions.

#### Acceptance Criteria

1. THE MemoryStore interface SHALL define suspend functions: save(entry: MemoryEntry): String, get(id: String): MemoryEntry?, search(query: String, type: MemoryType?, limit: Int): List<SearchResult>, list(type: MemoryType?, limit: Int, offset: Int): List<MemoryEntry>, delete(id: String): Boolean, update(id: String, content: String): Boolean, and cleanup(olderThan: Long): Int
2. THE MemoryEntry SHALL contain fields: id (String), type (MemoryType), content (String), metadata (Map<String, String>), createdAt (Long), updatedAt (Long), and tags (List<String>)
3. THE MemoryType enum SHALL define values: CONVERSATION, TASK_RESULT, CODE_CONTEXT, USER_PREFERENCE, and SYSTEM
4. THE SearchResult SHALL contain fields: entry (MemoryEntry), score (Double), and highlights (List<String>)
5. WHEN a MemoryEntry is saved, THE MemoryStore SHALL assign an ID (if not provided) and persist the entry
6. WHEN a MemoryEntry is searched by query, THE MemoryStore SHALL return matching entries ordered by relevance score descending
7. WHEN cleanup is called with an olderThan timestamp, THE MemoryStore SHALL delete entries with updatedAt before the timestamp and return the count of deleted entries

### Requirement 12: 记忆序列化

**User Story:** As a developer, I want memory entries to be serializable, so that they can be persisted to files and restored correctly.

#### Acceptance Criteria

1. WHEN a MemoryEntry is serialized to JSON, THE Serializer SHALL produce a valid JSON string containing all fields
2. WHEN a valid JSON string is deserialized, THE Serializer SHALL produce a MemoryEntry equivalent to the original
3. FOR ALL valid MemoryEntry objects, serializing then deserializing SHALL produce an equivalent object (round-trip property)

### Requirement 13: 智慧系统

**User Story:** As a developer, I want a wisdom storage system, so that the system can accumulate and retrieve lessons learned from completed tasks.

#### Acceptance Criteria

1. THE WisdomStore interface SHALL define suspend functions: save(entry: WisdomEntry): String, get(id: String): WisdomEntry?, search(query: String, category: WisdomCategory?, limit: Int): List<WisdomEntry>, and list(category: WisdomCategory?, limit: Int): List<WisdomEntry>
2. THE WisdomEntry SHALL contain fields: id (String), category (WisdomCategory), content (String), source (String), confidence (Double), createdAt (Long), and tags (List<String>), with init validation requiring confidence to be in range [0.0, 1.0]
3. THE WisdomCategory enum SHALL define values: CODING_PATTERN, ERROR_SOLUTION, BEST_PRACTICE, PROJECT_CONVENTION, and TOOL_USAGE

### Requirement 14: 文档检索器接口

**User Story:** As a developer, I want a document retriever interface, so that the system can retrieve relevant documents from external index services.

#### Acceptance Criteria

1. THE DocumentRetriever interface SHALL define suspend functions: retrieve(query: String, limit: Int): List<RetrievalResult> and getStatus(): IndexStatus
2. THE RetrievalResult SHALL contain fields: content (String), source (String), score (Double), and metadata (Map<String, String>)
3. THE IndexStatus SHALL contain fields: indexed (Boolean), documentCount (Int), and lastUpdated (Long?)

### Requirement 15: 记忆管理器

**User Story:** As a developer, I want a unified memory manager, so that the system has a single entry point for accessing memory, documents, and wisdom.

#### Acceptance Criteria

1. THE MemoryManager SHALL implement the Lifecycle interface for start/stop management
2. THE MemoryManager SHALL provide access to MemoryStore, DocumentRetriever (optional), and WisdomStore (optional) through properties
3. WHEN the MemoryManager starts, THE MemoryManager SHALL initialize the MemoryStore and any configured optional components
4. WHEN the MemoryManager stops, THE MemoryManager SHALL clean up all managed resources
