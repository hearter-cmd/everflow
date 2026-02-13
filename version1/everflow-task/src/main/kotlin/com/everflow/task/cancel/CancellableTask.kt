package com.everflow.task.cancel

import com.everflow.task.model.TaskResult

/**
 * 可取消任务抽象类 — 模板方法模式
 *
 * 封装取消检查、生命周期回调和资源清理的统一流程。
 * 子类只需实现 doExecute，可选覆盖 onCancellationRequested/onCancelled/cleanup。
 */
abstract class CancellableTask(
    val taskId: String,
    protected val cancellationToken: CancellationToken,
) {
    /** 模板方法：执行任务 */
    suspend fun execute(): TaskResult {
        val listener: (CancellationReason) -> Unit = { onCancellationRequested(it) }
        cancellationToken.addListener(listener)
        try {
            return doExecute()
        } catch (e: TaskCancelledException) {
            onCancelled(e.reason)
            return TaskResult.Cancelled(
                taskId = taskId,
                duration = 0L,
                reason = e.reason.toString(),
            )
        } finally {
            cancellationToken.removeListener(listener)
            cleanup()
        }
    }

    /** 子类实现：实际执行逻辑 */
    protected abstract suspend fun doExecute(): TaskResult

    /** 取消请求到达时的回调（默认空实现） */
    protected open fun onCancellationRequested(reason: CancellationReason) {}

    /** 任务被取消后的回调（默认空实现） */
    protected open fun onCancelled(reason: CancellationReason) {}

    /** 清理资源（finally 中调用，默认空实现） */
    protected open suspend fun cleanup() {}

    /** 检查取消状态，已取消则抛出异常 */
    protected fun checkCancellation() {
        cancellationToken.throwIfCancelled()
    }

    /** 在取消安全上下文中执行代码块 */
    protected suspend fun <T> withCancelSafe(block: suspend () -> T): T {
        checkCancellation()
        return block()
    }
}
