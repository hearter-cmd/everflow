package com.everflow.task.cancel

import com.everflow.task.model.TaskResult

/**
 * 复合任务 — 组合模式
 *
 * 支持创建子任务，子任务共享父级的取消令牌（通过 createChild）。
 * 父任务取消时，所有子任务自动取消。
 */
abstract class CompositeTask(
    taskId: String,
    cancellationToken: CancellationToken,
) : CancellableTask(taskId, cancellationToken) {

    private val children = mutableListOf<CancellableTask>()

    /** 创建子任务的取消令牌 */
    protected fun createChildToken(): CancellationToken =
        cancellationToken.createChild()

    /** 注册子任务 */
    protected fun addChild(child: CancellableTask) {
        synchronized(children) { children.add(child) }
    }

    /** 顺序执行所有子任务，收集结果 */
    protected suspend fun executeChildren(): List<TaskResult> {
        return children.map { child ->
            checkCancellation()
            child.execute()
        }
    }

    override suspend fun cleanup() {
        children.clear()
    }
}
