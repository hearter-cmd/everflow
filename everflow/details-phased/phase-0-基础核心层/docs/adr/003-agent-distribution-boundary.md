# ADR-003: Agent 作为分布式边界

## 状态
已接受

## 上下文
系统需要在单体模式下运行，但为分布式做好准备。需要确定哪些组件可以独立部署。

## 决策
Agent 是唯一的分布式边界。AgentService 通过 Gateway 接口抽象，单体模式下直接函数调用，分布式模式下切换为 gRPC 远程调用。其他组件（Workflow、Scheduler、Memory 等）保持在同一进程内。

## 理由
- Agent 是最自然的分布式单元：每个 Agent 有独立的 LLM 调用、工具执行、记忆访问
- Agent 之间通过消息通信，天然适合远程调用
- Orchestrator 和 Agent Worker 分离后，可以水平扩展 Worker
- 其他组件（EventBus、Config、Scheduler）在单体内更简单高效

## 架构

```
单体模式：
  [Orchestrator + Agent Workers] — 同一进程

分布式模式：
  [Orchestrator] ←gRPC→ [Agent Worker 1]
                 ←gRPC→ [Agent Worker 2]
                 ←gRPC→ [Agent Worker N]
  
  共享：EventBus(NATS), StateStore(Redis), Config(etcd)
```

## Gateway 接口

```
interface AgentGateway {
  spawnSession(request) → session_id
  sendMessage(session_id, message) → response
  waitSession(session_id, timeout) → result
  cancelSession(session_id) → void
}

LocalAgentGateway  — 进程内直接调用
RemoteAgentGateway — gRPC 远程调用
```

## 后果
- WorkflowEngine 通过 AgentGateway 调用 Agent，不感知部署模式
- EventBus 需要支持切换实现（InMemory → NATS/Redis Streams）
- 需要实现 StateStore、DistributedLock 的本地和远程版本
