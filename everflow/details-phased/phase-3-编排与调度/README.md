# Phase 3: 编排与调度

> 工作流 DAG 编排、Cron 定时调度、多渠道通信
> 实现系统的自动化运行能力

## 目标

- 实现工作流引擎（DAG 构建、并行/串行执行）
- 实现 Cron 调度器和心跳系统
- 实现多渠道通信（Discord、Telegram、Slack 等）
- 实现消息路由和格式适配
- 实现 Cron 模块的 LLM 任务触发

## 对应模块

- `everflow-workflow`
- `everflow-scheduler`
- `everflow-channel`

## 包含文档

| 文档 | 说明 |
|------|------|
| 模块-工作流.md | DAG 编排、步骤执行、工作流状态管理 |
| 模块-调度.md | Cron 调度、心跳系统、事件触发 |
| 模块-通信.md | 通信渠道抽象、消息路由 |
| 补充-Cron模块更新.md | LLM 任务定时触发增强 |
| 补充-多渠道通信与群组消息.md | 多渠道设计和群组消息路由 |

## 协议定义

| 文件 | 说明 |
|------|------|
| protocols/orchestration/workflow.proto | 工作流服务协议 |
| protocols/orchestration/scheduler.proto | 调度器服务协议 |
| protocols/orchestration/channel.proto | 通信渠道服务协议 |
| schemas/workflow.schema.json | 工作流定义 JSON Schema |
| examples/workflows/code-review.yaml | 代码审查工作流示例 |

## 设计原则

- **协议驱动**：以 Protobuf 定义为服务契约，任何语言均可生成客户端/服务端代码
- **接口契约优先**：每个模块先定义接口契约，再提供参考实现
- **配置即声明**：工作流、调度规则均通过 YAML/JSON 声明，与实现语言解耦
- **快速接入**：提供最小可用默认配置，几行代码即可启动

## 前置条件

- Phase 0 + Phase 1 + Phase 2 完成

## 验收标准

- [ ] 工作流引擎支持 DAG 执行
- [ ] Cron 调度器支持标准 Cron 表达式
- [ ] 心跳系统定期执行
- [ ] 至少一个通信渠道可用
- [ ] 消息路由正确分发
