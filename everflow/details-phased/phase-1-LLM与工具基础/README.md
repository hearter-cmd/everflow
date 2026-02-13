# Phase 1: LLM 与工具基础

> 接入 LLM 提供商、实现基础工具系统、建立技能引擎和文件记忆存储
> 这是 Everflow Agent 系统的能力基础

## 目标

- 实现 LLM 提供商抽象和多模型支持
- 实现基础工具系统（文件读写、Shell、搜索）
- **实现技能系统（Skill 发现、激活、内置技能）**
- 实现文件记忆存储（Markdown 格式）
- 建立工具权限策略体系

## 对应模块

- `everflow-llm` — LLM 提供商抽象
- `everflow-tools` — 工具注册、执行、权限
- **`everflow-skill` — 技能发现、激活、内置技能**
- `everflow-memory`（基础存储部分）

## 包含文档

| 文档 | 说明 |
|------|------|
| 模块-LLM.md | LLM 抽象、Anthropic/OpenAI/Google 实现、流式响应 |
| 模块-工具.md | 工具接口、注册表、执行器、权限策略、内置工具 |
| **模块-技能.md** | **技能规范（Agent Skills 标准）、三级来源、内置技能、Spring Boot 接入** |
| 模块-记忆.md | 记忆存储、PageIndex 检索、智慧系统 |
| 补充-全能工具调用系统.md | Plugin Manifest + MCP + PATH 统一工具发现 |

## 前置条件

- Phase 0 完成（`everflow-core` 基础接口、事件总线、Plugin Registry）

## 验收标准

- [ ] Anthropic Provider 可正常调用（流式 + 同步）
- [ ] 文件读写工具可用
- [ ] Shell 工具支持危险命令检测
- [ ] **SKILL.md 文件可被正确解析（frontmatter + body）**
- [ ] **内置技能（git-master, code-review, spring-boot）可正常加载**
- [ ] **技能触发器匹配工作正常（关键词 + glob）**
- [ ] **Spring Boot AutoConfiguration 可快速接入技能系统**
- [ ] 文件记忆存储支持关键词搜索
- [ ] 工具权限策略生效
- [ ] `protocols/skill/skill.proto` 已定义且可生成代码
