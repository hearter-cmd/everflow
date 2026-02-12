package com.everflow.core.messaging.model

import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import kotlinx.serialization.Serializable
import java.time.Instant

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
    @Serializable(with = InstantSerializer::class)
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
