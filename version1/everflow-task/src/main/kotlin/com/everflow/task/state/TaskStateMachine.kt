package com.everflow.task.state

import com.everflow.core.util.TimeUtils
import com.everflow.task.model.Task
import com.everflow.task.model.TaskState

/**
 * 任务状态机 — 管理任务状态转换
 *
 * 采用状态机模式，定义所有合法的状态转换路径。
 * 转换时自动设置时间戳副作用（startedAt / completedAt）。
 * 无状态单例，线程安全。
 */
object TaskStateMachine {

    private val transitions: Map<TaskState, Set<TaskState>> = mapOf(
        TaskState.PENDING to setOf(TaskState.QUEUED, TaskState.CANCELLED),
        TaskState.QUEUED to setOf(TaskState.ASSIGNED, TaskState.CANCELLED),
        TaskState.ASSIGNED to setOf(TaskState.RUNNING, TaskState.QUEUED, TaskState.CANCELLED),
        TaskState.RUNNING to setOf(TaskState.COMPLETED, TaskState.FAILED, TaskState.PAUSED, TaskState.TIMED_OUT, TaskState.CANCELLED),
        TaskState.PAUSED to setOf(TaskState.RUNNING, TaskState.CANCELLED),
        TaskState.FAILED to setOf(TaskState.QUEUED),
        TaskState.TIMED_OUT to setOf(TaskState.QUEUED),
        TaskState.COMPLETED to emptySet(),
        TaskState.CANCELLED to emptySet(),
        TaskState.WAITING_DEPENDENCY to emptySet(),
    )

    /** 终态集合 */
    private val terminalStates = setOf(TaskState.COMPLETED, TaskState.CANCELLED)

    /** 可重试状态集合 */
    private val retryableStates = setOf(TaskState.FAILED, TaskState.TIMED_OUT)

    /** 转换到这些状态时设置 completedAt */
    private val completionStates = setOf(TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED, TaskState.TIMED_OUT)

    /**
     * 检查从 [from] 到 [to] 的转换是否合法
     */
    fun canTransition(from: TaskState, to: TaskState): Boolean =
        transitions[from]?.contains(to) ?: false

    /**
     * 执行状态转换，返回更新后的 Task
     *
     * @throws IllegalStateException 如果转换不合法
     */
    fun transition(task: Task, toState: TaskState): Task {
        check(canTransition(task.state, toState)) {
            "Illegal state transition: ${task.state} → $toState"
        }

        val now = TimeUtils.now()
        return task.copy(
            state = toState,
            startedAt = if (toState == TaskState.RUNNING) now else task.startedAt,
            completedAt = if (toState in completionStates) now else task.completedAt,
        )
    }

    /**
     * 获取从 [current] 状态可达的所有合法目标状态
     */
    fun getNextStates(current: TaskState): Set<TaskState> =
        transitions[current] ?: emptySet()

    /**
     * 判断 [state] 是否为终态（COMPLETED / CANCELLED）
     */
    fun isTerminal(state: TaskState): Boolean =
        state in terminalStates

    /**
     * 判断 [state] 是否可重试（FAILED / TIMED_OUT）
     */
    fun canRetry(state: TaskState): Boolean =
        state in retryableStates
}
