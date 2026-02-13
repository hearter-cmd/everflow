# ADR-004: DDD Bounded Context 划分

## 状态
已接受

## 上下文
系统包含多个领域概念，需要明确的边界划分以保证高内聚低耦合。

## 决策
划分 7 个 Bounded Context，每个 BC 对应一组 proto 文件和一个独立的模块。

## Bounded Context 映射

| BC | 聚合根 | 领域服务 | proto 文件 |
|----|--------|---------|-----------|
| Core | — | EventBus, HookManager, ConfigLoader, PluginRegistry | core/*.proto |
| LLM | — | LlmManager | llm/llm.proto |
| Tool | — | ToolRegistry, ToolExecutor, PolicyChecker | tool/tool.proto |
| Memory | MemoryEntry | MemoryManager, WisdomExtractor, DocumentRetriever | memory/memory.proto |
| Agent | Session | AgentExecutor, DelegationService, SessionManager | agent/*.proto |
| Orchestration | WorkflowInstance | DAGEngine, Scheduler, ChannelManager | orchestration/*.proto |
| Collaboration | — | BackgroundTaskExecutor, SmartDelegation, TodoManager | collaboration/*.proto |

## BC 间通信规则

1. 同步调用：通过 Gateway 接口（可切换 Local/Remote）
2. 异步通信：通过 EventBus 发布领域事件
3. 禁止跨 BC 直接访问聚合根内部状态
4. 共享数据通过 proto 定义的值对象传递

## 聚合根不变量

Session（Agent BC）：
- messages 只能追加不能修改
- 状态转换必须遵循状态机
- cancel 必须级联到所有子 session

WorkflowInstance（Orchestration BC）：
- DAG 不能有环
- 节点只有前驱全部完成才能执行

Task（Agent BC）：
- 状态转换必须合法
- retry_count ≤ max_retries
