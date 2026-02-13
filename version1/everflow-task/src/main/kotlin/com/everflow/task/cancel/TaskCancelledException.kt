package com.everflow.task.cancel

import com.everflow.core.exception.ErrorCode
import com.everflow.core.exception.EverflowException

/**
 * 任务取消异常
 *
 * 当任务被取消时抛出，携带任务 ID 和取消原因。
 * 使用 ErrorCode.TASK_CANCELLED (400)。
 */
class TaskCancelledException(
    val taskId: String,
    val reason: CancellationReason,
) : EverflowException(
    ErrorCode.TASK_CANCELLED,
    "Task cancelled: $taskId, reason: $reason",
    metadata = mapOf("taskId" to taskId),
)
