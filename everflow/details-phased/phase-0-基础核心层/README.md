# Phase 0: 基础核心层

> 语言无关的核心抽象层 — 协议驱动、Plugin Manifest 扩展、零框架依赖
> 这是整个 Everflow 系统的地基，所有其他模块都依赖此层

## 目标

- 建立核心抽象接口体系（通过 protobuf 定义协议）
- 实现 **Plugin Manifest** 扩展点机制（替代 Java SPI，语言无关）
- 实现事件总线（模块解耦基础）
- 建立配置管理体系（YAML/JSON + JSON Schema 校验）
- 定义异常体系和通用模型
- 实现 Hook 系统基础

## 设计原则

| 原则 | 说明 |
|------|------|
| **协议即契约** | 所有数据结构和服务接口通过 `protocols/core/*.proto` 定义，各语言从 proto 生成代码 |
| **Plugin Manifest 替代 SPI** | 使用 `manifest.json` 声明插件（见 ADR-002），不绑定 Java ServiceLoader |
| **构造函数注入** | 核心模块不依赖任何 DI 框架，框架适配层负责桥接 |
| **语言无关** | 核心接口可用任意语言实现（Java/Kotlin/Go/TypeScript/Rust） |
| **框架零耦合** | Layer 0-2 不出现任何 Spring/Micronaut/Quarkus 代码 |

## 对应模块

- `everflow-core`

## 协议文件

| 文件 | 内容 |
|------|------|
| `protocols/core/common.proto` | 通用类型：EntityId、Message、ToolCall、TokenUsage、ErrorCode |
| `protocols/core/event.proto` | 事件系统：Event、预定义事件体 |
| `protocols/core/hook.proto` | Hook 系统：HookTrigger、HookContext、HookResult |
| `protocols/core/lifecycle.proto` | 生命周期：LifecycleState、HealthCheck |
| `protocols/buf.yaml` | Buf 构建配置 |
| `protocols/buf.gen.yaml` | 多语言代码生成目标 |

## Schema 文件

| 文件 | 内容 |
|------|------|
| `schemas/everflow.schema.json` | Everflow 主配置文件的 JSON Schema |
| `schemas/plugin.schema.json` | Plugin Manifest 的 JSON Schema |

## 设计文档

| 文档 | 说明 |
|------|------|
| 系统架构总览.md | 分层架构、数据流、设计模式 |
| 模块依赖关系.md | 模块依赖图、依赖规则、构建配置 |
| 技术选型说明.md | 多语言策略、协议驱动、框架适配 |
| 模块-核心.md | everflow-core 详细设计：Plugin Registry、EventBus、Config、Hook |

## ADR (架构决策记录)

| ADR | 决策 |
|-----|------|
| ADR-001 | Protocol-Driven Architecture（协议驱动架构） |
| ADR-002 | Plugin Manifest 替代 Java SPI |
| ADR-003 | Agent 作为分布式边界 |
| ADR-004 | DDD Bounded Context 划分 |

## 前置条件

- 无

## 验收标准

- [ ] `protocols/core/*.proto` 通过 `buf lint` 检查
- [ ] `schemas/*.json` 通过 JSON Schema 合法性校验
- [ ] PluginRegistry 可扫描 `manifest.json` 并按接口/优先级查询
- [ ] InMemoryEventBus 支持发布/订阅（符合 `event.proto` 定义）
- [ ] ConfigLoader 支持 YAML/JSON 并通过 `everflow.schema.json` 校验
- [ ] HookManager 支持 Hook 链执行（符合 `hook.proto` 定义）
- [ ] Result 类型完整实现
- [ ] **可选用 Kotlin 实现参考版本，快速启动测试**
- [ ] 单元测试覆盖率 > 90%
