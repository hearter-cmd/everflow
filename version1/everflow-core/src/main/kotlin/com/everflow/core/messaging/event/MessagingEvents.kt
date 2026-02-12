package com.everflow.core.messaging.event

import com.everflow.core.event.BaseEvent
import com.everflow.core.messaging.model.MessageType
import com.everflow.core.model.Metadata
import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import java.time.Instant

/**
 * 消息发送事件
 */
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

/**
 * 消息投递事件
 */
data class MessageDeliveredEvent(
    val messageId: String,
    val toAgentId: String,
    override val source: String = "messaging",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
