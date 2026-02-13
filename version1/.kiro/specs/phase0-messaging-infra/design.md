# Design Document: Phase 0 消息通信基础设施

## Overview

本设计文档覆盖 Everflow Phase 0 剩余未实现的核心基础设施：跨节点通信协议数据模型、节点注册与发现、中心化消息系统、JSON Schema 配置校验。所有代码位于 `everflow-core` 模块内，新增 `messaging/` 和 `node/` 包。

Phase 0 阶段仅实现接口定义 + 内存实现（InMemory），与现有 InMemoryEventBus 模式一致。实际分布式实现（gRPC/NATS 等）留待后续阶段通过接口替换。

### 设计原则

- **DDD 架构**：messaging 和 node 作为独立子域，包内按 model/api/impl 组织
- **框架无关**：零框架依赖，纯 Kotlin + kotlinx 生态；JSON Schema 校验使用轻量级 networknt 库
- **接口驱动**：NodeRegistry、MessageHub 通过接口定义，InMemory 实现可替换
- **值对象不可变**：Envelope、NodeInfo、NodeFilter 均为不可变 data class，init 块做防御性校验
- **线程安全**：InMemory 实现使用 ConcurrentHashMap、CopyOnWriteArrayList
- **与现有代码一致**：事件继承 BaseEvent，生命周期继承 AbstractLifecycle，异常继承 EverflowException

## Architecture

### 包结构

```
everflow-core/src/main/kotlin/com/everflow/core/
├── messaging/                    # 消息通信子域
│   ├── model/                    # 值对象：Envelope, MessageType, Destination
│   ├── api/                      # 接口：MessageHub, Subscription
│   ├── impl/                     # 实现：InMemoryMessageHub
│   └── event/                    # 事件：MessageSentEvent, MessageDeliveredEvent
├── node/                         # 节点管理子域
│   ├── model/                    # 值对象：NodeInfo, NodeFilter, RegisterResult, HeartbeatResult
│   ├── api/                      # 接口：NodeRegistry
│   ├── impl/                     # 实现：InMemoryNodeRegistry
│   └── event/                    # 事件：NodeRegisteredEvent, NodeDeregisteredEvent
└── config/                       # 已有包，新增 schema 校验
    └── ConfigSchemaValidator.kt  # JSON Schema 运行时校验
```

### 组件依赖关系

```mermaid
graph TD
    subgraph everflow-core
        E[Envelope / MessageType / Destination] --> MH[MessageHub 接口]
        NI[NodeInfo / NodeFilter] --> NR[NodeRegistry 接口]
        MH --> IMH[InMemoryMessageHub]
        NR --> INR[InMemoryNodeRegistry]
        IMH --> EB[EventBus]
        INR --> EB
        IMH --> AL[AbstractLifecycle]
        CSV[ConfigSchemaValidator] --> NV[networknt json-schema-validator]
    end
```

## Components and Interfaces

### 消息通信协议模型

#### MessageType

```kotlin
package com.everflow.core.messaging.model

/**
 * 消息类型枚举
 *
 * 对应 messaging.proto 中的 MessageType。
 * 定义跨节点通信支持的消息种类。
 */
@Serializable
enum class MessageType {
    UNSPECIFIED,
    DIRECT,
    GROUP,
    BROADCAST,
    REQUEST,
    RESPONSE,
    EVENT,
    HEARTBEAT,
}
```

#### Destination

```kotlin
package com.everflow.core.messaging.model

/**
 * 消息目的地 — 密封接口
 *
 * 对应 messaging.proto 中 Envelope 的 oneof destination。
 * 使用密封接口实现类型安全的目的地路由。
 */
@Serializable
sealed interface Destination {
    @Serializable
    data class Agent(val agentId: String) : Destination {
        init { require(agentId.isNotBlank()) { "agentId must not be blank" } }
    }

    @Serializable
    data class Group(val groupId: String) : Destination {
        init { require(groupId.isNotBlank()) { "groupId must not be blank" } }
    }

    @Serializable
    data class Topic(val topic: String) : Destination {
        init { require(topic.isNotBlank()) { "topic must not be blank" } }
    }
}
```

#### Envelope

```kotlin
package com.everflow.core.messaging.model

/**
 * 消息信封 — 值对象
 *
 * 对应 messaging.proto 中的 Envelope 消息。
 * 跨节点通信的基本传输单元，不可变。
 *
 * 设计模式：值对象（Value Object）
 */
@Serializable
data class Envelope(
    val messageId: String,
    val fromNodeId: String,
    val fromAgentId: String,
    val destination: Destination,
    val type: MessageType,
    val payload: ByteArray,
    val correlationId: String = "",
    val traceId: String = "",
    val timestamp: Instant = TimeUtils.now(),
) {
    init {
        require(messageId.isNotBlank()) { "messageId must not be blank" }
        require(fromNodeId.isNotBlank()) { "fromNodeId must not be blank" }
        require(fromAgentId.isNotBlank()) { "fromAgentId must not be blank" }
    }

    /** ByteArray 不参与 equals/hashCode，需手动实现 */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Envelope) return false
        return messageId == other.messageId &&
            fromNodeId == other.fromNodeId &&
            fromAgentId == other.fromAgentId &&
            destination == other.destination &&
            type == other.type &&
            payload.contentEquals(other.payload) &&
            correlationId == other.correlationId &&
            traceId == other.traceId
    }

    override fun hashCode(): Int = messageId.hashCode()

    companion object {
        fun direct(
            fromNodeId: String, fromAgentId: String,
            toAgentId: String, type: MessageType, payload: ByteArray = byteArrayOf(),
        ): Envelope = Envelope(
            messageId = IdGenerator.messageId(),
            fromNodeId = fromNodeId, fromAgentId = fromAgentId,
            destination = Destination.Agent(toAgentId),
            type = type, payload = payload,
        )

        fun group(
            fromNodeId: String, fromAgentId: String,
            toGroupId: String, type: MessageType, payload: ByteArray = byteArrayOf(),
        ): Envelope = Envelope(
            messageId = IdGenerator.messageId(),
            fromNodeId = fromNodeId, fromAgentId = fromAgentId,
            destination = Destination.Group(toGroupId),
            type = type, payload = payload,
        )

        fun broadcast(
            fromNodeId: String, fromAgentId: String,
            type: MessageType, payload: ByteArray = byteArrayOf(),
        ): Envelope = Envelope(
            messageId = IdGenerator.messageId(),
            fromNodeId = fromNodeId, fromAgentId = fromAgentId,
            destination = Destination.Topic("__broadcast__"),
            type = type, payload = payload,
        )
    }
}
```

### 节点管理模型

#### NodeInfo

```kotlin
package com.everflow.core.node.model

/**
 * 节点信息 — 值对象
 *
 * 描述一个计算节点的完整信息。
 * 对应设计文档中 NodeRegistry 的 NodeInfo 定义。
 */
data class NodeInfo(
    val nodeId: String,
    val machineId: String,
    val agentIds: List<String> = emptyList(),
    val capabilities: Set<String> = emptySet(),
    val address: String = "",
    val metadata: Map<String, String> = emptyMap(),
    val registeredAt: Instant = TimeUtils.now(),
    val lastHeartbeat: Instant = TimeUtils.now(),
) {
    init {
        require(nodeId.isNotBlank()) { "nodeId must not be blank" }
        require(machineId.isNotBlank()) { "machineId must not be blank" }
    }
}
```

#### NodeFilter

```kotlin
package com.everflow.core.node.model

/**
 * 节点过滤条件 — 值对象
 *
 * 用于 NodeRegistry.discover() 的查询条件。
 * 所有条件取交集（AND 语义）。
 */
data class NodeFilter(
    val capabilities: Set<String> = emptySet(),
    val machineId: String? = null,
    val hasAgent: String? = null,
) {
    /**
     * 判断节点是否匹配所有过滤条件
     */
    fun matches(node: NodeInfo): Boolean {
        if (capabilities.isNotEmpty() && !node.capabilities.containsAll(capabilities)) return false
        if (machineId != null && node.machineId != machineId) return false
        if (hasAgent != null && hasAgent !in node.agentIds) return false
        return true
    }
}
```

#### RegisterResult & HeartbeatResult

```kotlin
package com.everflow.core.node.model

sealed interface RegisterResult {
    data class Success(val nodeId: String, val registeredAt: Instant) : RegisterResult
    data class AlreadyExists(val nodeId: String) : RegisterResult
}

sealed interface HeartbeatResult {
    data class Acknowledged(val nodeId: String, val timestamp: Instant) : HeartbeatResult
    data class NodeNotFound(val nodeId: String) : HeartbeatResult
}
```

### NodeRegistry 接口

```kotlin
package com.everflow.core.node.api

/**
 * 节点注册与发现接口 — 端口
 *
 * 管理节点的注册、心跳、发现和注销。
 * Phase 0 提供 InMemory 实现，后续可替换为 etcd/Consul 实现。
 */
interface NodeRegistry {
    suspend fun register(node: NodeInfo): RegisterResult
    suspend fun heartbeat(nodeId: String): HeartbeatResult
    suspend fun discover(filter: NodeFilter): List<NodeInfo>
    suspend fun deregister(nodeId: String)
    fun getNode(nodeId: String): NodeInfo?
    fun listNodes(): List<NodeInfo>
}
```

### InMemoryNodeRegistry

```kotlin
package com.everflow.core.node.impl

/**
 * 内存节点注册表 — 测试/单进程实现
 *
 * 使用 ConcurrentHashMap 保证线程安全。
 * 通过 EventBus 发布节点注册/注销事件。
 *
 * 设计模式：注册表模式（Registry Pattern）
 */
class InMemoryNodeRegistry(
    private val eventBus: EventBus? = null,
) : NodeRegistry {
    private val nodes = ConcurrentHashMap<String, NodeInfo>()

    override suspend fun register(node: NodeInfo): RegisterResult {
        val existing = nodes.putIfAbsent(node.nodeId, node)
        return if (existing != null) {
            RegisterResult.AlreadyExists(node.nodeId)
        } else {
            eventBus?.publish(NodeRegisteredEvent(node.nodeId, node.machineId, node.address))
            RegisterResult.Success(node.nodeId, node.registeredAt)
        }
    }

    override suspend fun heartbeat(nodeId: String): HeartbeatResult {
        val now = TimeUtils.now()
        val updated = nodes.computeIfPresent(nodeId) { _, info ->
            info.copy(lastHeartbeat = now)
        }
        return if (updated != null) {
            HeartbeatResult.Acknowledged(nodeId, now)
        } else {
            HeartbeatResult.NodeNotFound(nodeId)
        }
    }

    override suspend fun discover(filter: NodeFilter): List<NodeInfo> =
        nodes.values.filter { filter.matches(it) }

    override suspend fun deregister(nodeId: String) {
        nodes.remove(nodeId)?.let {
            eventBus?.publish(NodeDeregisteredEvent(nodeId))
        }
    }

    override fun getNode(nodeId: String): NodeInfo? = nodes[nodeId]

    override fun listNodes(): List<NodeInfo> = nodes.values.toList()
}
```

### MessageHub 接口

```kotlin
package com.everflow.core.messaging.api

/**
 * 消息中心接口 — 端口
 *
 * 中心化消息总线，支持点对点、群组、主题和广播消息。
 * Phase 0 提供 InMemory 实现，后续可替换为 NATS/Redis Streams 实现。
 *
 * 设计模式：中介者模式（Mediator Pattern）
 */
interface MessageHub : Lifecycle {
    suspend fun send(envelope: Envelope)
    fun subscribe(agentId: String, handler: suspend (Envelope) -> Unit): Subscription
    fun subscribeToTopic(topic: String, handler: suspend (Envelope) -> Unit): Subscription
    fun subscribeToGroup(groupId: String, handler: suspend (Envelope) -> Unit): Subscription
    suspend fun createGroup(groupId: String, name: String, memberAgentIds: List<String>)
    suspend fun joinGroup(groupId: String, agentId: String)
    suspend fun leaveGroup(groupId: String, agentId: String)
}

/**
 * 订阅句柄 — 用于取消订阅
 */
fun interface Subscription {
    fun cancel()
}
```

### InMemoryMessageHub

```kotlin
package com.everflow.core.messaging.impl

/**
 * 内存消息中心 — 测试/单进程实现
 *
 * 使用 ConcurrentHashMap 管理订阅关系。
 * 消息路由逻辑：
 * - DIRECT → 按 destination.agentId 查找 agent 订阅者
 * - GROUP → 按 destination.groupId 查找 group 订阅者
 * - BROADCAST → 投递给所有 agent 订阅者
 * - Topic → 按 destination.topic 查找 topic 订阅者
 *
 * 设计模式：中介者模式 + 观察者模式
 */
class InMemoryMessageHub(
    private val eventBus: EventBus? = null,
) : AbstractLifecycle(), MessageHub {

    private val agentHandlers = ConcurrentHashMap<String, CopyOnWriteArrayList<suspend (Envelope) -> Unit>>()
    private val topicHandlers = ConcurrentHashMap<String, CopyOnWriteArrayList<suspend (Envelope) -> Unit>>()
    private val groupHandlers = ConcurrentHashMap<String, CopyOnWriteArrayList<suspend (Envelope) -> Unit>>()
    private val groups = ConcurrentHashMap<String, MutableSet<String>>() // groupId → memberAgentIds

    override suspend fun send(envelope: Envelope) {
        eventBus?.publish(MessageSentEvent(
            messageId = envelope.messageId,
            fromNodeId = envelope.fromNodeId,
            fromAgentId = envelope.fromAgentId,
            destinationType = envelope.destination::class.simpleName ?: "Unknown",
            messageType = envelope.type,
        ))

        when (val dest = envelope.destination) {
            is Destination.Agent -> {
                agentHandlers[dest.agentId]?.forEach { handler ->
                    handler(envelope)
                    eventBus?.publish(MessageDeliveredEvent(envelope.messageId, dest.agentId))
                }
            }
            is Destination.Group -> {
                groupHandlers[dest.groupId]?.forEach { handler ->
                    handler(envelope)
                }
            }
            is Destination.Topic -> {
                if (dest.topic == "__broadcast__") {
                    // 广播：投递给所有 agent 订阅者
                    agentHandlers.values.flatten().forEach { handler ->
                        handler(envelope)
                    }
                } else {
                    topicHandlers[dest.topic]?.forEach { handler ->
                        handler(envelope)
                    }
                }
            }
        }
    }

    override fun subscribe(agentId: String, handler: suspend (Envelope) -> Unit): Subscription {
        val handlers = agentHandlers.getOrPut(agentId) { CopyOnWriteArrayList() }
        handlers.add(handler)
        return Subscription { handlers.remove(handler) }
    }

    override fun subscribeToTopic(topic: String, handler: suspend (Envelope) -> Unit): Subscription {
        val handlers = topicHandlers.getOrPut(topic) { CopyOnWriteArrayList() }
        handlers.add(handler)
        return Subscription { handlers.remove(handler) }
    }

    override fun subscribeToGroup(groupId: String, handler: suspend (Envelope) -> Unit): Subscription {
        val handlers = groupHandlers.getOrPut(groupId) { CopyOnWriteArrayList() }
        handlers.add(handler)
        return Subscription { handlers.remove(handler) }
    }

    override suspend fun createGroup(groupId: String, name: String, memberAgentIds: List<String>) {
        groups[groupId] = memberAgentIds.toMutableSet()
    }

    override suspend fun joinGroup(groupId: String, agentId: String) {
        groups.getOrPut(groupId) { mutableSetOf() }.add(agentId)
    }

    override suspend fun leaveGroup(groupId: String, agentId: String) {
        groups[groupId]?.remove(agentId)
    }

    override suspend fun doStart() { /* no-op for in-memory */ }
    override suspend fun doStop() {
        agentHandlers.clear()
        topicHandlers.clear()
        groupHandlers.clear()
        groups.clear()
    }
}
```

### ConfigSchemaValidator

```kotlin
package com.everflow.core.config

/**
 * JSON Schema 配置校验器
 *
 * 使用 networknt json-schema-validator 库对配置 JSON 做运行时校验。
 * 返回结构化的校验结果，包含 JSON 路径和错误描述。
 */
object ConfigSchemaValidator {
    fun validate(configJson: String, schemaJson: String): SchemaValidationResult
}

sealed interface SchemaValidationResult {
    data object Valid : SchemaValidationResult
    data class Invalid(val errors: List<SchemaValidationError>) : SchemaValidationResult
}

data class SchemaValidationError(
    val path: String,
    val message: String,
    val keyword: String,
)
```

## Data Models

### 消息通信值对象

```kotlin
// com.everflow.core.messaging.model

@Serializable
enum class MessageType {
    UNSPECIFIED, DIRECT, GROUP, BROADCAST, REQUEST, RESPONSE, EVENT, HEARTBEAT
}

@Serializable
sealed interface Destination {
    @Serializable data class Agent(val agentId: String) : Destination
    @Serializable data class Group(val groupId: String) : Destination
    @Serializable data class Topic(val topic: String) : Destination
}

@Serializable
data class Envelope(
    val messageId: String,
    val fromNodeId: String,
    val fromAgentId: String,
    val destination: Destination,
    val type: MessageType,
    val payload: ByteArray,
    val correlationId: String = "",
    val traceId: String = "",
    val timestamp: Instant = TimeUtils.now(),
)
```

### 节点管理值对象

```kotlin
// com.everflow.core.node.model

data class NodeInfo(
    val nodeId: String,
    val machineId: String,
    val agentIds: List<String> = emptyList(),
    val capabilities: Set<String> = emptySet(),
    val address: String = "",
    val metadata: Map<String, String> = emptyMap(),
    val registeredAt: Instant = TimeUtils.now(),
    val lastHeartbeat: Instant = TimeUtils.now(),
)

data class NodeFilter(
    val capabilities: Set<String> = emptySet(),
    val machineId: String? = null,
    val hasAgent: String? = null,
)

sealed interface RegisterResult {
    data class Success(val nodeId: String, val registeredAt: Instant) : RegisterResult
    data class AlreadyExists(val nodeId: String) : RegisterResult
}

sealed interface HeartbeatResult {
    data class Acknowledged(val nodeId: String, val timestamp: Instant) : HeartbeatResult
    data class NodeNotFound(val nodeId: String) : HeartbeatResult
}
```

### 消息通信事件

```kotlin
// com.everflow.core.messaging.event

data class MessageSentEvent(
    val messageId: String,
    val fromNodeId: String,
    val fromAgentId: String,
    val destinationType: String,
    val messageType: MessageType,
    override val source: String = "messaging",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class MessageDeliveredEvent(
    val messageId: String,
    val toAgentId: String,
    override val source: String = "messaging",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
```

### 节点管理事件

```kotlin
// com.everflow.core.node.event

data class NodeRegisteredEvent(
    val nodeId: String,
    val machineId: String,
    val address: String,
    override val source: String = "node",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

data class NodeDeregisteredEvent(
    val nodeId: String,
    override val source: String = "node",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
```

### JSON Schema 校验模型

```kotlin
// com.everflow.core.config

sealed interface SchemaValidationResult {
    data object Valid : SchemaValidationResult
    data class Invalid(val errors: List<SchemaValidationError>) : SchemaValidationResult
}

data class SchemaValidationError(
    val path: String,
    val message: String,
    val keyword: String,
)
```


## Correctness Properties

*正确性属性是系统在所有合法执行中应保持的特征或行为——本质上是关于系统应做什么的形式化陈述。属性是人类可读规格与机器可验证正确性保证之间的桥梁。*

### Property 1: 值对象拒绝非法空白字段

*For any* blank string (including whitespace-only strings), constructing an Envelope with blank messageId, fromNodeId, or fromAgentId SHALL throw IllegalArgumentException. Similarly, constructing a NodeInfo with blank nodeId or machineId SHALL throw. *For any* non-blank values for these fields, construction SHALL succeed.

**Validates: Requirements 1.3, 2.1**

### Property 2: Envelope JSON 序列化往返一致性

*For any* valid Envelope object, serializing to JSON then deserializing back SHALL produce an Envelope with equal messageId, fromNodeId, fromAgentId, destination, type, correlationId, and traceId. The payload content SHALL be preserved.

**Validates: Requirements 1.4**

### Property 3: Envelope 工厂方法生成正确目的地类型

*For any* valid fromNodeId, fromAgentId, and target ID, Envelope.direct() SHALL produce an Envelope with Destination.Agent, Envelope.group() SHALL produce an Envelope with Destination.Group, and Envelope.broadcast() SHALL produce an Envelope with a broadcast destination. All factory-created envelopes SHALL have non-blank messageId.

**Validates: Requirements 1.5**

### Property 4: NodeFilter 匹配使用 AND 语义

*For any* NodeInfo and *for any* NodeFilter, NodeFilter.matches(node) SHALL return true if and only if: (1) the filter's capabilities is empty OR the node's capabilities contains all filter capabilities, AND (2) the filter's machineId is null OR equals the node's machineId, AND (3) the filter's hasAgent is null OR is contained in the node's agentIds.

**Validates: Requirements 2.2, 2.3**

### Property 5: NodeRegistry 注册幂等性

*For any* valid NodeInfo, the first call to register(node) SHALL return RegisterResult.Success. A subsequent call to register() with the same nodeId SHALL return RegisterResult.AlreadyExists. After a successful registration, getNode(nodeId) SHALL return the registered node.

**Validates: Requirements 4.2, 4.3**

### Property 6: NodeRegistry 心跳正确性

*For any* registered nodeId, heartbeat(nodeId) SHALL return HeartbeatResult.Acknowledged and the node's lastHeartbeat SHALL be updated. *For any* unregistered nodeId, heartbeat(nodeId) SHALL return HeartbeatResult.NodeNotFound.

**Validates: Requirements 4.4, 4.5**

### Property 7: NodeRegistry discover 返回精确匹配集

*For any* set of registered nodes and *for any* NodeFilter, discover(filter) SHALL return exactly the subset of registered nodes for which filter.matches(node) returns true.

**Validates: Requirements 4.6**

### Property 8: NodeRegistry deregister 移除节点

*For any* registered nodeId, after deregister(nodeId), getNode(nodeId) SHALL return null and the node SHALL not appear in listNodes() or discover() results.

**Validates: Requirements 4.7**

### Property 9: MessageHub 按目的地类型正确路由消息

*For any* Envelope with Destination.Agent(agentId), the message SHALL be delivered to the handler subscribed for that agentId and not to other agent handlers. *For any* Envelope with Destination.Group(groupId), the message SHALL be delivered to all handlers subscribed for that groupId. *For any* broadcast Envelope, the message SHALL be delivered to all agent handlers. *For any* Envelope with Destination.Topic(topic), the message SHALL be delivered to all handlers subscribed for that topic.

**Validates: Requirements 5.3, 5.4, 5.5, 5.6**

### Property 10: Subscription 取消后停止投递

*For any* active subscription, after calling cancel(), subsequent messages matching that subscription's criteria SHALL NOT be delivered to the cancelled handler.

**Validates: Requirements 6.9**

## Error Handling

### 消息通信异常

- `IllegalArgumentException` — Envelope/Destination 参数校验失败（blank messageId、fromNodeId、fromAgentId、agentId、groupId、topic）
- `IllegalArgumentException` — NodeInfo 参数校验失败（blank nodeId、machineId）
- `IllegalStateException` — MessageHub 在未启动状态下调用 send（继承自 AbstractLifecycle）

### 节点管理异常

- `RegisterResult.AlreadyExists` — 重复注册时返回，不抛异常（使用密封类型表达）
- `HeartbeatResult.NodeNotFound` — 对未注册节点心跳时返回，不抛异常

### 配置校验异常

- `SchemaValidationResult.Invalid` — 配置不符合 Schema 时返回，包含结构化错误列表
- JSON 解析失败时抛出底层库异常（由调用方处理）

### 错误码扩展

在 `ErrorCode` 枚举中新增消息通信相关错误码：

```kotlin
// 消息通信错误 (800-899)
MESSAGING_SEND_FAILED(800),
MESSAGING_SUBSCRIPTION_ERROR(801),
NODE_NOT_FOUND(810),
NODE_ALREADY_EXISTS(811),
```

## Testing Strategy

### 测试框架

- **Kotest 5.9.1** — FunSpec 风格，中文测试名
- **Kotest Property Testing** — `kotest-property` 用于属性测试，使用 `arbitrary { }` DSL
- **kotlinx-coroutines-test** — 用于测试协程
- 无需 MockK（所有组件均为内存实现，无外部依赖需要 mock）

### 双轨测试策略

**单元测试（Unit Tests）**：验证具体示例、边界条件、错误场景
**属性测试（Property-Based Tests）**：每个属性至少 100 次迭代，使用 `checkAll` + `arbitrary { }`

### 测试文件规划

| 测试文件 | 覆盖内容 | 测试类型 |
|---------|---------|---------|
| `messaging/model/EnvelopeTest.kt` | Envelope、MessageType、Destination 值对象 | 单元 + 属性 (Property 1, 2, 3) |
| `node/model/NodeModelsTest.kt` | NodeInfo、NodeFilter、RegisterResult、HeartbeatResult | 单元 + 属性 (Property 1, 4) |
| `node/impl/InMemoryNodeRegistryTest.kt` | 节点注册、心跳、发现、注销 | 单元 + 属性 (Property 5, 6, 7, 8) |
| `messaging/impl/InMemoryMessageHubTest.kt` | 消息路由、订阅、取消 | 单元 + 属性 (Property 9, 10) |
| `config/ConfigSchemaValidatorTest.kt` | JSON Schema 校验 | 单元 |

### 属性测试配置

- 每个属性测试至少 100 次迭代
- 每个测试注释引用设计文档属性编号
- 标签格式：**Feature: phase0-messaging-infra, Property {number}: {property_text}**
- 属性测试库：Kotest Property Testing (`kotest-property`)
- 生成器使用 `arbitrary { }` DSL，不使用 `Arb.xxx().filter {}`

### 新增依赖

`build.gradle.kts` 需新增：
- `implementation(libs.json.schema.validator)` — networknt json-schema-validator 用于 JSON Schema 校验
- `libs.versions.toml` 中新增 `json-schema-validator` 版本定义
