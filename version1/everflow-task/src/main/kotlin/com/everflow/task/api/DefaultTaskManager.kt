package com.everflow.task.api

import com.everflow.core.api.AbstractLifecycle
import com.everflow.core.event.EventBus
import com.everflow.core.event.TaskCreatedEvent
import com.everflow.task.dependency.DependencyGraph
import com.everflow.task.event.TaskAssignedEvent
import com.everflow.task.event.TaskStateChangedEvent
import com.everflow.task.model.*
import com.everflow.task.queue.PriorityTaskQueue
import com.everflow.task.state.TaskStateMachine
import java.util.concurrent.ConcurrentHashMap

/**
 * 任务管理器默认实现 — 适配器
 *
 * 使用 ConcurrentHashMap 存储任务，TaskStateMachine 管理状态转换，
 * PriorityTaskQueue 管理任务队列，DependencyGraph 管理依赖关系，
 * EventBus 发布事件。
 */
class DefaultTaskManager(
    private val eventBus: EventBus,
    private val taskQueue: TaskQueue = PriorityTaskQueue(),
    private val dependencyGraph: DependencyGraph = DependencyGraph(),
) : TaskManager, AbstractLifecycle() {

    private val tasks = ConcurrentHashMap<String, Task>()

    override suspend fun doStart() {
        // 无需额外初始化
    }

    override suspend fun doStop() {
        tasks.clear()
    }

    override suspend fun create(definition: TaskDefinition): Task {
        val task = definition.createTask()
        tasks[task.id] = task

        // 注册依赖关系
        if (definition.dependencies.isNotEmpty()) {
            dependencyGraph.addTask(task.id, definition.dependencies)
        }

        // 发布创建事件
        eventBus.publish(TaskCreatedEvent(taskId = task.id, taskType = task.name))

        // 无依赖则自动入队
        if (definition.dependencies.isEmpty()) {
            val queued = TaskStateMachine.transition(task, TaskState.QUEUED)
            tasks[queued.id] = queued
            taskQueue.enqueue(queued)
            return queued
        }

        return task
    }

    override suspend fun createBatch(definitions: List<TaskDefinition>): List<Task> =
        definitions.map { create(it) }

    override fun get(taskId: String): Task? = tasks[taskId]

    override suspend fun updateState(taskId: String, state: TaskState, reason: String?): Task? {
        val task = tasks[taskId] ?: return null
        val updated = TaskStateMachine.transition(task, state)
        tasks[taskId] = updated

        eventBus.publish(
            TaskStateChangedEvent(
                taskId = taskId,
                fromState = task.state,
                toState = state,
                reason = reason,
            ),
        )

        return updated
    }

    override suspend fun assign(taskId: String, agentId: String): Task? {
        val task = tasks[taskId] ?: return null
        val assigned = TaskStateMachine.transition(task, TaskState.ASSIGNED)
        val withAgent = assigned.copy(
            metadata = assigned.metadata.copy(assignedAgent = agentId),
        )
        tasks[taskId] = withAgent

        eventBus.publish(TaskAssignedEvent(taskId = taskId, agentId = agentId))

        return withAgent
    }

    override suspend fun complete(taskId: String, result: TaskResult): Task? {
        val task = tasks[taskId] ?: return null

        val targetState = when (result) {
            is TaskResult.Success -> TaskState.COMPLETED
            is TaskResult.Failure -> TaskState.FAILED
            is TaskResult.Cancelled -> TaskState.CANCELLED
        }

        val completed = TaskStateMachine.transition(task, targetState)
        tasks[taskId] = completed

        eventBus.publish(
            TaskStateChangedEvent(
                taskId = taskId,
                fromState = task.state,
                toState = targetState,
            ),
        )

        // 完成成功时检查依赖者
        if (result is TaskResult.Success) {
            checkAndEnqueueDependents(taskId)
        }

        return completed
    }

    override suspend fun cancel(taskId: String, reason: String): Task? {
        val task = tasks[taskId] ?: return null
        val cancelled = TaskStateMachine.transition(task, TaskState.CANCELLED)
        tasks[taskId] = cancelled

        eventBus.publish(
            TaskStateChangedEvent(
                taskId = taskId,
                fromState = task.state,
                toState = TaskState.CANCELLED,
                reason = reason,
            ),
        )

        return cancelled
    }

    override suspend fun retry(taskId: String): Task? {
        val task = tasks[taskId] ?: return null

        check(TaskStateMachine.canRetry(task.state)) {
            "Task ${task.id} in state ${task.state} cannot be retried"
        }
        check(task.metadata.retryCount < task.metadata.maxRetries) {
            "Task ${task.id} has exhausted all retries (${task.metadata.retryCount}/${task.metadata.maxRetries})"
        }

        val retried = TaskStateMachine.transition(task, TaskState.QUEUED)
        val withRetryCount = retried.copy(
            metadata = retried.metadata.copy(retryCount = retried.metadata.retryCount + 1),
        )
        tasks[taskId] = withRetryCount
        taskQueue.enqueue(withRetryCount)

        eventBus.publish(
            TaskStateChangedEvent(
                taskId = taskId,
                fromState = task.state,
                toState = TaskState.QUEUED,
                reason = "retry #${withRetryCount.metadata.retryCount}",
            ),
        )

        return withRetryCount
    }

    override fun query(filter: TaskFilter): List<Task> =
        tasks.values.filter { task -> matchesFilter(task, filter) }

    /**
     * 检查并入队所有依赖已满足的后继任务
     */
    private suspend fun checkAndEnqueueDependents(completedTaskId: String) {
        val dependents = dependencyGraph.getDependents(completedTaskId)
        for (dependentId in dependents) {
            val dependent = tasks[dependentId] ?: continue
            if (dependent.state != TaskState.PENDING) continue

            val deps = dependencyGraph.getDependencies(dependentId)
            val allCompleted = deps.all { depId ->
                tasks[depId]?.state == TaskState.COMPLETED
            }

            if (allCompleted) {
                val queued = TaskStateMachine.transition(dependent, TaskState.QUEUED)
                tasks[dependentId] = queued
                taskQueue.enqueue(queued)

                eventBus.publish(
                    TaskStateChangedEvent(
                        taskId = dependentId,
                        fromState = TaskState.PENDING,
                        toState = TaskState.QUEUED,
                        reason = "all dependencies completed",
                    ),
                )
            }
        }
    }

    private fun matchesFilter(task: Task, filter: TaskFilter): Boolean {
        if (filter.states != null && task.state !in filter.states!!) return false
        if (filter.priorities != null && task.priority !in filter.priorities!!) return false
        if (filter.tags != null && filter.tags!!.intersect(task.metadata.tags).isEmpty()) return false
        if (filter.assignedAgent != null && task.metadata.assignedAgent != filter.assignedAgent) return false
        if (filter.workflowId != null && task.metadata.workflowId != filter.workflowId) return false
        if (filter.createdAfter != null && task.createdAt.isBefore(filter.createdAfter)) return false
        if (filter.createdBefore != null && task.createdAt.isAfter(filter.createdBefore)) return false
        return true
    }
}
