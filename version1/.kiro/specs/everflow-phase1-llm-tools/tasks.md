# Implementation Plan: Everflow Phase 1 — LLM与工具基础

## Overview

实现 4 个新 Gradle 模块的核心接口、数据模型和基础实现（P0 优先级）。按模块顺序递进：构建配置 → everflow-llm → everflow-tools → everflow-skill → everflow-memory。所有代码使用 Kotlin，遵循 Kotest FunSpec + 中文测试名约定。

## Tasks

- [x] 1. 构建配置与模块脚手架
  - [x] 1.1 更新 libs.versions.toml，新增 ktor 版本和 ktor-client 库声明
    - 新增 `[versions]` 下 `ktor = "3.1.3"`
    - 新增 `[libraries]` 下 ktor-client-core、ktor-client-cio、ktor-client-content-negotiation、ktor-serialization-json、ktor-client-logging
    - _Requirements: 1.6_
  - [x] 1.2 更新 settings.gradle.kts，include 4 个新模块
    - 添加 everflow-llm、everflow-tools、everflow-skill、everflow-memory
    - _Requirements: 1.1_
  - [x] 1.3 创建 everflow-llm/build.gradle.kts
    - 依赖：everflow-core (api)、coroutines-core (api)、serialization-json (api)、ktor-client-core (implementation)、ktor-client-cio (implementation)、ktor-client-content-negotiation (implementation)、ktor-serialization-json (implementation)
    - 测试依赖：kotest-runner、kotest-assertions、kotest-property、mockk、coroutines-test、logback-classic (testRuntimeOnly)
    - _Requirements: 1.2, 1.7_
  - [x] 1.4 创建 everflow-tools/build.gradle.kts
    - 依赖：everflow-core (api)、everflow-llm (api)
    - 测试依赖同上
    - _Requirements: 1.3, 1.7_
  - [x] 1.5 创建 everflow-skill/build.gradle.kts
    - 依赖：everflow-core (api)、everflow-tools (compileOnly)、kaml (implementation，用于 YAML frontmatter 解析)
    - 测试依赖同上
    - _Requirements: 1.4, 1.7_
  - [x] 1.6 创建 everflow-memory/build.gradle.kts
    - 依赖：everflow-core (api)、everflow-llm (compileOnly)、serialization-json (api)
    - 测试依赖同上
    - _Requirements: 1.5, 1.7_
  - [x] 1.7 为每个模块创建 src/main/kotlin 和 src/test/kotlin 目录结构及包目录
    - everflow-llm: com/everflow/llm/{api,model,exception,manager}
    - everflow-tools: com/everflow/tools/{api,model,policy,registry}
    - everflow-skill: com/everflow/skill/{api,model,parser,registry}
    - everflow-memory: com/everflow/memory/{api,model,store}
    - 每个模块 src/test/resources 下创建 logback-test.xml（复制 everflow-core 的）
    - _Requirements: 1.1_

- [x] 2. Checkpoint — 确保 4 个模块编译通过
  - 运行 `./gradlew build`，确保所有模块编译成功

- [x] 3. everflow-llm 数据模型
  - [x] 3.1 创建 `model/StopReason.kt` — StopReason 枚举
    - _Requirements: 2.10_
  - [x] 3.2 创建 `model/ThinkingConfig.kt` — ThinkingConfig 值对象
    - _Requirements: 2.11_
  - [x] 3.3 创建 `model/ModelInfo.kt` — ModelInfo 和 ToolCallCapabilities 值对象
    - _Requirements: 2.12, 2.13_
  - [x] 3.4 创建 `model/ToolDefinition.kt` — ToolDefinition、JsonSchema、PropertySchema 值对象
    - _Requirements: 2.6, 2.7, 2.8_
  - [x] 3.5 创建 `model/ToolChoice.kt` — ToolChoice sealed interface 及 4 个子类型
    - _Requirements: 2.9_
  - [x] 3.6 创建 `model/CompletionRequest.kt` — CompletionRequest 值对象
    - _Requirements: 2.3_
  - [x] 3.7 创建 `model/CompletionResponse.kt` — CompletionResponse 和 CompletionChunk 值对象
    - _Requirements: 2.4, 2.5_
  - [x]* 3.8 创建 `model/CompletionModelsTest.kt` — 值对象单元测试和属性测试 (Property 1, 2)
    - _Validates: Requirements 2.3, 2.6, 2.11_
  - [x]* 3.9 创建 `model/ToolChoiceTest.kt` — ToolChoice 序列化测试 (Property 17)
    - _Validates: Requirements 2.9_

- [x] 4. everflow-llm 异常与接口
  - [x] 4.1 创建 `exception/LlmExceptions.kt` — LLM 异常层次
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5_
  - [x]* 4.2 创建 `exception/LlmExceptionTest.kt` — 异常层次单元测试
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5_
  - [x] 4.3 创建 `api/LlmProvider.kt` — LlmProvider、ToolCallableLlmProvider 接口
    - _Requirements: 2.1, 2.2_
  - [x] 4.4 创建 `api/EmbeddingProvider.kt` — EmbeddingProvider 接口
    - _Requirements: 2.14_

- [x] 5. everflow-llm 管理器
  - [x] 5.1 创建 `manager/LlmManager.kt` — LlmManager 实现
    - _Requirements: 4.1, 4.2, 4.3, 4.4, 4.5, 4.6_
  - [x]* 5.2 创建 `manager/LlmManagerTest.kt` — LlmManager 单元测试和属性测试 (Property 4, 5)
    - _Validates: Requirements 4.2, 4.3, 4.4, 4.6_

- [x] 6. Checkpoint — 确保 everflow-llm 模块测试通过

- [x] 7. everflow-tools 数据模型
  - [x] 7.1 创建 `model/ToolCategory.kt` — ToolCategory 枚举
    - _Requirements: 5.2_
  - [x] 7.2 创建 `model/ToolResult.kt` — ToolResult sealed interface 及 3 个子类型
    - _Requirements: 5.3_
  - [x] 7.3 创建 `model/ValidationResult.kt` — ValidationResult sealed interface
    - _Requirements: 5.4_
  - [x] 7.4 创建 `model/ToolPolicy.kt` — ToolPolicy、PathRestrictions、DangerousOperationsConfig 值对象
    - _Requirements: 6.1, 6.2, 6.3_
  - [x] 7.5 创建 `model/PolicyDecision.kt` — PolicyDecision sealed interface 及 3 个子类型
    - _Requirements: 6.5_
  - [x] 7.6 创建 `model/ToolParameters.kt` — ToolParameters、ParameterDef 值对象和 DSL 构建器
    - _Requirements: 7.1, 7.2, 7.3, 7.4, 7.5, 7.6_
  - [x]* 7.7 创建 `model/ToolParametersTest.kt` — ToolParameters DSL 和转换测试 (Property 8, 9)
    - _Validates: Requirements 7.3, 7.4, 7.5, 7.6_

- [x] 8. everflow-tools 接口与实现
  - [x] 8.1 创建 `api/Tool.kt` — Tool 接口
    - _Requirements: 5.1_
  - [x] 8.2 创建 `api/ToolRegistry.kt` — ToolRegistry 接口
    - _Requirements: 5.5_
  - [x] 8.3 创建 `api/ToolExecutor.kt` — ToolExecutor 接口
    - _Requirements: 5.8_
  - [x] 8.4 创建 `policy/PolicyChecker.kt` — PolicyChecker 接口
    - _Requirements: 6.4_
  - [x] 8.5 创建 `registry/DefaultToolRegistry.kt` — ToolRegistry 默认实现
    - _Requirements: 5.5, 5.6, 5.7_
  - [x] 8.6 创建 `registry/DefaultToolExecutor.kt` — ToolExecutor 默认实现
    - _Requirements: 5.8, 5.9, 5.10_
  - [x]* 8.7 创建 `registry/DefaultToolRegistryTest.kt` — 注册表测试 (Property 6)
    - _Validates: Requirements 5.6, 5.7_
  - [x]* 8.8 创建 `registry/DefaultToolExecutorTest.kt` — 执行器测试 (Property 7)
    - _Validates: Requirements 5.9, 5.10_

- [x] 9. Checkpoint — 确保 everflow-tools 模块测试通过

- [x] 10. everflow-skill 数据模型
  - [x] 10.1 创建 `model/Skill.kt` — Skill、SkillSource、SkillTriggerConfig、TriggerType、McpServerRef、SkillActivation、ActivationReason 值对象
    - _Requirements: 8.1, 8.2, 8.3, 8.4, 8.5, 10.2, 10.3_
  - [x] 10.2 创建 `model/SkillFrontmatter.kt` — SkillFrontmatter 值对象（用于 YAML 解析）
    - _Requirements: 9.1_
  - [x]* 10.3 创建 `model/SkillModelsTest.kt` — Skill 值对象测试 (Property 3)
    - _Validates: Requirements 8.1, 8.2_

- [x] 11. everflow-skill 解析器
  - [x] 11.1 创建 `parser/SkillMdParser.kt` — SKILL.md 解析器
    - _Requirements: 9.1, 9.2, 9.3_
  - [x] 11.2 创建 `parser/SkillMdPrinter.kt` — SKILL.md 格式化输出器
    - _Requirements: 9.4_
  - [x]* 11.3 创建 `parser/SkillMdParserTest.kt` — 解析器测试 (Property 11)
    - _Validates: Requirements 9.1, 9.2, 9.3, 9.5_

- [x] 12. everflow-skill 注册与激活
  - [x] 12.1 创建 `api/SkillRegistry.kt` — SkillRegistry 接口
    - _Requirements: 8.6_
  - [x] 12.2 创建 `api/SkillActivator.kt` — SkillActivator 接口
    - _Requirements: 10.1_
  - [x] 12.3 创建 `api/SkillScanner.kt` — SkillScanner 接口
    - _Requirements: 10.4_
  - [x] 12.4 创建 `registry/DefaultSkillRegistry.kt` — SkillRegistry 默认实现
    - _Requirements: 8.6, 8.7, 8.8_
  - [x] 12.5 创建 `registry/DefaultSkillActivator.kt` — SkillActivator 默认实现
    - _Requirements: 10.1, 10.5, 10.6_
  - [x]* 12.6 创建 `registry/DefaultSkillRegistryTest.kt` — 注册表测试 (Property 10)
    - _Validates: Requirements 8.7, 8.8_
  - [x]* 12.7 创建 `registry/DefaultSkillActivatorTest.kt` — 激活器测试 (Property 12)
    - _Validates: Requirements 10.5, 10.6_

- [x] 13. Checkpoint — 确保 everflow-skill 模块测试通过

- [x] 14. everflow-memory 数据模型
  - [x] 14.1 创建 `model/MemoryEntry.kt` — MemoryEntry、MemoryType、SearchResult 值对象
    - _Requirements: 11.2, 11.3, 11.4_
  - [x] 14.2 创建 `model/WisdomEntry.kt` — WisdomEntry、WisdomCategory 值对象
    - _Requirements: 13.2, 13.3_
  - [x] 14.3 创建 `model/RetrievalResult.kt` — RetrievalResult、IndexStatus 值对象
    - _Requirements: 14.2, 14.3_
  - [x]* 14.4 创建 `model/MemoryModelsTest.kt` — 值对象测试 (Property 3, 16)
    - _Validates: Requirements 12.3, 13.2_

- [x] 15. everflow-memory 接口与实现
  - [x] 15.1 创建 `api/MemoryStore.kt` — MemoryStore 接口
    - _Requirements: 11.1_
  - [x] 15.2 创建 `api/WisdomStore.kt` — WisdomStore 接口
    - _Requirements: 13.1_
  - [x] 15.3 创建 `api/DocumentRetriever.kt` — DocumentRetriever 接口
    - _Requirements: 14.1_
  - [x] 15.4 创建 `store/InMemoryMemoryStore.kt` — MemoryStore 内存实现
    - _Requirements: 11.1, 11.5, 11.6, 11.7_
  - [x] 15.5 创建 `MemoryManager.kt` — MemoryManager 实现
    - _Requirements: 15.1, 15.2, 15.3, 15.4_
  - [x]* 15.6 创建 `store/InMemoryMemoryStoreTest.kt` — 内存存储测试 (Property 13, 14, 15)
    - _Validates: Requirements 11.5, 11.6, 11.7_

- [x] 16. Final checkpoint — 确保所有模块测试通过
