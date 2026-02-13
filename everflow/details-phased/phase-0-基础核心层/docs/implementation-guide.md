# Everflow 多语言实现指南

## 概述

所有语言实现都必须遵循 `protocols/` 中的 proto 定义和 `schemas/` 中的 JSON Schema。本文档描述各语言实现时的关键决策点。

## 通用实现要求

### 1. 异步模型

所有 I/O 操作（LLM 调用、文件读写、网络请求）必须是异步的。

| 语言 | 异步原语 | 推荐方案 |
|------|---------|---------|
| Java | CompletableFuture / Virtual Threads | JDK 21 Virtual Threads |
| Kotlin | suspend / Coroutines | kotlinx.coroutines |
| Go | goroutine + channel | 标准库 |
| TypeScript | async/await + Promise | 标准库 |
| Rust | async/await | tokio runtime |

### 2. 依赖注入

核心模块不依赖任何 DI 框架，使用构造函数注入。

```
// 伪代码 — 所有语言通用模式
AgentExecutor(
  llmProvider: LlmProvider,
  toolExecutor: ToolExecutor,
  memoryStore: MemoryStore,
  hookManager: HookManager,
  eventBus: EventBus
)
```

框架适配层（Spring/Micronaut/Quarkus/Gin/Express）负责将构造函数注入桥接到框架的 DI 容器。

### 3. EventBus 实现

```
interface EventBus {
  publish(event: Event)
  subscribe(event_type: string, handler: EventHandler)
  unsubscribe(event_type: string, handler: EventHandler)
}
```

| 模式 | 实现 |
|------|------|
| 单体 | 进程内 pub/sub（Java: SharedFlow/Disruptor, Go: channel, TS: EventEmitter, Rust: tokio::broadcast） |
| 分布式 | NATS JetStream / Redis Streams |

### 4. Plugin Registry

```
interface PluginRegistry {
  scan(paths: List<string>)     // 扫描 manifest.json
  get(interface: string, name: string) → Plugin?
  getAll(interface: string) → List<Plugin>
  getDefault(interface: string) → Plugin?  // 优先级最高的
}
```

实现步骤：
1. 扫描指定目录下的 `manifest.json` 文件
2. 校验 manifest 符合 `schemas/plugin.schema.json`
3. 按 interface 分组，按 priority 排序
4. 提供按名称和按接口查询的 API

### 5. Gateway 模式

所有跨 Bounded Context 的调用都通过 Gateway 接口：

```
interface AgentGateway {
  spawnSession(request) → session_id
  sendMessage(session_id, message) → response
  waitSession(session_id, timeout) → result
  cancelSession(session_id, reason) → void
}
```

单体实现直接调用本地对象，分布式实现通过 gRPC 调用远程服务。使用方通过接口编程，不感知部署模式。

### 6. 状态机校验

Task 和 Session 的状态转换必须在实现层校验。推荐使用状态转换表：

```
VALID_TRANSITIONS = {
  PENDING:            [QUEUED, CANCELLED],
  QUEUED:             [RUNNING, CANCELLED],
  RUNNING:            [COMPLETED, FAILED, CANCELLED, TIMED_OUT, PAUSED, WAITING_DEPENDENCY],
  PAUSED:             [RUNNING, CANCELLED],
  WAITING_DEPENDENCY: [RUNNING, CANCELLED],
  FAILED:             [QUEUED],  // retry
  // COMPLETED, CANCELLED, TIMED_OUT 是终态
}
```

### 7. 错误处理

使用 proto 定义的 ErrorCode 枚举。所有错误必须包含：
- code: ErrorCode 枚举值
- message: 人类可读的错误描述
- retryable: 是否可重试

### 8. 配置加载

优先级（高 → 低）：
1. 环境变量（`EVERFLOW_LLM_DEFAULT_PROVIDER`）
2. 命令行参数
3. 配置文件（everflow.yaml / everflow.json）
4. 代码默认值

配置文件必须通过 `schemas/everflow.schema.json` 校验。

---

## 语言特定指南

### Java / Kotlin

- 构建工具：Gradle (Kotlin DSL)
- proto 生成：`buf generate` 或 `protobuf-gradle-plugin`
- 异步：Kotlin Coroutines（推荐）或 Java Virtual Threads
- 序列化：protobuf-java + kotlinx.serialization（内部使用）
- HTTP 客户端：Ktor Client（Kotlin）或 Java HttpClient
- 测试：Kotest + MockK（Kotlin）或 JUnit 5 + Mockito（Java）

### Go

- 构建工具：Go Modules
- proto 生成：`buf generate`
- 异步：goroutine + channel + context.Context
- 序列化：google.golang.org/protobuf
- HTTP 客户端：net/http 或 resty
- 测试：testing + testify

### TypeScript

- 构建工具：pnpm + tsup
- proto 生成：`buf generate`（@bufbuild/protobuf）
- 异步：async/await
- 序列化：@bufbuild/protobuf
- HTTP 客户端：fetch 或 undici
- 测试：vitest

### Rust

- 构建工具：Cargo
- proto 生成：prost + tonic
- 异步：tokio
- 序列化：prost
- HTTP 客户端：reqwest
- 测试：cargo test + mockall

---

## 实现优先级

```
Phase 0:   定义所有 proto + schema ✅
Phase 0.5: 选择一种语言实现核心（推荐 Kotlin）
           - Core BC: EventBus, HookManager, ConfigLoader, PluginRegistry
           - LLM BC: AnthropicProvider
           - Tool BC: read, write, edit, bash
           - Memory BC: FileMemoryStore
Phase 1:   完成 LLM + Tool + Memory 全部实现
Phase 2:   Agent BC: Session, AgentExecutor, DelegationService
Phase 3:   Orchestration BC: WorkflowEngine, Scheduler, Channel
Phase 4:   框架适配器 + CLI
Phase 5:   Collaboration BC + Observe BC
Phase 6:   Resilience BC + 分布式预留实现
```
