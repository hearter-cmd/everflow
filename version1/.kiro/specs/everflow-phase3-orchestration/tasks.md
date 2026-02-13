# Implementation Plan: Everflow Phase 3 — 编排与调度

## Overview

实现 3 个新 Gradle 模块的核心接口、数据模型和基础实现（P0 优先级）。按模块顺序递进：构建配置 → everflow-workflow → everflow-scheduler → everflow-channel。所有代码使用 Kotlin，遵循 Kotest FunSpec + 中文测试名约定。Phase 2 接口在测试中通过 MockK 模拟。

## Tasks

- [ ] 1. 构建配置与模块脚手架
  - [ ] 1.1 更新 settings.gradle.kts，include 3 个新模块
    - 添加 everflow-workflow、everflow-scheduler、everflow-channel
    - _Requirements: 1.1_
  - [ ] 1.2 创建 everflow-workflow/build.gradle.kts
    - 依赖：everflow-core (api)、everflow-task (api)、everflow-agent (api)、kotlinx-serialization-json、kaml
    - 测试依赖：kotest-runner、kotest-assertions、kotest-property、mockk、coroutines-test、logback-classic (testRuntimeOnly)
    - _Requirements: 1.2, 1.5_
  - [ ] 1.3 创建 everflow-scheduler/build.gradle.kts
    - 依赖：everflow-core (api)、everflow-task (api)、everflow-workflow (api)
    - 测试依赖同上
    - _Requirements: 1.3, 1.5_
  - [ ] 1.4 创建 everflow-channel/build.gradle.kts
    - 依赖：everflow-core (api)
    - 测试依赖同上
    - _Requirements: 1.4, 1.5_
  - [ ] 1.5 为每个模块创建 src/main/kotlin 和 src/test/kotlin 目录结构及包目录
    - everflow-workflow: com/everflow/workflow/{api,model,dag,engine,eval,parser,event}
    - everflow-scheduler: com/everflow/scheduler/{api,model,trigger,cron,impl,event}
    - everflow-channel: com/everflow/channel/{api,model,router,filter,format,memory,event}
    - 每个模块 src/test/resources 下创建 logback-test.xml
    - _Requirements: 1.1_

- [ ] 2. Checkpoint — 确保 3 个新模块编译通过
  - 运行 `./gradlew build`，确保所有模块编译成功

- [ ] 3. everflow-workflow 数据模型
  - [ ] 3.1 创建 `model/WorkflowState.kt` — WorkflowState 枚举（7 种状态）和 StepState 枚举（7 种状态）
    - _Requirements: 3.1, 3.2_
  - [ ] 3.2 创建 `model/FailureStrategy.kt` — FailureStrategy 枚举（4 种策略）
    - _Requirements: 2.4_
  - [ ] 3.3 创建 `model/InputDefinition.kt` — InputDefinition 值对象（@Serializable）
    - _Requirements: 2.3_
  - [ ] 3.4 创建 `model/StepDefinition.kt` — StepDefinition 值对象（@Serializable，含 init 校验）
    - _Requirements: 2.2_
  - [ ] 3.5 创建 `model/WorkflowDefinition.kt` — WorkflowDefinition 值对象（@Serializable，含 init 校验）
    - _Requirements: 2.1_
  - [ ] 3.6 创建 `model/StepResult.kt` 和 `model/WorkflowResult.kt` — 执行结果值对象
    - _Requirements: 3.3, 3.4_
  - [ ] 3.7 创建 `model/WorkflowStatus.kt` — 工作流运行时状态值对象
    - _Requirements: 3.5_
  - [ ]* 3.8 创建 `model/WorkflowModelsTest.kt` — 值对象单元测试和属性测试 (Property 1)
    - **Property 1: 工作流定义模型拒绝非法参数**
    - _Validates: Requirements 2.1, 2.2_

- [ ] 4. everflow-workflow DAG
  - [ ] 4.1 创建 `dag/DAG.kt` — DAG 数据类（nodes、edges、getStartNodes、getDependencies、getDependents、topologicalSort、getParallelGroups）
    - _Requirements: 4.1, 4.7, 4.8, 4.9_
  - [ ] 4.2 创建 `dag/DAGBuilder.kt` — DAG 构建器（链式 API、fromSteps、build 含验证）
    - _Requirements: 4.2, 4.3, 4.4_
  - [ ] 4.3 创建 `dag/DAGValidator.kt` — DAG 验证器（ValidationResult 密封接口）
    - _Requirements: 4.5, 4.6_
  - [ ]* 4.4 创建 `dag/DAGBuilderTest.kt` — DAG 测试 (Property 2, 3, 4, 5)
    - **Property 2: DAG 环检测正确性**
    - **Property 3: DAG 拓扑排序有效性**
    - **Property 4: DAG 并行分组正确性**
    - **Property 5: DAG 起始节点正确性**
    - _Validates: Requirements 4.4, 4.6, 4.7, 4.8, 4.9_

- [ ] 5. everflow-workflow 条件求值与变量插值
  - [ ] 5.1 创建 `eval/ConditionEvaluator.kt` — 条件求值器（支持 == 和 != 表达式）
    - _Requirements: 6.1, 6.2, 6.3, 6.4_
  - [ ] 5.2 创建 `eval/VariableInterpolator.kt` — 变量插值器（${xxx} 占位符替换）
    - _Requirements: 7.1, 7.2, 7.3, 7.4_
  - [ ]* 5.3 创建 `eval/ConditionEvaluatorTest.kt` — 条件求值和变量插值测试 (Property 7, 8)
    - **Property 7: ConditionEvaluator 正确性**
    - **Property 8: VariableInterpolator 完整性**
    - _Validates: Requirements 6.1-6.4, 7.1-7.3_

- [ ] 6. everflow-workflow YAML 解析
  - [ ] 6.1 创建 `api/WorkflowParser.kt` — WorkflowParser 和 WorkflowPrinter 接口
    - _Requirements: 8.1_
  - [ ] 6.2 创建 `parser/YamlWorkflowParser.kt` — YAML 解析器实现（使用 kaml）
    - _Requirements: 8.2, 8.3, 8.4_
  - [ ]* 6.3 创建 `parser/YamlWorkflowParserTest.kt` — YAML 解析测试 (Property 9)
    - **Property 9: WorkflowDefinition YAML 解析往返一致性**
    - _Validates: Requirements 8.2, 8.5_

- [ ] 7. everflow-workflow 引擎与事件
  - [ ] 7.1 创建 `api/WorkflowEngine.kt` — WorkflowEngine 接口（extends Lifecycle）
    - _Requirements: 5.1, 5.2_
  - [ ] 7.2 创建 `event/WorkflowEvents.kt` — StepStartedEvent、StepCompletedEvent、StepFailedEvent
    - _Requirements: 9.1, 9.2, 9.3, 9.4_
  - [ ] 7.3 创建 `engine/DefaultWorkflowEngine.kt` — 工作流引擎实现（DAG 构建、分组执行、条件评估、变量插值、事件发布）
    - 使用 mock SessionManager 执行步骤
    - _Requirements: 5.3, 5.4, 5.5, 5.6, 5.7, 5.8, 5.9, 5.10_
  - [ ]* 7.4 创建 `engine/WorkflowExecutorTest.kt` — 工作流引擎测试 (Property 6)
    - **Property 6: 工作流执行遵循 DAG 顺序**
    - 测试失败策略（STOP、CONTINUE）
    - 测试条件跳过、变量传递、事件发布
    - _Validates: Requirements 5.3, 5.4, 5.5, 5.6, 5.7_

- [ ] 8. Checkpoint — 确保 everflow-workflow 模块测试通过
  - 确保所有测试通过，ask the user if questions arise.

- [ ] 9. everflow-scheduler 数据模型
  - [ ] 9.1 创建 `model/JobType.kt` — JobType 枚举和 JobState 枚举
    - _Requirements: 12.2, 12.3_
  - [ ] 9.2 创建 `model/JobConfig.kt` — JobConfig 值对象
    - _Requirements: 12.4_
  - [ ] 9.3 创建 `model/ScheduledJob.kt` — ScheduledJob 值对象（含 init 校验）
    - _Requirements: 12.1_
  - [ ] 9.4 创建 `model/JobResult.kt` — JobResult 值对象
    - _Requirements: 12.5_
  - [ ]* 9.5 创建 `model/SchedulerModelsTest.kt` — 值对象测试 (Property 13)
    - **Property 13: ScheduledJob 验证**
    - _Validates: Requirements 12.1_

- [ ] 10. everflow-scheduler 触发器
  - [ ] 10.1 创建 `trigger/Trigger.kt` — Trigger 接口
    - _Requirements: 10.1_
  - [ ] 10.2 创建 `trigger/CronTrigger.kt` — CronTrigger 实现
    - _Requirements: 10.2_
  - [ ] 10.3 创建 `trigger/IntervalTrigger.kt` — IntervalTrigger 实现
    - _Requirements: 10.3_
  - [ ] 10.4 创建 `trigger/OnceTrigger.kt` — OnceTrigger 实现
    - _Requirements: 10.4_
  - [ ] 10.5 创建 `trigger/EventTrigger.kt` — EventTrigger 实现
    - _Requirements: 10.5_
  - [ ]* 10.6 创建 `trigger/TriggerTest.kt` — 触发器测试 (Property 10, 11)
    - **Property 10: IntervalTrigger nextFireTime 正确性**
    - **Property 11: OnceTrigger nextFireTime 正确性**
    - _Validates: Requirements 10.3, 10.4_

- [ ] 11. everflow-scheduler CronExpression
  - [ ] 11.1 创建 `cron/CronField.kt` — CronField 数据类（字段解析：*、?、-、,、/）
    - _Requirements: 11.2_
  - [ ] 11.2 创建 `cron/CronExpression.kt` — CronExpression 解析器（5 字段和 6 字段格式、nextFireTime、matches）
    - _Requirements: 11.1, 11.3, 11.4, 11.5, 11.6_
  - [ ]* 11.3 创建 `cron/CronExpressionTest.kt` — CronExpression 测试 (Property 12)
    - **Property 12: CronExpression nextFireTime 有效性**
    - 测试具体模式："0 * * * *"、"*/5 * * * *"、"0 9 * * 1-5"、"0 0 1 * *"
    - _Validates: Requirements 11.1, 11.5, 11.6_

- [ ] 12. everflow-scheduler 调度器与事件
  - [ ] 12.1 创建 `api/Scheduler.kt` — Scheduler 接口（extends Lifecycle）
    - _Requirements: 13.1_
  - [ ] 12.2 创建 `event/SchedulerEvents.kt` — JobScheduledEvent、JobStartedEvent、JobCompletedEvent、JobFailedEvent、JobCancelledEvent
    - _Requirements: 14.1, 14.2, 14.3, 14.4, 14.5, 14.6_
  - [ ] 12.3 创建 `impl/DefaultScheduler.kt` — 默认调度器实现（tick 轮询、异步执行、状态更新、事件发布）
    - _Requirements: 13.2, 13.3, 13.4, 13.5, 13.6, 13.7, 13.8_
  - [ ]* 12.4 创建 `impl/DefaultSchedulerTest.kt` — 调度器测试
    - 测试 schedule/cancel/pause/resume/trigger 行为
    - 测试事件发布
    - _Validates: Requirements 13.3, 13.5, 13.6, 13.7, 13.8_

- [ ] 13. Checkpoint — 确保 everflow-scheduler 模块测试通过
  - 确保所有测试通过，ask the user if questions arise.

- [ ] 14. everflow-channel 数据模型
  - [ ] 14.1 创建 `model/ChannelType.kt` — ChannelType 枚举
    - _Requirements: 15.2_
  - [ ] 14.2 创建 `model/MessageFormat.kt` — MessageFormat 枚举和 AttachmentType 枚举
    - _Requirements: 15.6, 15.8_
  - [ ] 14.3 创建 `model/OutgoingMessage.kt` — OutgoingMessage、Attachment、Embed、EmbedField 值对象
    - _Requirements: 15.3, 15.7, 15.9, 15.10_
  - [ ] 14.4 创建 `model/IncomingMessage.kt` — IncomingMessage、Sender 值对象
    - _Requirements: 15.4, 15.5_
  - [ ] 14.5 创建 `model/SendResult.kt` — SendResult 密封接口（Success、Failure）
    - _Requirements: 15.11_

- [ ] 15. everflow-channel 通道接口与内存实现
  - [ ] 15.1 创建 `api/Channel.kt` — Channel 接口（extends Lifecycle）
    - _Requirements: 15.1_
  - [ ] 15.2 创建 `memory/InMemoryChannel.kt` — 内存通道实现（发送存储、接收注入）
    - _Requirements: 20.1, 20.2, 20.3, 20.4, 20.5_
  - [ ]* 15.3 创建 `memory/InMemoryChannelTest.kt` — 内存通道测试 (Property 18)
    - **Property 18: InMemoryChannel 发送/接收一致性**
    - _Validates: Requirements 20.2, 20.3, 20.4, 20.5_

- [ ] 16. everflow-channel 管理器
  - [ ] 16.1 创建 `api/ChannelManager.kt` — ChannelManager 接口（extends Lifecycle）
    - _Requirements: 16.1_
  - [ ] 16.2 创建 `api/DefaultChannelManager.kt` — ChannelManager 默认实现
    - _Requirements: 16.2, 16.3, 16.4, 16.5, 16.6_
  - [ ]* 16.3 创建 `api/DefaultChannelManagerTest.kt` — 通道管理器测试 (Property 14)
    - **Property 14: ChannelManager 注册/获取一致性**
    - _Validates: Requirements 16.2, 16.3_

- [ ] 17. everflow-channel 路由器、过滤器与格式化
  - [ ] 17.1 创建 `router/RoutingRule.kt` — RoutingRule 数据类
    - _Requirements: 17.2_
  - [ ] 17.2 创建 `router/MessageRouter.kt` — MessageRouter 实现
    - _Requirements: 17.1, 17.3, 17.4_
  - [ ] 17.3 创建 `filter/MessageFilters.kt` — MessageFilters 工具对象（6 个过滤器）
    - _Requirements: 18.1, 18.2, 18.3_
  - [ ] 17.4 创建 `format/MessageFormatter.kt` — MessageFormatter 接口
    - _Requirements: 19.1_
  - [ ] 17.5 创建 `format/MessageChunker.kt` — MessageChunker 实现（平台限制分块）
    - _Requirements: 19.2, 19.3, 19.4, 19.5_
  - [ ] 17.6 创建 `event/ChannelEvents.kt` — MessageReceivedEvent、MessageSentEvent、ChannelConnectedEvent、ChannelDisconnectedEvent
    - _Requirements: 21.1, 21.2, 21.3, 21.4, 21.5_
  - [ ]* 17.7 创建 `router/MessageRouterTest.kt` — 路由器测试 (Property 15)
    - **Property 15: MessageRouter 规则匹配**
    - _Validates: Requirements 17.3, 17.4_
  - [ ]* 17.8 创建 `filter/MessageFiltersTest.kt` — 过滤器测试 (Property 16)
    - **Property 16: MessageFilters 正确性**
    - _Validates: Requirements 18.1, 18.2, 18.3_
  - [ ]* 17.9 创建 `format/MessageChunkerTest.kt` — 分块器测试 (Property 17)
    - **Property 17: MessageChunker 遵循平台限制**
    - _Validates: Requirements 19.3, 19.4, 19.5_

- [ ] 18. Final checkpoint — 确保所有模块测试通过
  - 确保所有测试通过，ask the user if questions arise.

## Notes

- Tasks marked with `*` are optional and can be skipped for faster MVP
- Each task references specific requirements for traceability
- Checkpoints ensure incremental validation
- Property tests validate universal correctness properties
- Unit tests validate specific examples and edge cases
- Phase 2 接口（SessionManager、Agent 等）在测试中通过 MockK 模拟
