package com.everflow.task.event

import com.everflow.core.event.BaseEvent
import com.everflow.core.model.Metadata
import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import com.everflow.task.cancel.CancellationReason
import java.time.Instant

/**
 * 取消请求事件
 *
 * 取消请求发起时发布。
 */
data class CancellationRequestedEvent(
    val taskId: String,
    val reason: CancellationReason,
    val requestedBy: String,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 任务取消完成事件
 *
 * 级联取消完成后由 CascadingCanceller 发布。
 */
data class TaskCancelledEvent(
    val taskId: String,
    val reason: CancellationReason,
    val graceful: Boolean,
    val cleanupSuccessful: Boolean,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 取消失败事件
 *
 * 取消过程中发生错误时发布。
 */
data class CancellationFailedEvent(
    val taskId: String,
    val reason: CancellationReason,
    val error: String,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
