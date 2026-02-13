package com.everflow.task.cancel

import com.everflow.core.event.EventBus
import com.everflow.task.event.TaskCancelledEvent
import com.everflow.task.hierarchy.TaskHierarchy
import org.slf4j.LoggerFactory

/**
 * 级联取消执行器
 *
 * 自底向上取消所有后代任务：先取消叶子节点，再取消中间节点。
 * 单个任务取消失败不影响其余任务的取消。
 */
class CascadingCanceller(
    private val hierarchy: TaskHierarchy,
    private val tokenRegistry: Map<String, CancellationToken>,
    private val eventBus: EventBus,
) {
    private val logger = LoggerFactory.getLogger(CascadingCanceller::class.java)

    /**
     * 级联取消指定任务及其所有后代。
     *
     * 按自底向上顺序（叶子优先）逐一取消后代，最后取消自身。
     * 单个后代取消失败时记录日志并继续。
     * 完成后发布 TaskCancelledEvent。
     */
    suspend fun cancelCascading(taskId: String, reason: CancellationReason) {
        val descendants = hierarchy.getAllDescendants(taskId)
        // 自底向上：按祖先数量降序排列（叶子节点祖先最多，排在前面）
        val sorted = descendants.sortedByDescending { hierarchy.getAncestors(it).size }

        val errors = mutableListOf<Pair<String, Exception>>()
        for (descendantId in sorted) {
            try {
                tokenRegistry[descendantId]?.cancel(reason)
            } catch (e: Exception) {
                logger.error("Failed to cancel task {}: {}", descendantId, e.message)
                errors.add(descendantId to e)
            }
        }
        // 最后取消自身
        tokenRegistry[taskId]?.cancel(reason)

        eventBus.publish(
            TaskCancelledEvent(
                taskId = taskId,
                reason = reason,
                graceful = true,
                cleanupSuccessful = errors.isEmpty(),
            )
        )
    }
}
