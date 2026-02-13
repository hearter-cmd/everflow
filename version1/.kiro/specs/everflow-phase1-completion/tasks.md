# 实施计划：Everflow Phase 1 补全

## 概述

按模块组织实施，每个模块内先实现缺失代码，再编写测试。测试与实现交错排列以尽早发现错误。代码语言为 Kotlin，测试使用 Kotest FunSpec + kotest-property，中文测试名。

## 任务

- [x] 1. everflow-llm 模块：工具类与配置
  - [x] 1.1 实现 RetryHandler 指数退避重试处理器
    - 创建 `everflow-llm/src/main/kotlin/com/everflow/llm/util/RetryHandler.kt`
    - 支持 maxRetries、initialDelayMs、maxDelayMs、backoffMultiplier 参数
    - init 块校验参数合法性
    - execute 方法支持 isRetryable 判断和指数退避延迟（含 jitter）
    - _需求: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6_

  - [x] 1.2 实现 RateLimiter 令牌桶限流器
    - 创建 `everflow-llm/src/main/kotlin/com/everflow/llm/util/RateLimiter.kt`
    - 支持 permitsPerSecond、burstCapacity 参数
    - 使用 Mutex 保证线程安全，基于时间的令牌补充
    - _需求: 6.1, 6.2, 6.3, 6.4_

  - [x] 1.3 实现 Models 预定义模型常量和 AnthropicModels/OpenAIModels
    - 创建 `everflow-llm/src/main/kotlin/com/everflow/llm/model/Models.kt`
    - 创建 `everflow-llm/src/main/kotlin/com/everflow/llm/provider/anthropic/AnthropicModels.kt`
    - 创建 `everflow-llm/src/main/kotlin/com/everflow/llm/provider/openai/OpenAIModels.kt`
    - 定义 CLAUDE_OPUS_4、CLAUDE_SONNET_4、CLAUDE_HAIKU_4、GPT_4O、GPT_4O_MINI 等常量
    - 定义各模型的 ModelInfo（id、provider、displayName、maxContextTokens、maxOutputTokens、supportsTools、supportsThinking）
    - _需求: 7.1, 7.2, 7.3, 7.4_

  - [x] 1.4 实现 LlmProviderConfig 配置
    - 创建 `everflow-llm/src/main/kotlin/com/everflow/llm/config/LlmProviderConfig.kt`
    - 定义 LlmProviderConfig 和 ProviderSettings 数据类
    - _需求: 8.1, 8.2_

  - [x] 1.5 编写 RetryHandler 属性测试
    - 创建 `everflow-llm/src/test/kotlin/com/everflow/llm/util/RetryHandlerTest.kt`
    - **Property 31: RetryHandler 重试行为正确性**
    - **验证: 需求 5.2, 5.3, 5.4, 5.5**

- [x] 2. everflow-llm 模块：已有代码测试
  - [x] 2.1 编写 CompletionModelsTest
    - 创建 `everflow-llm/src/test/kotlin/com/everflow/llm/model/CompletionModelsTest.kt`
    - **Property 18: CompletionRequest 构造不变量**
    - 单元测试验证 ToolDefinition 空白 name、ThinkingConfig 非正 budgetTokens 等边界条件
    - **验证: 需求 1.1, 1.2, 1.4, 1.5**

  - [x] 2.2 编写 ToolChoiceTest
    - 创建 `everflow-llm/src/test/kotlin/com/everflow/llm/model/ToolChoiceTest.kt`
    - **Property 19: ToolChoice JSON round-trip**
    - **验证: 需求 1.3**

  - [x] 2.3 编写 LlmExceptionTest
    - 创建 `everflow-llm/src/test/kotlin/com/everflow/llm/exception/LlmExceptionTest.kt`
    - 单元测试验证异常层次结构字段（errorCode、provider、model、statusCode、retryAfterMs 等）
    - _需求: 1.6_

  - [x] 2.4 编写 LlmManagerTest
    - 创建 `everflow-llm/src/test/kotlin/com/everflow/llm/manager/LlmManagerTest.kt`
    - **Property 20: LlmManager 注册/注销一致性**
    - **验证: 需求 1.7, 1.8, 1.9**

- [x] 3. 检查点 - everflow-llm 模块完成
  - 确保所有测试通过，如有问题请询问用户。

- [x] 4. everflow-tools 模块：策略与校验
  - [x] 4.1 实现 DefaultPolicyChecker
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/policy/DefaultPolicyChecker.kt`
    - 实现 PolicyChecker 接口
    - 检查顺序：Agent 策略优先 → 全局策略；deniedTools → requireApprovalTools → allowedTools → Allow
    - _需求: 9.1, 9.2, 9.3, 9.4, 9.5, 9.6_

  - [x] 4.2 实现 ParameterValidator
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/schema/ParameterValidator.kt`
    - 根据 ToolParameters schema 校验输入参数（必需参数、枚举值）
    - _需求: 10.1, 10.2, 10.3, 10.4_

  - [x] 4.3 实现 PathValidator
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/util/PathValidator.kt`
    - 根据 PathRestrictions 校验文件路径（deniedPatterns、allowedPaths）
    - _需求: 11.1, 11.2, 11.3, 11.4_

  - [x] 4.4 编写 DefaultPolicyCheckerTest
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/policy/DefaultPolicyCheckerTest.kt`
    - **Property 32: DefaultPolicyChecker 策略决策正确性**
    - **验证: 需求 9.2, 9.3, 9.4, 9.5, 9.6**

  - [x] 4.5 编写 ParameterValidator 属性测试
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/schema/ParameterValidatorTest.kt`
    - **Property 33: ParameterValidator 校验正确性**
    - **验证: 需求 10.2, 10.3, 10.4**

  - [x] 4.6 编写 PathValidator 属性测试
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/util/PathValidatorTest.kt`
    - **Property 34: PathValidator 路径校验正确性**
    - **验证: 需求 11.2, 11.3, 11.4**

- [x] 5. everflow-tools 模块：内置工具
  - [x] 5.1 实现 ReadTool
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/builtin/file/ReadTool.kt`
    - 支持 path、offset、limit 参数，输出带行号前缀
    - 文件不存在返回 ToolResult.Error
    - _需求: 12.1, 12.2_

  - [x] 5.2 实现 WriteTool
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/builtin/file/WriteTool.kt`
    - 支持 path、content 参数，自动创建父目录
    - _需求: 12.3_

  - [x] 5.3 实现 EditTool
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/builtin/file/EditTool.kt`
    - 支持 path、old_string、new_string、replace_all 参数
    - old_string 不存在或多次出现（非 replace_all）返回 Error
    - _需求: 12.4, 12.5, 12.6_

  - [x] 5.4 实现 GlobTool
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/builtin/file/GlobTool.kt`
    - 使用 java.nio.file.PathMatcher 按 glob 模式搜索
    - _需求: 12.7_

  - [x] 5.5 实现 GrepTool
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/builtin/search/GrepTool.kt`
    - 按正则搜索文件内容，返回 file:line:content 格式
    - _需求: 12.8_

  - [x] 5.6 实现 BashTool
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/builtin/shell/BashTool.kt`
    - 支持 command、working_directory、timeout_ms 参数
    - 内置危险命令模式检测，可配置 allowDangerous
    - 超时通过 withTimeoutOrNull 控制
    - _需求: 13.1, 13.2, 13.3, 13.4, 13.5_

  - [x] 5.7 编写 EditTool 属性测试
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/builtin/file/EditToolTest.kt`
    - **Property 35: EditTool 字符串替换正确性**
    - **验证: 需求 12.4**

  - [x] 5.8 编写 BashTool 属性测试
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/builtin/shell/BashToolTest.kt`
    - **Property 36: BashTool 危险命令拦截**
    - **验证: 需求 13.2**

- [x] 6. everflow-tools 模块：已有代码测试
  - [x] 6.1 编写 ToolParametersTest
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/model/ToolParametersTest.kt`
    - **Property 21: ToolParameters DSL 构建一致性**
    - **验证: 需求 2.1, 2.2, 2.3**

  - [x] 6.2 编写 DefaultToolRegistryTest
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/registry/DefaultToolRegistryTest.kt`
    - **Property 22: DefaultToolRegistry 注册/查找一致性**
    - **验证: 需求 2.4, 2.5, 2.6**

  - [x] 6.3 编写 DefaultToolExecutorTest
    - 创建 `everflow-tools/src/test/kotlin/com/everflow/tools/registry/DefaultToolExecutorTest.kt`
    - **Property 23: DefaultToolExecutor 策略执行一致性**
    - **验证: 需求 2.7, 2.8, 2.9**

- [x] 7. everflow-tools 模块：MCP 集成
  - [x] 7.1 实现 MCP 数据模型
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/mcp/model/McpModels.kt`
    - 定义 McpRequest、McpResponse、McpError、McpTool、McpToolResult、McpContent、McpInitResult
    - _需求: 18.1_

  - [x] 7.2 实现 McpClient 接口
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/mcp/McpClient.kt`
    - 定义 initialize、listTools、callTool、close 方法
    - _需求: 18.1_

  - [x] 7.3 实现 StdioMcpClient
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/mcp/StdioMcpClient.kt`
    - 通过 ProcessBuilder 启动 MCP 服务器进程
    - JSON-RPC 2.0 请求/响应匹配（pendingRequests + CompletableDeferred）
    - 后台协程读取 stdout
    - _需求: 18.2, 18.3, 18.4_

  - [x] 7.4 实现 McpToolBridge
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/mcp/McpToolBridge.kt`
    - 将 McpTool 转为 Everflow Tool 接口
    - 名称格式: `{serverName}__{toolName}`
    - _需求: 18.5_

  - [x] 7.5 实现 McpManager
    - 创建 `everflow-tools/src/main/kotlin/com/everflow/tools/mcp/McpManager.kt`
    - 实现 AbstractLifecycle，管理多个 MCP 服务器连接
    - start 时连接所有配置的服务器并同步工具到 ToolRegistry
    - 支持 addServer/removeServer 动态管理
    - _需求: 18.6, 18.7_

- [x] 8. 检查点 - everflow-tools 模块完成
  - 确保所有测试通过，如有问题请询问用户。

- [x] 9. everflow-skill 模块：校验与触发器
  - [x] 9.1 实现 SkillValidator
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/spec/SkillValidator.kt`
    - 验证 name（模式、长度、不以-结尾、不含--）和 description（非空、<=1024）
    - _需求: 14.1, 14.2, 14.3, 14.4, 14.5_

  - [x] 9.2 实现触发器匹配器
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/trigger/SkillTrigger.kt`（接口）
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/trigger/KeywordTrigger.kt`
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/trigger/GlobTrigger.kt`
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/trigger/AlwaysOnTrigger.kt`
    - _需求: 15.1, 15.2, 15.3, 15.4, 15.5, 15.6_

  - [x] 9.3 编写 SkillValidator 属性测试
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/spec/SkillValidatorTest.kt`
    - **Property 37: SkillValidator 校验正确性**
    - **验证: 需求 14.1, 14.2, 14.3, 14.4, 14.5**

  - [x] 9.4 编写触发器匹配器属性测试
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/trigger/TriggerTest.kt`
    - **Property 38: KeywordTrigger 匹配正确性**
    - **Property 39: AlwaysOnTrigger 始终匹配**
    - **验证: 需求 15.1, 15.2, 15.3, 15.6**

- [x] 10. everflow-skill 模块：发现与内置技能
  - [x] 10.1 实现 BuiltinSkills
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/builtin/BuiltinSkills.kt`
    - 定义 git-master、code-review、frontend-design、spring-boot、doc-writing、test-expert
    - 每个技能包含 name、description、source=BUNDLED、triggers、instructions
    - _需求: 17.1, 17.2, 17.3, 17.4_

  - [x] 10.2 实现 WorkspaceSkillScanner
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/discovery/WorkspaceSkillScanner.kt`
    - 扫描 {workspace}/.everflow/skills/*/SKILL.md
    - _需求: 16.1, 16.2, 16.3_

  - [x] 10.3 实现 BundledSkillScanner
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/discovery/BundledSkillScanner.kt`
    - 返回 BuiltinSkills.all()
    - _需求: 16.4_

  - [x] 10.4 实现 ManagedSkillScanner
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/discovery/ManagedSkillScanner.kt`
    - 扫描 {installDir}/*/SKILL.md，source=MANAGED
    - _需求: 16.5_

  - [x] 10.5 实现 SkillMcpBridge
    - 创建 `everflow-skill/src/main/kotlin/com/everflow/skill/mcp/SkillMcpBridge.kt`
    - 管理技能内嵌 MCP 服务器生命周期（启动/停止）
    - 将 MCP 工具同步到 ToolRegistry
    - _需求: 19.1, 19.2, 19.3, 19.4_

  - [x] 10.6 编写 BuiltinSkills 属性测试
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/builtin/BuiltinSkillsTest.kt`
    - **Property 40: BuiltinSkills 不变量**
    - **验证: 需求 17.1, 17.2, 17.3, 17.4**

- [x] 11. everflow-skill 模块：已有代码测试
  - [x] 11.1 编写 SkillModelsTest
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/model/SkillModelsTest.kt`
    - 单元测试验证 Skill 构造、SkillSource 优先级
    - _需求: 3.1, 3.2_

  - [x] 11.2 编写 SkillMdParserTest
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/parser/SkillMdParserTest.kt`
    - **Property 24: SkillMdParser/Printer round-trip**
    - 单元测试验证合法解析和缺少分隔符失败
    - **验证: 需求 3.3, 3.4, 3.5**

  - [x] 11.3 编写 DefaultSkillRegistryTest
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/registry/DefaultSkillRegistryTest.kt`
    - **Property 25: DefaultSkillRegistry 优先级覆盖规则**
    - **验证: 需求 3.6, 3.7**

  - [x] 11.4 编写 DefaultSkillActivatorTest
    - 创建 `everflow-skill/src/test/kotlin/com/everflow/skill/registry/DefaultSkillActivatorTest.kt`
    - **Property 26: DefaultSkillActivator activate/deactivate round-trip**
    - **验证: 需求 3.8, 3.9, 3.10**

- [-] 12. 检查点 - everflow-skill 模块完成
  - 确保所有测试通过，如有问题请询问用户。

- [ ] 13. everflow-memory 模块：补全实现
  - [~] 13.1 实现 InMemoryWisdomStore
    - 创建 `everflow-memory/src/main/kotlin/com/everflow/memory/store/InMemoryWisdomStore.kt`
    - 实现 WisdomStore 接口，ConcurrentHashMap 存储
    - 自动生成 ID、关键词搜索、分类过滤
    - _需求: 20.1, 20.2, 20.3, 20.4, 20.5_

  - [~] 13.2 实现 FileMemoryStore
    - 创建 `everflow-memory/src/main/kotlin/com/everflow/memory/store/FileMemoryStore.kt`
    - 实现 MemoryStore 接口，按日期路径组织 Markdown 文件
    - 元数据以 JSON 格式存储在 .metadata/ 子目录
    - _需求: 21.1, 21.2, 21.3, 21.4_

  - [~] 13.3 实现 FileWisdomStore
    - 创建 `everflow-memory/src/main/kotlin/com/everflow/memory/store/FileWisdomStore.kt`
    - 实现 WisdomStore 接口，JSON 格式持久化到 wisdom.json
    - 启动时加载已有条目到内存缓存
    - _需求: 21.5, 21.6, 21.7_

  - [~] 13.4 编写 InMemoryWisdomStore 属性测试
    - 创建 `everflow-memory/src/test/kotlin/com/everflow/memory/store/InMemoryWisdomStoreTest.kt`
    - **Property 41: InMemoryWisdomStore save/get 一致性**
    - **Property 42: InMemoryWisdomStore 搜索正确性**
    - **Property 43: InMemoryWisdomStore 分类过滤正确性**
    - **验证: 需求 20.2, 20.3, 20.4, 20.5**

  - [~] 13.5 编写 FileWisdomStore 属性测试
    - 创建 `everflow-memory/src/test/kotlin/com/everflow/memory/store/FileWisdomStoreTest.kt`
    - **Property 44: FileWisdomStore round-trip**
    - **验证: 需求 21.7**

- [ ] 14. everflow-memory 模块：已有代码测试
  - [~] 14.1 编写 MemoryModelsTest
    - 创建 `everflow-memory/src/test/kotlin/com/everflow/memory/model/MemoryModelsTest.kt`
    - **Property 27: MemoryEntry JSON round-trip**
    - 单元测试验证 WisdomEntry 非法 confidence 抛出异常
    - **验证: 需求 4.1, 4.2**

  - [~] 14.2 编写 InMemoryMemoryStoreTest
    - 创建 `everflow-memory/src/test/kotlin/com/everflow/memory/store/InMemoryMemoryStoreTest.kt`
    - **Property 28: InMemoryMemoryStore CRUD 一致性**
    - **Property 29: InMemoryMemoryStore 搜索排序不变量**
    - **Property 30: InMemoryMemoryStore cleanup 正确性**
    - **验证: 需求 4.3, 4.4, 4.5, 4.6, 4.7**

- [ ] 15. 检查点 - everflow-memory 模块完成
  - 确保所有测试通过，如有问题请询问用户。

- [ ] 16. 最终检查点 - 全部模块集成验证
  - 运行 `export JAVA_HOME=~/.sdkman/candidates/java/21.0.2-tem && ./gradlew test` 确保所有测试通过
  - 确保所有测试通过，如有问题请询问用户。

## 备注

- 标记 `*` 的任务为可选测试任务，可跳过以加速 MVP
- 每个任务引用具体需求以确保可追溯性
- 检查点确保增量验证
- 属性测试验证通用正确性属性（Property 18-44）
- 单元测试验证具体示例和边界条件
- 属性测试使用 kotest-property，注释格式: `// Feature: everflow-phase1-completion, Property N: {描述}`
- 测试使用 Kotest FunSpec 风格，中文测试名
