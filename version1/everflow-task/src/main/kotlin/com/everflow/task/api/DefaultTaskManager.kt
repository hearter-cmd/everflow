package com.everflow.task.api

import com.everflow.core.api.AbstractLifecycle
import com.everflow.core.event.EventBus
import com.everflow.core.event.TaskCreatedEvent
import com.everflow.task.cancel.CancellationReason
import com.everflow.task.cancel.CancellationToken
import com.everflow.task.cancel.CascadingCanceller
import com.everflow.task.cleanup.CleanupManager
import com.everflow.task.dependency.DependencyGraph
import com.everflow.task.event.CancellationFailedEvent
import com.everflow.task.event.CancellationRequestedEvent
import com.everflow.task.event.TaskAssignedEvent
import com.everflow.task.event.TaskCancelledEvent
import com.everflow.task.event.TaskStateChangedEvent
import com.everflow.task.hierarchy.TaskHierarchy
import com.everflow.task.model.*
import com.everflow.task.queue.PriorityTaskQueue
import com.everflow.task.state.TaskStateMachine
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * 任务管理器默认实现 — 适配器
 *
 * 使用 ConcurrentHashMap 存储任务，TaskStateMachine 管理状态转换，
 * PriorityTaskQueue 管理任务队列，DependencyGraph 管理依赖关系，
 * EventBus 发布事件。集成 CascadingCanceller 和 CleanupManager 支持
 * 优雅取消、强制取消、批量取消和按 Agent 取消。
 */
class DefaultTaskManager(
    private val eventBus: EventBus,
    private val taskQueue: TaskQueue = PriorityTaskQueue(),
    private val dependencyGraph: DependencyGraph = DependencyGraph(),
    private val hierarchy: TaskHierarchy = TaskHierarchy(),
    private val cleanupManager: CleanupManager = CleanupManager(),
) : TaskManager, AbstractLifecycle() {

    private val logger = LoggerFactory.getLogger(DefaultTaskManager::class.java)
    private val tasks = ConcurrentHashMap<String, Task>()
    private val tokenRegistry = ConcurrentHashMap<String, CancellationToken>()
    private val cascadingCanceller by lazy {
        CascadingCanceller(hierarchy, tokenRegistry, eventBus)
    }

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

    override suspend fun gracefulCancel(taskId: String, reason: String, gracefulTimeoutMs: Long): Task? {
        val task = tasks[taskId] ?: return null
        val cancellationReason = CancellationReason.Custom(reason)

        eventBus.publish(
            CancellationRequestedEvent(
                taskId = taskId,
                reason = cancellationReason,
                requestedBy = "TaskManager",
            ),
        )

        try {
            // 通过 CancellationToken 发送取消请求
            tokenRegistry[taskId]?.cancel(cancellationReason)

            // 等待最多 gracefulTimeoutMs 让任务自行完成清理
            val cleanupResult = withTimeoutOrNull(gracefulTimeoutMs) {
                cleanupManager.cleanup(taskId)
                true
            }

            // 级联取消后代任务
            cascadingCanceller.cancelCascading(taskId, cancellationReason)

            val cancelled = TaskStateMachine.transition(task, TaskState.CANCELLED)
            tasks[taskId] = cancelled

            eventBus.publish(
                TaskCancelledEvent(
                    taskId = taskId,
                    reason = cancellationReason,
                    graceful = true,
                    cleanupSuccessful = cleanupResult == true,
                ),
            )

            return cancelled
        } catch (e: Exception) {
            logger.error("Graceful cancel failed for task {}: {}", taskId, e.message)
            eventBus.publish(
                CancellationFailedEvent(
                    taskId = taskId,
                    reason = cancellationReason,
                    error = e.message ?: "Unknown error",
                ),
            )
            throw e
        }
    }

    override suspend fun forceCancel(taskId: String, reason: String): Task? {
        val task = tasks[taskId] ?: return null
        val cancellationReason = CancellationReason.Custom(reason)

        eventBus.publish(
            CancellationRequestedEvent(
                taskId = taskId,
                reason = cancellationReason,
                requestedBy = "TaskManager",
            ),
        )

        try {
            // 立即取消，不等待清理
            tokenRegistry[taskId]?.cancel(cancellationReason)

            // 级联取消后代任务
            cascadingCanceller.cancelCascading(taskId, cancellationReason)

            val cancelled = TaskStateMachine.transition(task, TaskState.CANCELLED)
            tasks[taskId] = cancelled

            eventBus.publish(
                TaskCancelledEvent(
                    taskId = taskId,
                    reason = cancellationReason,
                    graceful = false,
                    cleanupSuccessful = false,
                ),
            )

            return cancelled
        } catch (e: Exception) {
            logger.error("Force cancel failed for task {}: {}", taskId, e.message)
            eventBus.publish(
                CancellationFailedEvent(
                    taskId = taskId,
                    reason = cancellationReason,
                    error = e.message ?: "Unknown error",
                ),
            )
            throw e
        }
    }

    override suspend fun cancelTasks(taskIds: List<String>, reason: String): List<Task> {
        return taskIds.mapNotNull { taskId -> gracefulCancel(taskId, reason) }
    }

    override suspend fun cancelAgentTasks(agentId: String, reason: String): List<Task> {
        val agentTaskIds = tasks.values
            .filter { it.metadata.assignedAgent == agentId && !TaskStateMachine.isTerminal(it.state) }
            .map { it.id }
        return cancelTasks(agentTaskIds, reason)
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
