package com.everflow.agent.event

import com.everflow.core.event.BaseEvent
import com.everflow.core.model.Metadata
import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import java.time.Instant

/**
 * 会话创建事件
 *
 * 会话被创建时由 DefaultSessionManager 发布。
 * Requirements: 16.1
 */
data class SessionCreatedEvent(
    val sessionId: String,
    val agentName: String,
    override val source: String = "session",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 会话开始执行事件
 *
 * 会话开始执行任务时由 DefaultSessionManager 发布。
 * Requirements: 16.2
 */
data class SessionStartedEvent(
    val sessionId: String,
    override val source: String = "session",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 会话成功完成事件
 *
 * 会话成功完成时由 DefaultSessionManager 发布。
 * Requirements: 16.3
 */
data class SessionCompletedEvent(
    val sessionId: String,
    val result: String,
    override val source: String = "session",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 会话执行失败事件
 *
 * 会话执行失败时由 DefaultSessionManager 发布。
 * Requirements: 16.4
 */
data class SessionFailedEvent(
    val sessionId: String,
    val error: String,
    override val source: String = "session",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
