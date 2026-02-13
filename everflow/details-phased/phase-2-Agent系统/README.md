# Phase 2: Agent 系统

> Agent 定义、会话管理、执行引擎、任务状态机
> 这是系统的核心业务层，实现 Agent 的完整生命周期

## 目标

- 实现 Agent 规格定义和工厂模式
- 实现 Agent 执行循环（无迭代限制）
- 实现会话管理器（创建、执行、等待、关闭）
- 实现任务状态机和任务管理器
- 实现任务委托服务
- 注册内置 Agent（Sisyphus、Oracle、Developer 等）

## 设计原则

| 原则 | 说明 |
|------|------|
| 协议驱动 | 所有核心接口通过 Protobuf 定义，实现语言无关 |
| 行为契约 | 文档描述"做什么"而非"怎么做"，实现可自由选择语言和框架 |
| 快速验证 | 每个模块提供最小可运行的验证路径，便于快速接入和测试 |

## 对应模块

- `everflow-agent`
- `everflow-task`

## 包含文档

| 文档 | 说明 |
|------|------|
| 模块-Agent.md | Agent 接口、规格、工厂、会话、执行引擎、内置 Agent |
| 模块-任务.md | 任务定义、状态机、队列、依赖图 |
| 补充-技能系统与LSP工具.md | Agent Skills 标准、LSP 工具集成 |
| 补充-任务取消传播设计.md | 任务取消机制与级联传播 |

## 协议文件

| 协议 | 路径 | 说明 |
|------|------|------|
| agent.proto | `protocols/agent/agent.proto` | Agent 规格、状态、会话、委托、gRPC 服务 |
| task.proto | `protocols/agent/task.proto` | 任务状态机、任务模型、状态转换 |

> 协议文件是跨语言的"真相之源"，所有实现必须与协议保持一致。

## 前置条件

- Phase 0 + Phase 1 完成

## 验收标准

- [ ] 单 Agent 可执行任务并返回结果
- [ ] 会话管理器支持 spawn/await/cancel
- [ ] 任务状态机转换正确
- [ ] 任务依赖图支持拓扑排序
- [ ] 内置 Agent 规格注册完成

## 快速验证路径

最小可运行验证（推荐用任何你熟悉的语言）：

```
1. 实现 Agent 接口 → 硬编码一个 EchoAgent（直接回显输入）
2. 实现 SessionManager → 创建会话、发送消息、获取结果
3. 实现 TaskStateMachine → 验证所有合法/非法状态转换
4. 集成 LLM → 替换 EchoAgent 为真实 LLM 调用
5. 添加 Tool 支持 → Agent 循环中处理工具调用
```
