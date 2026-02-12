package com.everflow.core.messaging.api

import com.everflow.core.api.Lifecycle
import com.everflow.core.messaging.model.Envelope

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
