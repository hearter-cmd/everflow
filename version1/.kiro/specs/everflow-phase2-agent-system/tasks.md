# Implementation Plan: Everflow Phase 2 — Agent系统

## Overview

实现 2 个新 Gradle 模块的核心接口、数据模型和基础实现（P0 优先级）。按模块顺序递进：构建配置 → everflow-task → everflow-agent。所有代码使用 Kotlin，遵循 Kotest FunSpec + 中文测试名约定。

## Tasks

- [x] 1. 构建配置与模块脚手架
  - [x] 1.1 更新 settings.gradle.kts，include 2 个新模块
    - 添加 everflow-task、everflow-agent
    - _Requirements: 1.1_
  - [x] 1.2 创建 everflow-task/build.gradle.kts
    - 依赖：everflow-core (api)
    - 测试依赖：kotest-runner、kotest-assertions、kotest-property、mockk、coroutines-test、logback-classic (testRuntimeOnly)
    - _Requirements: 1.2, 1.4_
  - [x] 1.3 创建 everflow-agent/build.gradle.kts
    - 依赖：everflow-core (api)、everflow-llm (api)、everflow-tools (api)、everflow-memory (implementation)、everflow-task (api)
    - 测试依赖同上
    - _Requirements: 1.3, 1.4_
  - [x] 1.4 为每个模块创建 src/main/kotlin 和 src/test/kotlin 目录结构及包目录
    - everflow-task: com/everflow/task/{api,model,state,queue,dependency,cancel,event}
    - everflow-agent: com/everflow/agent/{api,spec,model,session,executor,delegate,builtin,hook}
    - 每个模块 src/test/resources 下创建 logback-test.xml
    - _Requirements: 1.1_

- [x] 2. Checkpoint — 确保 2 个新模块编译通过
  - 运行 `./gradlew build`，确保所有模块编译成功

- [x] 3. everflow-task 数据模型
  - [x] 3.1 创建 `model/TaskState.kt` — TaskState 枚举（10 种状态）
    - _Requirements: 2.1_
  - [x] 3.2 创建 `model/TaskPriority.kt` — TaskPriority 枚举（6 级，实现 Comparable）
    - _Requirements: 2.2, 2.3_
  - [x] 3.3 创建 `model/TaskMetadata.kt` — TaskMetadata 值对象
    - _Requirements: 3.3_
  - [x] 3.4 创建 `model/Task.kt` — Task 数据类
    - _Requirements: 3.2_
  - [x] 3.5 创建 `model/TaskDefinition.kt` — TaskDefinition 值对象（含 createTask 工厂方法）
    - _Requirements: 3.1, 3.4_
  - [x] 3.6 创建 `model/TaskResult.kt` — TaskResult 密封接口（Success、Failure、Cancelled）和 Artifact、ArtifactType
    - _Requirements: 4.1, 4.2_
  - [x] 3.7 创建 `model/TaskFilter.kt` — TaskFilter 值对象
    - _Requirements: 6.10_
  - [x] 3.8 创建 `model/TaskModelsTest.kt` — 值对象单元测试和属性测试 (Property 6, 7)
    - _Validates: Requirements 2.1, 2.2, 3.1, 3.4_

- [x] 4. everflow-task 状态机
  - [x] 4.1 创建 `state/TaskStateMachine.kt` — 状态机实现（合法转换表、转换副作用）
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6, 5.7, 5.8, 5.9, 5.10_
  - [x] 4.2 创建 `state/TaskStateMachineTest.kt` — 状态机测试 (Property 1, 2, 3, 4, 5)
    - _Validates: Requirements 5.1-5.10_

- [x] 5. everflow-task 优先级队列
  - [x] 5.1 创建 `api/TaskQueue.kt` — TaskQueue 接口
    - _Requirements: 7.1_
  - [x] 5.2 创建 `queue/PriorityTaskQueue.kt` — 优先级队列实现
    - _Requirements: 7.2, 7.3, 7.4_
  - [x] 5.3 创建 `queue/PriorityTaskQueueTest.kt` — 队列测试 (Property 8, 9)
    - _Validates: Requirements 7.2, 7.3, 7.4_

- [x] 6. everflow-task 依赖图
  - [x] 6.1 创建 `dependency/DependencyGraph.kt` — 依赖图实现（环检测、拓扑排序、并行分组）
    - _Requirements: 8.1, 8.2, 8.3, 8.4, 8.5, 8.6, 8.7, 8.8_
  - [x] 6.2 创建 `dependency/DependencyGraphTest.kt` — 依赖图测试 (Property 10, 11, 12)
    - _Validates: Requirements 8.3, 8.4, 8.5, 8.7_

- [x] 7. everflow-task 取消令牌
  - [x] 7.1 创建 `cancel/CancellationReason.kt` — CancellationReason 密封接口
    - _Requirements: 9.6_
  - [x] 7.2 创建 `cancel/CancellationToken.kt` — CancellationToken 实现
    - _Requirements: 9.1, 9.2, 9.3, 9.4, 9.5, 9.7, 9.8, 9.9, 9.10_
  - [x] 7.3 创建 `cancel/TaskCancelledException.kt` — TaskCancelledException 异常
    - _Requirements: 9.10_
  - [x] 7.4 创建 `cancel/CancellationTokenTest.kt` — 取消令牌测试 (Property 13, 14)
    - _Validates: Requirements 9.3, 9.4, 9.8, 9.9_

- [x] 8. everflow-task 事件
  - [x] 8.1 创建 `event/TaskEvents.kt` — TaskStateChangedEvent、TaskAssignedEvent
    - _Requirements: 10.1, 10.2, 10.3_

- [x] 9. everflow-task 任务管理器
  - [x] 9.1 创建 `api/TaskManager.kt` — TaskManager 接口
    - _Requirements: 6.1_
  - [x] 9.2 创建 `api/DefaultTaskManager.kt` — TaskManager 默认实现
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6, 6.7, 6.8, 6.9, 6.10_
  - [x] 9.3 创建 `api/DefaultTaskManagerTest.kt` — 任务管理器测试 (Property 20, 21)
    - _Validates: Requirements 6.2, 6.5, 6.7, 6.8_

- [x] 10. Checkpoint — 确保 everflow-task 模块测试通过

- [x] 11. everflow-agent 规格与模型
  - [x] 11.1 创建 `spec/AgentRole.kt` — AgentRole 枚举
    - _Requirements: 11.1_
  - [x] 11.2 创建 `spec/AgentState.kt` — AgentState 枚举
    - _Requirements: 11.3_
  - [x] 11.3 创建 `spec/AgentSpec.kt` — AgentSpec 值对象
    - _Requirements: 11.2_
  - [x] 11.4 创建 `model/AgentContext.kt` — AgentContext 值对象
    - _Requirements: 12.2_
  - [x] 11.5 创建 `model/AgentResult.kt` — AgentResult 密封接口和 AgentChunk
    - _Requirements: 12.3, 12.4_
  - [x] 11.6 创建 `model/SessionModels.kt` — SessionState、SessionResult、SessionOptions 值对象
    - _Requirements: 14.1, 14.2, 14.3_
  - [x] 11.7 创建 `delegate/DelegateModels.kt` — DelegateTask、DelegateStatus、DelegateResult 值对象
    - _Requirements: 16.1, 16.2_
  - [x] 11.8 创建 `spec/AgentSpecTest.kt` — AgentSpec 值对象测试 (Property 15)
    - _Validates: Requirements 11.2_
  - [x] 11.9 创建 `model/AgentModelsTest.kt` — AgentContext、AgentResult 等值对象测试 (Property 19)
    - _Validates: Requirements 12.2, 12.3, 16.1_

- [x] 12. everflow-agent 接口
  - [x] 12.1 创建 `api/Agent.kt` — Agent 接口
    - _Requirements: 12.1_
  - [x] 12.2 创建 `api/AgentFactory.kt` — AgentFactory 接口
    - _Requirements: 13.1_
  - [x] 12.3 创建 `api/AgentSession.kt` — AgentSession 接口
    - _Requirements: 14.4_
  - [x] 12.4 创建 `api/SessionManager.kt` — SessionManager 接口
    - _Requirements: 14.5_
  - [x] 12.5 创建 `executor/AgentExecutor.kt` — AgentExecutor 接口
    - _Requirements: 15.1_
  - [x] 12.6 创建 `delegate/DelegationService.kt` — DelegationService 接口
    - _Requirements: 16.3_

- [x] 13. everflow-agent 内置 Agent
  - [x] 13.1 创建 `builtin/BuiltinAgents.kt` — 6 个内置 Agent 规格
    - _Requirements: 17.1, 17.2, 17.3, 17.4_
  - [x] 13.2 创建 `builtin/BuiltinAgentsTest.kt` — 内置 Agent 测试 (Property 18)
    - _Validates: Requirements 17.1, 17.2_

- [x] 14. everflow-agent 工厂实现
  - [x] 14.1 创建 `api/DefaultAgentFactory.kt` — AgentFactory 默认实现
    - _Requirements: 13.1, 13.2, 13.3_
  - [x] 14.2 创建 `api/DefaultAgentFactoryTest.kt` — 工厂测试 (Property 16, 17)
    - _Validates: Requirements 13.2, 13.3_

- [x] 15. everflow-agent 执行引擎
  - [x] 15.1 创建 `executor/AgentLoop.kt` — Agent 循环实现
    - _Requirements: 15.1, 15.2, 15.3, 15.4, 15.5, 15.6, 15.7_
  - [x] 15.2 创建 `executor/AgentLoopTest.kt` — Agent 循环测试
    - _Validates: Requirements 15.2, 15.3, 15.4, 15.5, 15.6, 15.7_

- [x] 16. everflow-agent Hook
  - [x] 16.1 创建 `hook/TodoEnforcerHook.kt` — TODO 强制执行 Hook
    - _Requirements: 18.1_
  - [x] 16.2 创建 `hook/SafetyHook.kt` — 安全检查 Hook
    - _Requirements: 18.2_
  - [x] 16.3 创建 `hook/AgentHooksTest.kt` — Hook 测试
    - _Validates: Requirements 18.1, 18.2_

- [x] 17. everflow-agent 委托服务
  - [x] 17.1 创建 `delegate/DefaultDelegationService.kt` — 委托服务实现
    - _Requirements: 16.3, 16.4, 16.5_
  - [x] 17.2 创建 `delegate/DelegationServiceTest.kt` — 委托服务测试
    - _Validates: Requirements 16.4, 16.5_

- [x] 18. everflow-agent 会话管理
  - [x] 18.1 创建 `session/DefaultAgentSession.kt` — AgentSession 默认实现
    - _Requirements: 14.4_
  - [x] 18.2 创建 `session/DefaultSessionManager.kt` — SessionManager 默认实现
    - _Requirements: 14.5, 14.6, 14.7_
  - [x] 18.3 创建 `session/DefaultSessionManagerTest.kt` — 会话管理器测试
    - _Validates: Requirements 14.5, 14.6, 14.7_

- [x] 19. Final checkpoint — 确保所有模块测试通过
