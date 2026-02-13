# Everflow 设计文档 — 分阶段组织

> 协议驱动、语言无关的 AI Agent 协作系统设计方案
> 按实施阶段渐进式组织，每个阶段可独立理解和实现

## 设计理念

**协议优先，实现跟随**：Everflow 的核心契约由 Protocol Buffers 和 JSON Schema 定义，不绑定任何编程语言或框架。每个阶段的设计文档描述的是"做什么"和"接口长什么样"，而非"用什么语言写"。

**快速可测试**：虽然设计上支持任意语言适配，但每个阶段都提供了参考实现路径和配置示例，确保可以快速验证端到端流程。

---

## 阶段总览

```
Phase 0: 基础核心层          ← 协议定义、事件总线、SPI、配置 Schema、Hook
Phase 1: LLM 与工具基础      ← LLM 抽象、工具系统、技能系统、记忆存储
Phase 2: Agent 系统          ← Agent 定义、会话管理、任务状态机
Phase 3: 编排与调度          ← 工作流 DAG、定时调度、多渠道通信
Phase 4: 适配与集成          ← 框架适配器协议、独立应用、CLI、外部集成
Phase 5: 高级特性            ← 多 Agent 协作、记忆增强、安全、可观测性
Phase 6: 运维与演进          ← 7×24 运行、容灾、国际化、分布式预留
```

## 阶段依赖关系

```
Phase 0 ──→ Phase 1 ──→ Phase 2 ──→ Phase 3 ──→ Phase 4
                │            │            │
                └────────────┴────────────┴──→ Phase 5
                                                  │
                                                  └──→ Phase 6
```

---

## 各阶段详情

### Phase 0: 基础核心层

| 项目 | 说明 |
|------|------|
| **核心目标** | 定义整个系统的协议契约和基础抽象，零外部依赖 |
| **设计文档** | 系统架构总览、模块-核心、模块依赖关系、技术选型说明、**借鉴Claude-Code核心架构**（含节点间通信基础协议、节点注册与发现） |
| **协议定义** | `common.proto` `event.proto` `hook.proto` `lifecycle.proto` `messaging.proto`(🆕) |
| **Schema** | `everflow.schema.json` `plugin.schema.json` |
| **ADR** | 协议驱动架构、插件 Manifest 优于 SPI、Agent 分布边界、DDD 限界上下文 |
| **配置示例** | `examples/config/everflow.yaml` |

### Phase 1: LLM 与工具基础

| 项目 | 说明 |
|------|------|
| **核心目标** | 接入 LLM、实现工具调用、技能系统、基础记忆存储 |
| **设计文档** | 模块-LLM、模块-工具、模块-技能、模块-记忆、补充-全能工具调用系统、**借鉴Claude-Code工具与技能系统** |
| **协议定义** | `llm.proto` `tool.proto` `skill.proto` `memory.proto` |
| **插件示例** | llm-anthropic、memory-file、skill-builtin、tools-builtin 的 `manifest.json` |
| **技能示例** | code-review、spring-boot 的 `SKILL.md` |

### Phase 2: Agent 系统

| 项目 | 说明 |
|------|------|
| **核心目标** | Agent 规格定义、会话生命周期、任务状态机、取消传播 |
| **设计文档** | 模块-Agent、模块-任务、补充-任务取消传播设计、补充-技能系统与LSP工具、**借鉴Claude-Code-Agent与任务系统**（含主节点规划、跨机器Agent通信、群组通信） |
| **协议定义** | `agent.proto` `task.proto` |

### Phase 3: 编排与调度

| 项目 | 说明 |
|------|------|
| **核心目标** | DAG 工作流编排、Cron 定时调度、多渠道消息通信 |
| **设计文档** | 模块-工作流、模块-调度、模块-通信、补充-Cron模块更新、补充-多渠道通信与群组消息、**借鉴Claude-Code编排与自动化**（含分布式DAG执行、跨节点群组协作工作流） |
| **协议定义** | `workflow.proto` `scheduler.proto` `channel.proto` |
| **Schema** | `workflow.schema.json` |
| **工作流示例** | `examples/workflows/code-review.yaml` |

### Phase 4: 适配与集成

| 项目 | 说明 |
|------|------|
| **核心目标** | 定义语言无关的适配器协议，多语言快速启动，CLI 与外部集成 |
| **设计文档** | 模块-适配器、快速启动指南、补充-CLI设计、补充-外部集成设计、**借鉴Claude-Code-CLI与多端集成**（含分布式集群CLI管理、群组管理命令） |
| **特别说明** | 适配器协议定义了配置绑定、生命周期桥接、DI 映射、健康检查的跨语言契约 |

### Phase 5: 高级特性

| 项目 | 说明 |
|------|------|
| **核心目标** | 多 Agent 协作、记忆增强、Hook 安全、可观测性、并发控制 |
| **设计文档** | 架构风险评估与渐进策略、Agent间通信与协作、Agent组模板与并行Session、Clawdbot式记忆架构、Hook系统与安全机制、可观测性与链路追踪、多Agent协作与后台任务、审计回放与追踪系统、并发控制设计、通用交互协议UIP、**借鉴Claude-Code-Hook与安全体系**（含跨节点安全通信、群组通信协议、协作模式） |
| **协议定义** | `collaboration.proto` `observe.proto` |

### Phase 6: 运维与演进

| 项目 | 说明 |
|------|------|
| **核心目标** | 7×24 自主运行、容灾设计、国际化、分布式预留、接口文档 |
| **设计文档** | 7x24自主运行引擎、容灾设计、国际化设计、接口文档设计、深度分析报告、**借鉴Claude-Code沙箱与运维体系**（含分布式集群运维、故障转移、滚动更新） |
| **协议定义** | `resilience.proto` |

---

## 文档统计

| 阶段 | 设计文档 | 协议文件 | Schema | 示例 | ADR |
|------|---------|---------|--------|------|-----|
| Phase 0 | 5 | 4 | 2 | 1 | 4 |
| Phase 1 | 6 | 4 | — | 6 | — |
| Phase 2 | 5 | 2 | — | — | — |
| Phase 3 | 6 | 3 | 1 | 1 | — |
| Phase 4 | 5 | — | — | — | — |
| Phase 5 | 11 | 2 | — | — | — |
| Phase 6 | 6 | 1 | — | — | — |
| **合计** | **44** | **16** | **3** | **8** | **4** |

---

## 协议与 Schema 索引

所有协议定义和 Schema 是 Everflow 跨语言实现的核心契约：

```
protocols/
├── core/                         # Phase 0: 基础协议
│   ├── common.proto              # 通用类型定义
│   ├── event.proto               # 事件系统
│   ├── hook.proto                # 钩子系统
│   └── lifecycle.proto           # 生命周期
├── llm/llm.proto                 # Phase 1: LLM 接口
├── tool/tool.proto               # Phase 1: 工具接口
├── skill/skill.proto             # Phase 1: 技能接口
├── memory/memory.proto           # Phase 1: 记忆接口
├── agent/                        # Phase 2: Agent 系统
│   ├── agent.proto
│   └── task.proto
├── orchestration/                # Phase 3: 编排调度
│   ├── workflow.proto
│   ├── scheduler.proto
│   └── channel.proto
├── collaboration/                # Phase 5: 协作
│   └── collaboration.proto
├── observe/                      # Phase 5: 可观测性
│   └── observe.proto
└── resilience/                   # Phase 6: 容灾
    └── resilience.proto

schemas/
├── everflow.schema.json          # Phase 0: 统一配置 Schema
├── plugin.schema.json            # Phase 0: 插件描述 Schema
└── workflow.schema.json          # Phase 3: 工作流定义 Schema
```

---

## 如何阅读

1. **从 Phase 0 开始** — 理解核心协议和架构理念
2. **按阶段递进** — 每个阶段都建立在前一阶段的基础上
3. **关注协议定义** — `.proto` 和 `.schema.json` 文件是跨语言的核心契约
4. **参考示例** — `examples/` 目录提供了可运行的配置和插件示例
5. **查看 ADR** — 架构决策记录解释了关键设计选择的"为什么"

> **注意**：本文档集是设计方案，不是实现代码。所有代码示例均为说明接口契约的参考表达，Everflow 可用任意语言实现。
