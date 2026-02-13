# Implementation Plan: Phase 0 消息通信基础设施

## Overview

在 `everflow-core` 模块内实现跨节点通信协议数据模型、节点注册与发现、中心化消息系统、JSON Schema 配置校验。新增 `messaging/` 和 `node/` 包，遵循现有代码风格（KDoc、init 校验、ConcurrentHashMap 线程安全、BaseEvent 事件继承）。所有代码使用 Kotlin，测试使用 Kotest FunSpec + 中文测试名。

## Tasks

- [x] 1. 新增依赖与 ErrorCode 扩展
  - [x] 1.1 在 `gradle/libs.versions.toml` 中新增 `json-schema-validator` 版本定义，在 `everflow-core/build.gradle.kts` 中添加 `implementation(libs.json.schema.validator)` 依赖
    - _Requirements: 8.6_
  - [x] 1.2 在 `EverflowException.kt` 的 ErrorCode 枚举中新增消息通信错误码段（800-899）：MESSAGING_SEND_FAILED(800)、MESSAGING_SUBSCRIPTION_ERROR(801)、NODE_NOT_FOUND(810)、NODE_ALREADY_EXISTS(811)
    - _Requirements: 7.5_
  - [x] 1.3 在 `IdGenerator.kt` 中新增 `messageId()` 方法，生成 `msg_` 前缀的 ID
    - _Requirements: 1.3_

- [x] 2. 消息通信协议数据模型
  - [x] 2.1 创建 `messaging/model/MessageType.kt` — MessageType 枚举（8 种类型：UNSPECIFIED, DIRECT, GROUP, BROADCAST, REQUEST, RESPONSE, EVENT, HEARTBEAT），@Serializable
    - _Requirements: 1.1_
  - [x] 2.2 创建 `messaging/model/Destination.kt` — Destination 密封接口（Agent, Group, Topic 三个子类型），@Serializable，init 校验非空
    - _Requirements: 1.2_
  - [x] 2.3 创建 `messaging/model/Envelope.kt` — Envelope 数据类（@Serializable，init 校验 messageId/fromNodeId/fromAgentId 非空，自定义 equals/hashCode 处理 ByteArray，companion 工厂方法 direct/group/broadcast）
    - _Requirements: 1.3, 1.4, 1.5_
  - [x] 2.4 创建 `messaging/model/EnvelopeTest.kt` — Envelope 值对象测试 (Property 1, 2, 3)
    - **Property 1: 值对象拒绝非法空白字段**
    - **Property 2: Envelope JSON 序列化往返一致性**
    - **Property 3: Envelope 工厂方法生成正确目的地类型**
    - _Validates: Requirements 1.3, 1.4, 1.5_

- [x] 3. 节点管理数据模型
  - [x] 3.1 创建 `node/model/NodeInfo.kt` — NodeInfo 数据类（init 校验 nodeId/machineId 非空）
    - _Requirements: 2.1_
  - [x] 3.2 创建 `node/model/NodeFilter.kt` — NodeFilter 数据类（matches 方法，AND 语义）
    - _Requirements: 2.2, 2.3_
  - [x] 3.3 创建 `node/model/RegisterResult.kt` — RegisterResult 密封接口（Success, AlreadyExists）和 HeartbeatResult 密封接口（Acknowledged, NodeNotFound）
    - _Requirements: 3.2, 3.3_
  - [x] 3.4 创建 `node/model/NodeModelsTest.kt` — 节点模型测试 (Property 1, 4)
    - **Property 1: 值对象拒绝非法空白字段**（NodeInfo 部分）
    - **Property 4: NodeFilter 匹配使用 AND 语义**
    - _Validates: Requirements 2.1, 2.2, 2.3_

- [x] 4. Checkpoint — 确保数据模型编译通过
  - 确保所有测试通过，ask the user if questions arise.

- [x] 5. 节点注册与发现
  - [x] 5.1 创建 `node/api/NodeRegistry.kt` — NodeRegistry 接口（register, heartbeat, discover, deregister, getNode, listNodes）
    - _Requirements: 3.1_
  - [x] 5.2 创建 `node/event/NodeEvents.kt` — NodeRegisteredEvent、NodeDeregisteredEvent（继承 BaseEvent）
    - _Requirements: 7.1, 7.2, 7.5_
  - [x] 5.3 创建 `node/impl/InMemoryNodeRegistry.kt` — 内存节点注册表实现（ConcurrentHashMap，EventBus 事件发布）
    - _Requirements: 4.1, 4.2, 4.3, 4.4, 4.5, 4.6, 4.7, 4.8_
  - [x] 5.4 创建 `node/impl/InMemoryNodeRegistryTest.kt` — 节点注册表测试 (Property 5, 6, 7, 8)
    - **Property 5: NodeRegistry 注册幂等性**
    - **Property 6: NodeRegistry 心跳正确性**
    - **Property 7: NodeRegistry discover 返回精确匹配集**
    - **Property 8: NodeRegistry deregister 移除节点**
    - _Validates: Requirements 4.2, 4.3, 4.4, 4.5, 4.6, 4.7_

- [x] 6. 消息中心
  - [x] 6.1 创建 `messaging/api/MessageHub.kt` — MessageHub 接口（extends Lifecycle）和 Subscription 函数式接口
    - _Requirements: 5.1, 5.2_
  - [x] 6.2 创建 `messaging/event/MessagingEvents.kt` — MessageSentEvent、MessageDeliveredEvent（继承 BaseEvent）
    - _Requirements: 7.3, 7.4, 7.5_
  - [x] 6.3 创建 `messaging/impl/InMemoryMessageHub.kt` — 内存消息中心实现（extends AbstractLifecycle，ConcurrentHashMap + CopyOnWriteArrayList，按 Destination 类型路由，EventBus 事件发布）
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6, 6.7, 6.8, 6.9, 6.10_
  - [x] 6.4 创建 `messaging/impl/InMemoryMessageHubTest.kt` — 消息中心测试 (Property 9, 10)
    - **Property 9: MessageHub 按目的地类型正确路由消息**
    - **Property 10: Subscription 取消后停止投递**
    - _Validates: Requirements 5.3, 5.4, 5.5, 5.6, 6.9_

- [x] 7. Checkpoint — 确保消息通信和节点管理测试通过
  - 确保所有测试通过，ask the user if questions arise.

- [x] 8. JSON Schema 配置校验
  - [x] 8.1 创建 `config/ConfigSchemaValidator.kt` — ConfigSchemaValidator 对象（SchemaValidationResult 密封接口、SchemaValidationError 数据类、validate 方法使用 networknt json-schema-validator）
    - _Requirements: 8.1, 8.2, 8.3, 8.4, 8.5, 8.6_
  - [x] 8.2 创建 `config/ConfigSchemaValidatorTest.kt` — JSON Schema 校验测试
    - 测试有效配置返回 Valid
    - 测试无效配置返回 Invalid 并包含正确的 path 和 message
    - 测试多个校验错误同时返回
    - _Validates: Requirements 8.4, 8.5_

- [x] 9. Final checkpoint — 确保所有测试通过
  - 确保所有测试通过，ask the user if questions arise.

## Notes

- Tasks marked with `*` are optional and can be skipped for faster MVP
- 所有代码位于 `everflow-core` 模块内，不新增 Gradle 模块
- 新增包：`com.everflow.core.messaging.{model,api,impl,event}`、`com.everflow.core.node.{model,api,impl,event}`
- 遵循现有代码风格：KDoc 注释、init 防御性校验、ConcurrentHashMap 线程安全
- Property tests 使用 Kotest `checkAll` + `arbitrary { }` DSL，每个属性至少 100 次迭代
