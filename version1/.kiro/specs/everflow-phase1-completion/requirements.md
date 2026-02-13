# 需求文档：Everflow Phase 1 补全

## 简介

本需求覆盖 Everflow Phase 1（LLM与工具基础）中 P0 规格（everflow-phase1-llm-tools）已完成核心接口和数据模型后，仍缺失的全部实现和测试。

范围包括：
1. **全部单元测试和属性测试**（4 个模块零测试文件）
2. **LLM 基础设施**：RetryHandler（指数退避重试）、RateLimiter（令牌桶限流）、Models 常量、AnthropicModels/OpenAIModels 预定义模型信息、LlmProviderConfig 配置
3. **工具模块补全**：DefaultPolicyChecker、PathValidator、ParameterValidator、内置工具（Read/Write/Edit/Glob/Grep/Bash）
4. **技能模块补全**：SkillValidator、触发器匹配器（Keyword/Glob/AlwaysOn）、扫描器（Workspace/Bundled/Managed）、内置技能定义、SkillMcpBridge
5. **记忆模块补全**：InMemoryWisdomStore、FileMemoryStore、FileWisdomStore
6. **MCP 集成**（跨模块）：McpClient、StdioMcpClient、McpToolBridge、McpManager

**不包含**：Anthropic/OpenAI HTTP Provider 实现（需要外部 API Key，属于后续阶段）。

所有代码遵循 DDD 架构、编码规范（KDoc、命名、线程安全、防御性编程）、合理运用设计模式。不依赖任何框架（无 Spring），纯 Kotlin 实现。

## 术语表

- **RetryHandler**: 指数退避重试处理器，支持 maxRetries、initialDelayMs、maxDelayMs、backoffMultiplier 参数
- **RateLimiter**: 令牌桶速率限制器，按 permitsPerSecond 和 burstCapacity 控制请求频率
- **Models**: 预定义模型 ID 常量对象（CLAUDE_OPUS_4、GPT_4O 等）
- **AnthropicModels**: Anthropic 预定义 ModelInfo 集合（Claude Opus 4、Sonnet 4、Haiku 4）
- **OpenAIModels**: OpenAI 预定义 ModelInfo 集合（GPT-4o、GPT-4o Mini）
- **LlmProviderConfig**: LLM 提供商配置，包含默认提供商、API Key、超时等设置
- **DefaultPolicyChecker**: 基于 ToolPolicy 的默认策略检查器实现
- **ParameterValidator**: 参数校验器，根据 ToolParameters schema 校验工具输入参数
- **PathValidator**: 路径校验器，根据 PathRestrictions 校验文件路径访问权限
- **ReadTool**: 文件读取工具，支持行号范围
- **WriteTool**: 文件写入工具，支持创建和覆盖
- **EditTool**: 文件编辑工具，基于字符串替换
- **GlobTool**: 文件 glob 搜索工具
- **GrepTool**: 文本正则搜索工具
- **BashTool**: Shell 命令执行工具，含危险命令检测和可配置拦截策略
- **SkillValidator**: SKILL.md frontmatter 校验器
- **KeywordTrigger**: 关键词触发器，大小写不敏感匹配
- **GlobTrigger**: Glob 触发器，文件路径 glob 模式匹配
- **AlwaysOnTrigger**: 常驻触发器，始终匹配
- **WorkspaceSkillScanner**: 工作区技能扫描器，扫描 .everflow/skills/ 目录
- **BundledSkillScanner**: 内置技能扫描器，加载随 Everflow 发布的技能
- **ManagedSkillScanner**: 托管技能扫描器，扫描已安装的托管技能
- **BuiltinSkills**: 内置技能集合对象
- **SkillMcpBridge**: 技能内嵌 MCP 服务器桥接，管理技能激活时的 MCP 服务器生命周期
- **McpClient**: MCP 客户端接口，定义与 MCP 服务器的通信协议
- **StdioMcpClient**: 基于 stdio 的 MCP 客户端实现
- **McpToolBridge**: MCP 工具桥接器，将 MCP 工具转换为 Everflow Tool 接口
- **McpManager**: MCP 服务管理器，管理所有 MCP 服务器连接和工具同步
- **InMemoryWisdomStore**: 基于内存的智慧存储实现
- **FileMemoryStore**: 基于文件系统的记忆存储，按日期组织 Markdown 文件
- **FileWisdomStore**: 基于文件的智慧存储，JSON 格式持久化

## 需求

### 需求 1: everflow-llm 已有代码测试

**用户故事:** 作为开发者，我希望 everflow-llm 模块已有代码有完整的单元测试和属性测试，以确保值对象校验、异常层次、管理器逻辑的正确性。

#### 验收标准

1. WHEN 构造 CompletionRequest 时传入空白 model 或空 messages 列表或超范围 temperature 或非正 maxTokens，THE CompletionModelsTest SHALL 验证抛出 IllegalArgumentException
2. WHEN 构造 CompletionRequest 时传入合法参数，THE CompletionModelsTest SHALL 验证对象成功创建且字段值正确
3. WHEN 对 ToolChoice 的所有子类型（Auto、None、Required、Specific）进行 JSON 序列化再反序列化，THE ToolChoiceTest SHALL 验证 round-trip 等价性
4. WHEN 构造 ToolDefinition 时传入空白 name，THE ToolDefinitionTest SHALL 验证抛出 IllegalArgumentException
5. WHEN 构造 ThinkingConfig 时传入非正 budgetTokens，THE ThinkingConfigTest SHALL 验证抛出 IllegalArgumentException
6. WHEN 构造各类 LlmException 子类，THE LlmExceptionTest SHALL 验证 errorCode、provider、model 等字段正确设置
7. WHEN 向 LlmManager 注册提供者后按名称查找，THE LlmManagerTest SHALL 验证返回同一实例
8. WHEN 向 LlmManager 查找未注册的提供者名称，THE LlmManagerTest SHALL 验证抛出 NotFoundException
9. WHEN 注销提供者后再查找，THE LlmManagerTest SHALL 验证抛出 NotFoundException

### 需求 2: everflow-tools 已有代码测试

**用户故事:** 作为开发者，我希望 everflow-tools 模块已有代码有完整的单元测试和属性测试，以确保参数 DSL、注册表、执行器逻辑的正确性。

#### 验收标准

1. WHEN 使用 toolParameters DSL 声明参数并标记 required，THE ToolParametersTest SHALL 验证构建的 ToolParameters 包含所有参数且 required 列表正确
2. WHEN 调用 ToolParameters.toJsonSchema()，THE ToolParametersTest SHALL 验证生成的 JsonSchema 的 properties 与原始参数一一对应
3. WHEN 调用 ToolParameters.toToolDefinition(name, description)，THE ToolParametersTest SHALL 验证生成的 ToolDefinition 的 name、description 和 parameters 正确
4. WHEN 向 DefaultToolRegistry 注册工具后按名称查找，THE DefaultToolRegistryTest SHALL 验证返回该工具
5. WHEN 向 DefaultToolRegistry 注册同名工具，THE DefaultToolRegistryTest SHALL 验证新工具覆盖旧工具
6. WHEN 查找未注册的工具名称，THE DefaultToolRegistryTest SHALL 验证返回 null
7. WHEN PolicyChecker 返回 Deny 时执行工具，THE DefaultToolExecutorTest SHALL 验证返回 ToolResult.Error 且不执行工具
8. WHEN PolicyChecker 返回 Allow 且参数合法，THE DefaultToolExecutorTest SHALL 验证工具被执行并返回结果
9. WHEN 工具参数校验失败，THE DefaultToolExecutorTest SHALL 验证返回 ToolResult.Error 且 code 为 VALIDATION_ERROR

### 需求 3: everflow-skill 已有代码测试

**用户故事:** 作为开发者，我希望 everflow-skill 模块已有代码有完整的单元测试和属性测试，以确保技能模型、解析器、注册表、激活器的正确性。

#### 验收标准

1. WHEN 构造 Skill 时传入空白 name，THE SkillModelsTest SHALL 验证抛出 IllegalArgumentException
2. WHEN 构造合法 Skill 对象，THE SkillModelsTest SHALL 验证字段值正确且 SkillSource 优先级排序正确
3. WHEN 解析包含合法 YAML frontmatter 和 markdown body 的 SKILL.md 内容，THE SkillMdParserTest SHALL 验证返回正确的 Skill 对象
4. WHEN 解析缺少 frontmatter 分隔符的内容，THE SkillMdParserTest SHALL 验证返回失败结果
5. FOR ALL 合法 Skill 对象，通过 SkillMdPrinter 打印再通过 SkillMdParser 解析 SHALL 产生等价的 Skill（round-trip 属性）
6. WHEN 向 DefaultSkillRegistry 注册同名技能且新技能来源优先级更高或相等，THE DefaultSkillRegistryTest SHALL 验证新技能覆盖旧技能
7. WHEN 向 DefaultSkillRegistry 注册同名技能且新技能来源优先级更低，THE DefaultSkillRegistryTest SHALL 验证保留原有高优先级技能
8. WHEN 激活一个已注册的技能，THE DefaultSkillActivatorTest SHALL 验证该技能出现在 getActiveSkills() 中
9. WHEN 停用一个已激活的技能，THE DefaultSkillActivatorTest SHALL 验证该技能从 getActiveSkills() 中移除
10. WHEN 激活一个未注册的技能，THE DefaultSkillActivatorTest SHALL 验证抛出 NotFoundException

### 需求 4: everflow-memory 已有代码测试

**用户故事:** 作为开发者，我希望 everflow-memory 模块已有代码有完整的单元测试和属性测试，以确保记忆存储、搜索、清理逻辑的正确性。

#### 验收标准

1. WHEN 构造 WisdomEntry 时传入超出 [0.0, 1.0] 范围的 confidence，THE MemoryModelsTest SHALL 验证抛出 IllegalArgumentException
2. WHEN 对 MemoryEntry 进行 JSON 序列化再反序列化，THE MemoryModelsTest SHALL 验证 round-trip 等价性
3. WHEN 向 InMemoryMemoryStore 保存 MemoryEntry 后按 ID 查找，THE InMemoryMemoryStoreTest SHALL 验证返回内容和类型一致的条目
4. WHEN 对 InMemoryMemoryStore 执行搜索，THE InMemoryMemoryStoreTest SHALL 验证结果按分数降序排列
5. WHEN 调用 InMemoryMemoryStore.cleanup(olderThan)，THE InMemoryMemoryStoreTest SHALL 验证 updatedAt 早于阈值的条目被删除且其余条目保留
6. WHEN 向 InMemoryMemoryStore 删除一个存在的条目，THE InMemoryMemoryStoreTest SHALL 验证返回 true 且条目不再可查
7. WHEN 向 InMemoryMemoryStore 更新一个存在的条目内容，THE InMemoryMemoryStoreTest SHALL 验证 get 返回更新后的内容

### 需求 5: RetryHandler 实现

**用户故事:** 作为开发者，我希望有指数退避重试处理器，以便 LLM 提供商调用具备弹性能力。

#### 验收标准

1. THE RetryHandler SHALL 接受 maxRetries、initialDelayMs、maxDelayMs、backoffMultiplier 参数，并在 init 块中校验参数合法性（maxRetries >= 0、initialDelayMs > 0、maxDelayMs >= initialDelayMs、backoffMultiplier >= 1.0）
2. WHEN 操作首次成功，THE RetryHandler SHALL 直接返回结果不进行重试
3. WHEN 操作在第 N 次重试后成功（N <= maxRetries），THE RetryHandler SHALL 返回该次结果
4. WHEN 操作在 maxRetries 次重试后仍失败，THE RetryHandler SHALL 抛出最后一次异常
5. WHEN 异常被 isRetryable 判定为不可重试，THE RetryHandler SHALL 立即抛出该异常不进行重试
6. THE RetryHandler SHALL 在每次重试间使用指数退避延迟（含 jitter），延迟不超过 maxDelayMs

### 需求 6: RateLimiter 实现

**用户故事:** 作为开发者，我希望有令牌桶限流器，以便控制 LLM API 调用频率。

#### 验收标准

1. THE RateLimiter SHALL 接受 permitsPerSecond 和 burstCapacity 参数，并在 init 块中校验参数合法性（permitsPerSecond > 0、burstCapacity >= 1）
2. WHEN 令牌可用时调用 acquire()，THE RateLimiter SHALL 立即返回
3. WHEN 令牌不足时调用 acquire()，THE RateLimiter SHALL 挂起等待直到令牌可用
4. THE RateLimiter SHALL 使用 Mutex 保证线程安全

### 需求 7: Models 常量与预定义模型信息

**用户故事:** 作为开发者，我希望有预定义的模型 ID 常量和模型信息，以便代码中引用模型时类型安全且信息完整。

#### 验收标准

1. THE Models 对象 SHALL 定义所有预定义模型 ID 常量：CLAUDE_OPUS_4、CLAUDE_SONNET_4、CLAUDE_HAIKU_4、GPT_4O、GPT_4O_MINI、GPT_4_TURBO、GEMINI_2_FLASH、GEMINI_2_PRO
2. THE AnthropicModels 对象 SHALL 定义 Claude Opus 4、Sonnet 4、Haiku 4 的 ModelInfo，包含正确的 id、provider、displayName、maxContextTokens、maxOutputTokens、supportsTools、supportsThinking 信息
3. THE OpenAIModels 对象 SHALL 定义 GPT-4o、GPT-4o Mini 的 ModelInfo，包含正确的 id、provider、displayName、maxContextTokens、maxOutputTokens 信息
4. THE AnthropicModels 和 OpenAIModels SHALL 各提供 all 属性返回所有模型列表

### 需求 8: LlmProviderConfig 配置

**用户故事:** 作为开发者，我希望有统一的 LLM 提供商配置模型，以便管理多个提供商的连接参数。

#### 验收标准

1. THE LlmProviderConfig SHALL 定义 defaultProvider、providers 映射等配置字段
2. THE ProviderSettings SHALL 定义 apiKey、baseUrl、timeout、maxRetries 等连接参数

### 需求 9: DefaultPolicyChecker 实现

**用户故事:** 作为开发者，我希望有一个基于 ToolPolicy 的默认策略检查器，以便工具执行时能根据策略规则进行权限控制。

#### 验收标准

1. THE DefaultPolicyChecker SHALL 实现 PolicyChecker 接口，接受全局 ToolPolicy 和可选的 Agent 级别策略映射
2. WHEN 工具名称在 deniedTools 集合中，THE DefaultPolicyChecker SHALL 返回 PolicyDecision.Deny
3. WHEN 工具名称在 requireApprovalTools 集合中且不在 deniedTools 中，THE DefaultPolicyChecker SHALL 返回 PolicyDecision.RequireApproval
4. WHEN allowedTools 非空且工具名称不在其中，THE DefaultPolicyChecker SHALL 返回 PolicyDecision.Deny
5. WHEN allowedTools 为空且工具名称不在 deniedTools 和 requireApprovalTools 中，THE DefaultPolicyChecker SHALL 返回 PolicyDecision.Allow
6. WHEN 存在 Agent 级别策略，THE DefaultPolicyChecker SHALL 优先使用 Agent 策略而非全局策略

### 需求 10: ParameterValidator 实现

**用户故事:** 作为开发者，我希望有参数校验器，以便工具执行前能验证输入参数的合法性。

#### 验收标准

1. THE ParameterValidator SHALL 根据 ToolParameters schema 校验输入参数
2. WHEN 必需参数缺失，THE ParameterValidator SHALL 返回 ValidationResult.Invalid 并包含缺失参数名
3. WHEN 参数定义了 enum 约束且输入值不在枚举列表中，THE ParameterValidator SHALL 返回 ValidationResult.Invalid
4. WHEN 所有参数合法，THE ParameterValidator SHALL 返回 ValidationResult.Valid

### 需求 11: PathValidator 实现

**用户故事:** 作为开发者，我希望有路径校验器，以确保文件访问受控。

#### 验收标准

1. THE PathValidator SHALL 根据 PathRestrictions 校验文件路径
2. WHEN 路径匹配 deniedPatterns 中的正则模式，THE PathValidator SHALL 返回 false
3. WHEN allowedPaths 非空且路径不在任何允许前缀下，THE PathValidator SHALL 返回 false
4. WHEN allowedPaths 为空且路径不匹配任何 deniedPatterns，THE PathValidator SHALL 返回 true

### 需求 12: 内置文件工具实现

**用户故事:** 作为开发者，我希望有一组内置文件操作工具，以便 Agent 能与文件系统交互。

#### 验收标准

1. THE ReadTool SHALL 实现 Tool 接口，读取指定路径文件内容，支持 offset 和 limit 参数指定行范围，输出带行号前缀
2. WHEN 文件不存在时调用 ReadTool，THE ReadTool SHALL 返回 ToolResult.Error
3. THE WriteTool SHALL 实现 Tool 接口，创建或覆盖指定路径的文件内容，自动创建父目录
4. THE EditTool SHALL 实现 Tool 接口，在文件中执行精确字符串替换
5. WHEN old_string 在文件中出现多次且 replace_all 为 false，THE EditTool SHALL 返回 ToolResult.Error 提示不唯一
6. WHEN old_string 在文件中不存在，THE EditTool SHALL 返回 ToolResult.Error
7. THE GlobTool SHALL 实现 Tool 接口，按 glob 模式搜索文件路径
8. THE GrepTool SHALL 实现 Tool 接口，按正则表达式搜索文件内容，返回匹配行及行号

### 需求 13: BashTool 实现

**用户故事:** 作为开发者，我希望有 Shell 命令执行工具，以便 Agent 能执行系统命令，同时具备危险命令检测能力。

#### 验收标准

1. THE BashTool SHALL 实现 Tool 接口，执行 Shell 命令并返回输出
2. WHEN 命令匹配危险模式（如 rm -rf /、mkfs、fork bomb 等）且 allowDangerous 为 false，THE BashTool SHALL 返回 ToolResult.Error 拦截执行
3. WHEN 命令执行超时，THE BashTool SHALL 返回 ToolResult.Error 并终止进程
4. THE BashTool SHALL 支持 command、working_directory、timeout_ms 参数
5. THE BashTool SHALL 支持自定义危险模式和白名单模式

### 需求 14: SkillValidator 实现

**用户故事:** 作为开发者，我希望有一个技能校验器来验证 SKILL.md frontmatter 的合法性，以确保技能定义符合规范。

#### 验收标准

1. THE SkillValidator SHALL 验证 name 字段非空、仅包含小写字母/数字/连字符、以字母开头、长度不超过 64 字符
2. WHEN name 以连字符结尾，THE SkillValidator SHALL 返回校验错误
3. WHEN name 包含连续连字符，THE SkillValidator SHALL 返回校验错误
4. THE SkillValidator SHALL 验证 description 字段非空且长度不超过 1024 字符
5. WHEN 所有字段合法，THE SkillValidator SHALL 返回空错误列表

### 需求 15: 触发器匹配器

**用户故事:** 作为开发者，我希望有关键词、Glob 和常驻触发器匹配器，以便技能系统能根据不同条件自动激活技能。

#### 验收标准

1. THE KeywordTrigger SHALL 实现 SkillTrigger 接口，对输入文本进行大小写不敏感的关键词包含匹配
2. WHEN 输入文本包含关键词（不区分大小写），THE KeywordTrigger SHALL 返回 true
3. WHEN 输入文本不包含关键词，THE KeywordTrigger SHALL 返回 false
4. THE GlobTrigger SHALL 实现 SkillTrigger 接口，对文件路径进行 glob 模式匹配
5. WHEN 文件路径匹配 glob 模式（支持 **、*、?），THE GlobTrigger SHALL 返回 true
6. THE AlwaysOnTrigger SHALL 实现 SkillTrigger 接口，对任何输入始终返回 true

### 需求 16: 技能发现扫描器

**用户故事:** 作为开发者，我希望有多来源的技能扫描器，以便系统能从工作区、内置和托管目录发现技能。

#### 验收标准

1. THE WorkspaceSkillScanner SHALL 实现 SkillScanner 接口，扫描指定工作区路径下的 .everflow/skills/ 目录
2. WHEN 扫描目录中存在包含 SKILL.md 的子目录，THE WorkspaceSkillScanner SHALL 解析并返回对应的 Skill 列表，source 为 WORKSPACE
3. WHEN 扫描目录不存在，THE WorkspaceSkillScanner SHALL 返回空列表
4. THE BundledSkillScanner SHALL 实现 SkillScanner 接口，返回所有内置技能
5. THE ManagedSkillScanner SHALL 实现 SkillScanner 接口，扫描托管技能安装目录，source 为 MANAGED

### 需求 17: 内置技能定义

**用户故事:** 作为开发者，我希望有一组预定义的内置技能，以便系统开箱即用地提供常用开发能力。

#### 验收标准

1. THE BuiltinSkills 对象 SHALL 提供 all() 方法返回所有内置技能列表
2. THE BuiltinSkills SHALL 包含以下技能：git-master、code-review、frontend-design、spring-boot、doc-writing、test-expert
3. WHEN 获取每个内置技能，THE BuiltinSkills SHALL 确保每个技能的 name 非空、description 非空、source 为 BUNDLED、triggers 列表非空
4. THE BuiltinSkills.all() 返回的技能名称 SHALL 全部唯一

### 需求 18: MCP 集成

**用户故事:** 作为开发者，我希望有完整的 MCP 客户端和桥接实现，以便系统能连接外部 MCP 服务器并将其工具纳入工具注册表。

#### 验收标准

1. THE McpClient 接口 SHALL 定义与 MCP 服务器通信的方法：initialize、listTools、callTool、close
2. THE StdioMcpClient SHALL 实现 McpClient 接口，通过 stdio 与 MCP 服务器进程通信
3. WHEN 初始化连接，THE StdioMcpClient SHALL 启动 MCP 服务器进程并完成 JSON-RPC 握手
4. WHEN 调用工具，THE StdioMcpClient SHALL 发送 JSON-RPC 请求并返回结果
5. THE McpToolBridge SHALL 将 McpTool 转换为 Everflow Tool 接口，使 MCP 工具可通过 ToolRegistry 使用
6. THE McpManager SHALL 管理多个 MCP 服务器连接的生命周期，支持动态添加和移除服务器
7. WHEN McpManager 启动时，THE McpManager SHALL 连接所有配置的 MCP 服务器并同步工具到 ToolRegistry

### 需求 19: SkillMcpBridge 实现

**用户故事:** 作为开发者，我希望技能激活时能自动启动和管理内嵌 MCP 服务器，以便技能能提供额外的工具能力。

#### 验收标准

1. THE SkillMcpBridge SHALL 管理技能内嵌 MCP 服务器的生命周期（启动、停止）
2. WHEN 技能激活且包含 mcpServers 配置，THE SkillMcpBridge SHALL 启动对应的 MCP 服务器进程
3. WHEN 技能停用，THE SkillMcpBridge SHALL 停止对应的 MCP 服务器进程
4. THE SkillMcpBridge SHALL 将 MCP 服务器提供的工具同步到 ToolRegistry

### 需求 20: InMemoryWisdomStore 实现

**用户故事:** 作为开发者，我希望有一个内存级的智慧存储实现，以便在不依赖外部存储的情况下管理智慧条目。

#### 验收标准

1. THE InMemoryWisdomStore SHALL 实现 WisdomStore 接口
2. WHEN 保存 WisdomEntry 时 id 为空，THE InMemoryWisdomStore SHALL 自动生成唯一 ID
3. WHEN 按 ID 查找已保存的 WisdomEntry，THE InMemoryWisdomStore SHALL 返回该条目
4. WHEN 搜索智慧条目，THE InMemoryWisdomStore SHALL 返回内容包含查询词的条目
5. WHEN 按分类列出智慧条目，THE InMemoryWisdomStore SHALL 仅返回匹配分类的条目

### 需求 21: 文件持久化存储

**用户故事:** 作为开发者，我希望有基于文件系统的记忆和智慧持久化存储，以便数据在重启后不丢失。

#### 验收标准

1. THE FileMemoryStore SHALL 实现 MemoryStore 接口，将记忆条目以 Markdown 格式存储到文件系统
2. WHEN 保存记忆条目，THE FileMemoryStore SHALL 按日期路径组织文件并追加内容
3. WHEN 搜索记忆，THE FileMemoryStore SHALL 支持关键词搜索
4. THE FileMemoryStore SHALL 将元数据以 JSON 格式存储在 .metadata/ 子目录
5. THE FileWisdomStore SHALL 实现 WisdomStore 接口，将智慧条目以 JSON 格式持久化到 wisdom.json 文件
6. WHEN 启动时 wisdom.json 存在，THE FileWisdomStore SHALL 加载已有智慧条目到内存缓存
7. FOR ALL 合法 WisdomEntry 列表，保存到 FileWisdomStore 后重新加载 SHALL 产生等价的列表（round-trip 属性）
