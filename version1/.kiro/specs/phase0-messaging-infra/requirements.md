# Requirements Document

## Introduction

Everflow Phase 0 消息通信基础设施补全。本需求覆盖审计报告中 Phase 0 剩余未实现的核心功能：跨节点通信协议（messaging.proto 对应的 Kotlin 数据模型）、节点注册与发现（NodeRegistry）、中心化消息系统（MessageHub），以及配置文件的 JSON Schema 运行时校验集成。

所有代码位于 `everflow-core` 模块内，不新增 Gradle 模块。Phase 0 阶段仅实现接口定义 + 内存实现（InMemory），实际分布式实现（gRPC 等）留待后续阶段。

所有代码遵循项目铁律：DDD 架构、编码规范（KDoc、命名、线程安全、防御性编程）、正确的设计模式。不依赖任何框架（无 Spring 依赖），纯 Kotlin 实现。

## Glossary

- **Envelope**: 消息信封值对象，跨节点通信的基本传输单元，包含发送方、目的地、消息类型、载荷、关联 ID 和追踪 ID
- **MessageType**: 消息类型枚举，定义通信协议支持的消息种类（DIRECT、GROUP、BROADCAST、REQUEST、RESPONSE、EVENT、HEARTBEAT）
- **Destination**: 消息目的地密封接口，表示消息的投递目标（Agent、Group 或 Topic）
- **NodeInfo**: 节点信息值对象，描述一个计算节点的标识、地址、能力和所属 Agent 列表
- **NodeFilter**: 节点过滤条件值对象，用于按能力、机器 ID 等条件发现节点
- **NodeRegistry**: 节点注册与发现接口，管理节点的注册、心跳、发现和注销
- **RegisterResult**: 注册结果密封接口（Success、AlreadyExists）
- **HeartbeatResult**: 心跳结果密封接口（Acknowledged、NodeNotFound）
- **MessageHub**: 消息中心接口，中心化消息总线，支持点对点、群组、主题和广播消息
- **Subscription**: 订阅句柄接口，用于取消订阅
- **InMemoryNodeRegistry**: 节点注册表的内存实现，用于单进程测试
- **InMemoryMessageHub**: 消息中心的内存实现，用于单进程测试
- **ConfigSchemaValidator**: 配置 JSON Schema 校验器，使用 everflow.schema.json 对配置文件做运行时校验

## Requirements

### Requirement 1: 消息通信协议数据模型

**User Story:** 作为开发者，我需要跨节点通信协议的 Kotlin 数据模型，使系统具备标准化的消息传输格式。

#### Acceptance Criteria

1. THE MessageType enum SHALL define exactly 8 values: UNSPECIFIED, DIRECT, GROUP, BROADCAST, REQUEST, RESPONSE, EVENT, HEARTBEAT
2. THE Destination sealed interface SHALL define exactly 3 subtypes: Agent (data class with agentId: String), Group (data class with groupId: String), Topic (data class with topic: String)
3. THE Envelope data class SHALL contain fields: messageId (String), fromNodeId (String), fromAgentId (String), destination (Destination), type (MessageType), payload (ByteArray), correlationId (String, default ""), traceId (String, default ""), timestamp (Instant), with init validation requiring messageId, fromNodeId, and fromAgentId to be non-blank
4. THE Envelope data class SHALL be annotated with @Serializable and use kotlinx-serialization for JSON 序列化
5. THE Envelope companion object SHALL provide factory methods: direct(fromNodeId, fromAgentId, toAgentId, type, payload), group(fromNodeId, fromAgentId, toGroupId, type, payload), broadcast(fromNodeId, fromAgentId, type, payload)

### Requirement 2: 节点信息与过滤模型

**User Story:** 作为开发者，我需要节点信息和过滤模型，使节点注册与发现具备完整的数据结构。

#### Acceptance Criteria

1. THE NodeInfo data class SHALL contain fields: nodeId (String), machineId (String), agentIds (List<String>), capabilities (Set<String>), address (String), metadata (Map<String, String>), registeredAt (Instant), lastHeartbeat (Instant), with init validation requiring nodeId and machineId to be non-blank
2. THE NodeFilter data class SHALL contain fields: capabilities (Set<String>, default emptySet), machineId (String?, default null), hasAgent (String?, default null), and provide a matches(node: NodeInfo) function
3. WHEN NodeFilter.matches(node) is called, THE NodeFilter SHALL return true only when all non-null/non-empty filter conditions are satisfied by the node

### Requirement 3: 节点注册与发现接口

**User Story:** 作为开发者，我需要节点注册与发现接口，使系统可以管理跨机器的节点生命周期。

#### Acceptance Criteria

1. THE NodeRegistry interface SHALL define functions: register(node: NodeInfo) → RegisterResult, heartbeat(nodeId: String) → HeartbeatResult, discover(filter: NodeFilter) → List<NodeInfo>, deregister(nodeId: String), getNode(nodeId: String) → NodeInfo?, listNodes() → List<NodeInfo>
2. THE RegisterResult sealed interface SHALL define exactly 2 subtypes: Success (data class with nodeId: String, registeredAt: Instant) and AlreadyExists (data class with nodeId: String)
3. THE HeartbeatResult sealed interface SHALL define exactly 2 subtypes: Acknowledged (data class with nodeId: String, timestamp: Instant) and NodeNotFound (data class with nodeId: String)

### Requirement 4: 内存节点注册表实现

**User Story:** 作为开发者，我需要节点注册表的内存实现，使节点注册与发现功能可以在无外部依赖的情况下被验证。

#### Acceptance Criteria

1. THE InMemoryNodeRegistry SHALL implement NodeRegistry interface
2. WHEN register(node) is called with a new nodeId, THE InMemoryNodeRegistry SHALL store the node and return RegisterResult.Success
3. WHEN register(node) is called with an existing nodeId, THE InMemoryNodeRegistry SHALL return RegisterResult.AlreadyExists
4. WHEN heartbeat(nodeId) is called with a registered nodeId, THE InMemoryNodeRegistry SHALL update the node's lastHeartbeat and return HeartbeatResult.Acknowledged
5. WHEN heartbeat(nodeId) is called with an unregistered nodeId, THE InMemoryNodeRegistry SHALL return HeartbeatResult.NodeNotFound
6. WHEN discover(filter) is called, THE InMemoryNodeRegistry SHALL return all registered nodes matching the filter conditions
7. WHEN deregister(nodeId) is called, THE InMemoryNodeRegistry SHALL remove the node from the registry
8. THE InMemoryNodeRegistry SHALL use ConcurrentHashMap for thread-safe node storage

### Requirement 5: 消息中心接口

**User Story:** 作为开发者，我需要消息中心接口，使系统具备中心化的消息路由和分发能力。

#### Acceptance Criteria

1. THE MessageHub interface SHALL extend Lifecycle and define functions: send(envelope: Envelope), subscribe(agentId: String, handler: suspend (Envelope) → Unit) → Subscription, subscribeToTopic(topic: String, handler: suspend (Envelope) → Unit) → Subscription, subscribeToGroup(groupId: String, handler: suspend (Envelope) → Unit) → Subscription, createGroup(groupId: String, name: String, memberAgentIds: List<String>), joinGroup(groupId: String, agentId: String), leaveGroup(groupId: String, agentId: String)
2. THE Subscription interface SHALL define a function: cancel()
3. WHEN send is called with a DIRECT message, THE MessageHub SHALL deliver the envelope to the subscriber matching the destination agentId
4. WHEN send is called with a GROUP message, THE MessageHub SHALL deliver the envelope to all subscribers of the destination groupId
5. WHEN send is called with a BROADCAST message, THE MessageHub SHALL deliver the envelope to all agent subscribers
6. WHEN send is called with a message whose destination is a Topic, THE MessageHub SHALL deliver the envelope to all topic subscribers matching the destination topic

### Requirement 6: 内存消息中心实现

**User Story:** 作为开发者，我需要消息中心的内存实现，使消息路由功能可以在无外部依赖的情况下被验证。

#### Acceptance Criteria

1. THE InMemoryMessageHub SHALL implement MessageHub interface and extend AbstractLifecycle
2. WHEN subscribe(agentId, handler) is called, THE InMemoryMessageHub SHALL register the handler for the given agentId and return a Subscription that can cancel the registration
3. WHEN subscribeToTopic(topic, handler) is called, THE InMemoryMessageHub SHALL register the handler for the given topic
4. WHEN subscribeToGroup(groupId, handler) is called, THE InMemoryMessageHub SHALL register the handler for the given groupId
5. WHEN send is called with a DIRECT envelope, THE InMemoryMessageHub SHALL invoke the handler registered for the destination Agent's agentId
6. WHEN send is called with a GROUP envelope, THE InMemoryMessageHub SHALL invoke all handlers registered for the destination Group's groupId
7. WHEN send is called with a BROADCAST envelope, THE InMemoryMessageHub SHALL invoke all registered agent handlers
8. WHEN send is called with a Topic destination, THE InMemoryMessageHub SHALL invoke all handlers registered for the destination Topic's topic
9. WHEN a Subscription is cancelled, THE InMemoryMessageHub SHALL stop delivering messages to the cancelled handler
10. THE InMemoryMessageHub SHALL use ConcurrentHashMap for thread-safe handler storage

### Requirement 7: 消息通信事件

**User Story:** 作为开发者，我需要消息通信事件通过 EventBus 发布，使系统各组件可以解耦监听消息通信状态。

#### Acceptance Criteria

1. THE NodeRegisteredEvent SHALL contain fields: nodeId, machineId, address
2. THE NodeDeregisteredEvent SHALL contain fields: nodeId
3. THE MessageSentEvent SHALL contain fields: messageId, fromNodeId, fromAgentId, destinationType (String), messageType (MessageType)
4. THE MessageDeliveredEvent SHALL contain fields: messageId, toAgentId
5. ALL messaging events SHALL extend BaseEvent and be publishable via EventBus

### Requirement 8: JSON Schema 配置运行时校验

**User Story:** 作为开发者，我需要配置文件通过 everflow.schema.json 做运行时校验，使配置错误可以在加载时被精确定位。

#### Acceptance Criteria

1. THE ConfigSchemaValidator SHALL define a function: validate(configJson: String, schemaJson: String) → SchemaValidationResult
2. THE SchemaValidationResult sealed interface SHALL define exactly 2 subtypes: Valid (object) and Invalid (data class with errors: List<SchemaValidationError>)
3. THE SchemaValidationError data class SHALL contain fields: path (String), message (String), keyword (String)
4. WHEN validate is called with a config conforming to the schema, THE ConfigSchemaValidator SHALL return SchemaValidationResult.Valid
5. WHEN validate is called with a config violating the schema, THE ConfigSchemaValidator SHALL return SchemaValidationResult.Invalid with descriptive errors including the JSON path of each violation
6. THE ConfigSchemaValidator SHALL use the networknt json-schema-validator library for JSON Schema validation
