package com.everflow.core.messaging.model

import kotlinx.serialization.Serializable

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
