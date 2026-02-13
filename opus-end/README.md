# Everflow - 7×24 数字员工团队核心引擎

> 框架无关的多 Agent 协作系统

## 项目概述

Everflow 是一个**纯 Kotlin** 实现的 AI Agent 协作系统核心引擎。它不依赖任何 Web 框架（Spring、Micronaut、Quarkus），而是提供纯净的核心能力，通过适配器模式与各种框架集成。

## 设计原则

```
┌──────────────────────────────────────────────────────────────────────┐
│                         设计原则                                       │
├──────────────────────────────────────────────────────────────────────┤
│                                                                      │
│  1. 框架无关 (Framework Agnostic)                                    │
│     └─ 核心代码不依赖 Spring/Micronaut/Quarkus                       │
│     └─ 通过适配层与各框架集成                                         │
│                                                                      │
│  2. 接口优先 (Interface First)                                       │
│     └─ 所有模块通过接口交互                                           │
│     └─ 实现可替换                                                    │
│                                                                      │
│  3. 依赖倒置 (Dependency Inversion)                                  │
│     └─ 高层模块不依赖低层模块                                         │
│     └─ 都依赖抽象                                                    │
│                                                                      │
│  4. 可插拔设计 (Pluggable)                                           │
│     └─ 使用 SPI 机制                                                 │
│     └─ 运行时发现和加载实现                                           │
│                                                                      │
│  5. 协程优先 (Coroutine First)                                       │
│     └─ 所有 I/O 操作都是挂起函数                                      │
│     └─ 支持结构化并发                                                │
│                                                                      │
└──────────────────────────────────────────────────────────────────────┘
```

## 模块结构

```
everflow/
├── everflow-core          # 核心抽象层 - 接口定义、领域模型、SPI 机制
├── everflow-llm           # LLM 客户端 - 多模型提供商抽象
├── everflow-tools         # 工具系统 - 工具注册、执行、权限
├── everflow-memory        # 记忆系统 - 持久化、向量索引、智慧累积
├── everflow-task          # 任务系统 - 任务定义、状态机、生命周期
├── everflow-agent         # Agent 系统 - Agent 定义、会话、委托
├── everflow-workflow      # 工作流引擎 - DAG 编排、并行执行
├── everflow-scheduler     # 调度系统 - Cron、心跳、事件触发
├── everflow-channel       # 通信系统 - 多渠道消息、消息路由
│
├── everflow-adapter-spring      # Spring Boot 适配器 (可选)
├── everflow-adapter-micronaut   # Micronaut 适配器 (可选)
├── everflow-adapter-quarkus     # Quarkus 适配器 (可选)
│
└── everflow-app-standalone      # 独立运行示例
```

## 模块依赖图

```
                              ┌─────────────────────────────────────────┐
                              │            适配器层 (Adapters)           │
                              │  (Spring / Micronaut / Quarkus / CLI)   │
                              └─────────────────┬───────────────────────┘
                                                │
           ┌────────────────────────────────────┼────────────────────────────────────┐
           │                                    │                                    │
           ▼                                    ▼                                    ▼
   ┌───────────────┐                   ┌───────────────┐                   ┌───────────────┐
   │   workflow    │                   │     agent     │                   │   scheduler   │
   │   工作流引擎   │◄─────────────────│   Agent 系统   │──────────────────►│   调度系统    │
   └───────┬───────┘                   └───────┬───────┘                   └───────┬───────┘
           │                                   │                                    │
           │            ┌──────────────────────┼──────────────────────┐            │
           │            │                      │                      │            │
           ▼            ▼                      ▼                      ▼            ▼
   ┌───────────────┐  ┌───────────────┐  ┌───────────────┐  ┌───────────────┐
   │     task      │  │    memory     │  │    tools      │  │   channel     │
   │   任务系统    │  │   记忆系统    │  │   工具系统    │  │   通信系统    │
   └───────┬───────┘  └───────┬───────┘  └───────┬───────┘  └───────┬───────┘
           │                  │                  │                  │
           └──────────────────┴────────┬─────────┴──────────────────┘
                                       │
                                       ▼
                              ┌───────────────┐
                              │     llm       │
                              │  LLM 客户端   │
                              └───────┬───────┘
                                       │
                                       ▼
                              ┌───────────────┐
                              │     core      │
                              │   核心抽象    │
                              └───────────────┘
```

## 快速开始

### 纯 Kotlin 使用

```kotlin
fun main() = runBlocking {
    // 构建引擎
    val everflow = Everflow.builder()
        .config(ConfigLoader.load("everflow.yaml"))
        .memory(FileMemoryStore("./memory"))
        .llm(AnthropicProvider(apiKey = env("ANTHROPIC_API_KEY")))
        .build()
    
    // 启动
    everflow.start()
    
    // 提交任务
    val result = everflow.submit("分析这个代码库的架构")
    println(result)
    
    // 关闭
    everflow.shutdown()
}
```

### CLI 使用

```bash
# 启动引擎
everflow start --daemon

# 提交任务
everflow run "分析这个代码库的架构"

# 与 Agent 对话
everflow agent chat developer

# 查看状态
everflow status

# 添加定时 LLM 任务
everflow cron add "daily-report" \
  --schedule "0 18 * * *" \
  --agent reporter \
  --task "生成今日工作报告"

# 生成 API 文档
everflow docs openapi --output openapi.json
```

### 配置示例

```yaml
# everflow.yaml
everflow:
  # LLM 配置
  llm:
    default-provider: anthropic
    providers:
      anthropic:
        api-key: ${ANTHROPIC_API_KEY}
        default-model: claude-sonnet-4
      openai:
        api-key: ${OPENAI_API_KEY}
        default-model: gpt-4o
  
  # Agent 配置
  agents:
    sisyphus:
      model: claude-opus-4
      thinking-level: high
      tools: [sessions_spawn, sessions_send, file_read]
    
    developer:
      model: claude-sonnet-4
      tools: [read, write, edit, exec, lsp_diagnostics]
  
  # 记忆配置
  memory:
    storage-path: ./memory
    vector:
      enabled: true
      index-path: ./memory/.vectors
  
  # 调度配置
  scheduler:
    enabled: true
    timezone: Asia/Shanghai
    heartbeat-interval: 30m
  
  # 国际化配置
  i18n:
    default-locale: zh-CN
    fallback-locale: en-US
```

## 文档索引

### 核心文档

| 文档 | 描述 |
|------|------|
| [系统架构总览](./details/系统架构总览.md) | 整体架构设计、分层、数据流 |
| [技术选型说明](./details/技术选型说明.md) | 技术栈选择和理由 |
| [模块依赖关系](./details/模块依赖关系.md) | 模块间依赖规则和约束 |
| [深度分析报告-2026.02](./details/深度分析报告-2026.02.md) | **技术趋势**、MCP协议升级、LLM多模型、Skills/Plugins系统、增强优先级 |
| [架构风险评估与渐进策略](./details/架构风险评估与渐进策略.md) | **风险识别**、过于理想化设计调整、渐进验证计划、LLM演进应对 |

### 模块文档

| 模块 | 文档 | 职责 |
|------|------|------|
| core | [核心模块](./details/模块-核心.md) | 基础接口、领域模型、SPI、事件总线 |
| llm | [LLM模块](./details/模块-LLM.md) | LLM 客户端抽象、多提供商支持 |
| tools | [工具模块](./details/模块-工具.md) | 工具注册、执行、权限控制 |
| memory | [记忆模块](./details/模块-记忆.md) | 持久化存储、向量检索、智慧累积 |
| task | [任务模块](./details/模块-任务.md) | 任务定义、状态机、生命周期 |
| agent | [Agent模块](./details/模块-Agent.md) | Agent 定义、会话管理、任务委托 |
| workflow | [工作流模块](./details/模块-工作流.md) | DAG 编排、依赖管理、并行执行 |
| scheduler | [调度模块](./details/模块-调度.md) | Cron 调度、心跳系统、事件触发 |
| channel | [通信模块](./details/模块-通信.md) | 多渠道消息、消息路由 |
| adapter | [适配器模块](./details/模块-适配器.md) | 框架适配、依赖注入桥接 |

### 指南

| 文档 | 描述 |
|------|------|
| [快速启动指南](./details/快速启动指南.md) | 5 分钟上手 |
| [扩展开发指南](./details/扩展开发指南.md) | 自定义 Agent、工具、渠道 |

### 补充文档 (参考 OpenClaw & Oh-My-OpenCode & UIP)

| 文档 | 描述 |
|------|------|
| [多渠道通信与群组消息](./details/补充-多渠道通信与群组消息.md) | DM 策略、配对系统、群组路由、消息分块、Gateway 架构 |
| [多Agent协作与后台任务](./details/补充-多Agent协作与后台任务.md) | 完整 Agent 角色体系、后台任务、TODO 强制、Ralph Loop |
| [技能系统与LSP工具](./details/补充-技能系统与LSP工具.md) | 技能定义、LSP 工具、AST-Grep、上下文注入 |
| [Hook系统与安全机制](./details/补充-Hook系统与安全机制.md) | 完整 Hook 事件、沙箱模式、安全检查、审计日志 |
| [通用交互协议UIP](./details/补充-通用交互协议UIP.md) | IM 无关协议、规范交互事件、能力协商、适配器接口 |
| [Agent间通信与协作](./details/补充-Agent间通信与协作.md) | 消息总线、多Agent讨论、共享黑板、Agent发现 |
| [Agent组模板与并行执行](./details/补充-Agent组模板与并行Session.md) | 多组并行、组模板定义、组内Session并行、跨组协作 |
| [可观测性与链路追踪](./details/补充-可观测性与链路追踪.md) | 全链路追踪、LLM对话溯源、Token消耗监控、成本统计 |

### 核心能力增强 (2026.02)

> 基于 Clawdbot、Anthropic MCP 协议等最新实践的能力升级

| 文档 | 描述 |
|------|------|
| [全能工具调用系统](./details/补充-全能工具调用系统.md) | **MCP协议**、本地/远程工具统一调用、工具自动发现、PATH工具、高级Exec执行 |
| [7×24自主运行引擎](./details/补充-7x24自主运行引擎.md) | **Gateway守护进程**、心跳调度、Cron定时任务、自愈引擎、FileWatcher事件监听 |
| [Clawdbot式记忆架构](./details/补充-Clawdbot式记忆架构.md) | **无限上下文**、Daily Notes日记、MEMORY.md长期记忆、LanceDB向量+BM25混合搜索 |
| [审计回放与追踪系统](./details/补充-审计回放与追踪系统.md) | **完整链路追踪**、TraceContext传播、会话录制、审计日志、回放引擎、Markdown导出 |

### 新增补充文档 (2026.02)

| 文档 | 描述 |
|------|------|
| [CLI 设计](./details/补充-CLI设计.md) | 命令行接口设计、命令结构、交互模式 |
| [接口文档设计](./details/补充-接口文档设计.md) | OpenAPI 自动生成、多格式输出、版本管理 |
| [国际化设计](./details/补充-国际化设计.md) | i18n 架构、多语言支持、本地化格式 |
| [容灾设计](./details/补充-容灾设计.md) | 高可用、自动恢复、备份策略、优雅降级 |
| [并发控制设计](./details/补充-并发控制设计.md) | 锁机制、资源访问、冲突解决、死锁预防 |
| [任务取消传播设计](./details/补充-任务取消传播设计.md) | 取消信号传播、级联取消、资源清理 |
| [外部集成设计](./details/补充-外部集成设计.md) | REST API、WebSocket、Webhook、SDK、IDE 插件 |
| [Cron 模块更新](./details/补充-Cron模块更新.md) | **LLM 任务触发**、Agent 定时任务、智能调度 |

## 版本兼容

| 依赖 | 最低版本 | 推荐版本 |
|------|---------|---------|
| Kotlin | 1.9+ | 2.0+ |
| Java | 17+ | 21+ |
| Coroutines | 1.7+ | 1.8+ |

### 框架适配器兼容

| 框架 | 支持版本 |
|------|---------|
| Spring Boot | 3.2+ |
| Micronaut | 4.0+ |
| Quarkus | 3.0+ |

## License

Apache License 2.0
