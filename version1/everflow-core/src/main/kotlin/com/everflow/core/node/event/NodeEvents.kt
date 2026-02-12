package com.everflow.core.node.event

import com.everflow.core.event.BaseEvent
import com.everflow.core.model.Metadata
import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import java.time.Instant

/**
 * 节点注册事件
 */
data class NodeRegisteredEvent(
    val nodeId: String,
    val machineId: String,
    val address: String,
    override val source: String = "node",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 节点注销事件
 */
data class NodeDeregisteredEvent(
    val nodeId: String,
    override val source: String = "node",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
