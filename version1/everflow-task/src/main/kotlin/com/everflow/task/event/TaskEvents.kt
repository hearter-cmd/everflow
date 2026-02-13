package com.everflow.task.event

import com.everflow.core.event.BaseEvent
import com.everflow.core.model.Metadata
import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import com.everflow.task.model.TaskState
import java.time.Instant

/** 任务状态变更事件 */
data class TaskStateChangedEvent(
    val taskId: String,
    val fromState: TaskState,
    val toState: TaskState,
    val reason: String? = null,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 任务分配事件 */
data class TaskAssignedEvent(
    val taskId: String,
    val agentId: String,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
