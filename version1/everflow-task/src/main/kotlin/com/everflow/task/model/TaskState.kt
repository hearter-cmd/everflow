package com.everflow.task.model

/**
 * 任务状态枚举
 *
 * 定义任务生命周期中的所有可能状态。
 * 状态转换由 TaskStateMachine 严格管理。
 */
enum class TaskState {
    PENDING,
    QUEUED,
    ASSIGNED,
    RUNNING,
    WAITING_DEPENDENCY,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
    TIMED_OUT,
}
