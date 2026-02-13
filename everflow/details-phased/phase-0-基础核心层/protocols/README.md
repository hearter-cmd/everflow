# Everflow Protocols

> 语言无关的协议定义层 — Single Source of Truth

## 概述

本目录包含 Everflow 系统的所有协议定义，使用 Protocol Buffers 定义数据结构和 gRPC 服务接口。

所有语言的实现（Java/Kotlin, Go, TypeScript, Rust）都从这些协议文件生成代码。

## 目录结构

```
protocols/
├── core/                     # Phase 0: 基础核心协议
│   ├── common.proto          # 通用类型、消息模型、错误码
│   ├── event.proto           # 事件系统
│   ├── hook.proto            # Hook 系统
│   └── lifecycle.proto       # 生命周期、健康检查
│
├── llm/                      # Phase 1: LLM 协议
│   └── llm.proto             # 请求/响应、模型信息、LlmService
│
├── tool/                     # Phase 1: 工具协议
│   └── tool.proto            # 工具定义、执行结果、权限策略、ToolService
│
├── skill/                    # Phase 1: 技能协议
│   └── skill.proto           # 技能定义、触发器、激活、SkillService
│
├── memory/                   # Phase 1: 记忆协议
│   └── memory.proto          # 记忆/智慧/检索模型、MemoryService
│
├── agent/                    # Phase 2: Agent 协议
│   ├── agent.proto           # Agent 规格、Session、委托、AgentService
│   └── task.proto            # 任务状态机
│
├── orchestration/            # Phase 3: 编排协议
│   ├── workflow.proto        # DAG 工作流、WorkflowService
│   ├── scheduler.proto       # Cron 调度、SchedulerService
│   └── channel.proto         # 通信渠道、ChannelService
│
├── collaboration/            # Phase 5: 多 Agent 协作协议
│   └── collaboration.proto   # 后台任务、Agent 组、智能委托、TODO、黑板
│
├── observe/                  # Phase 5: 可观测性协议
│   └── observe.proto         # Trace/Span、Token 追踪、指标、审计日志
│
├── resilience/               # Phase 6: 容灾与分布式预留协议
│   └── resilience.proto      # 熔断器、重试、降级、StateStore、Lock、Registry
│
├── buf.yaml                  # Buf 构建配置
└── buf.gen.yaml              # 代码生成目标配置
```

## 代码生成

```bash
# 安装 buf
# https://buf.build/docs/installation

# 生成所有语言的代码
buf generate

# 检查协议兼容性（防止破坏性变更）
buf breaking --against '.git#branch=main'

# Lint 检查
buf lint
```

## 设计原则

1. **协议即契约** — 所有跨模块通信都通过 protobuf 定义
2. **向后兼容** — 新增字段不破坏已有实现
3. **事件类型用字符串** — `event_type` 用 "domain.action" 格式，不用枚举，方便扩展
4. **Service 定义是分布式预留** — 单体模式下直接函数调用，分布式时切换为 gRPC
5. **Plugin Manifest 替代 SPI** — 语言无关的插件发现机制，见 `../schemas/plugin.schema.json`
