package com.everflow.core.messaging.impl

import com.everflow.core.api.AbstractLifecycle
import com.everflow.core.event.EventBus
import com.everflow.core.messaging.api.MessageHub
import com.everflow.core.messaging.api.Subscription
import com.everflow.core.messaging.event.MessageDeliveredEvent
import com.everflow.core.messaging.event.MessageSentEvent
import com.everflow.core.messaging.model.Destination
import com.everflow.core.messaging.model.Envelope
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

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
    private val groups = ConcurrentHashMap<String, MutableSet<String>>()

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