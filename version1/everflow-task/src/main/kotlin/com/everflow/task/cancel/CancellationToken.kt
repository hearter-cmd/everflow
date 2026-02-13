package com.everflow.task.cancel

/**
 * 取消令牌 — 取消传播的核心机制
 *
 * 父令牌取消时，所有子令牌自动取消（ParentCancelled）。
 * 子令牌取消不影响父令牌和兄弟令牌。
 * 线程安全：使用 @Volatile 和 synchronized 保护共享可变状态。
 */
class CancellationToken private constructor(
    private val parent: CancellationToken? = null,
) {
    @Volatile
    private var cancelled = false

    @Volatile
    private var reason: CancellationReason? = null

    private val listeners = mutableListOf<(CancellationReason) -> Unit>()
    private val children = mutableListOf<CancellationToken>()

    companion object {
        /** 创建根令牌 */
        fun create(): CancellationToken = CancellationToken()
    }

    /** 创建子令牌，链接到当前令牌 */
    fun createChild(): CancellationToken {
        val child = CancellationToken(parent = this)
        synchronized(this) { children.add(child) }
        // 如果父令牌已取消，立即取消子令牌
        if (isCancelled()) {
            child.cancel(CancellationReason.ParentCancelled)
        }
        return child
    }

    /**
     * 执行取消，触发监听器并级联取消所有子令牌。
     * 幂等：重复调用无效。
     */
    fun cancel(reason: CancellationReason = CancellationReason.UserRequested) {
        val listenersToNotify: List<(CancellationReason) -> Unit>
        val childrenToCancel: List<CancellationToken>
        synchronized(this) {
            if (cancelled) return
            cancelled = true
            this.reason = reason
            listenersToNotify = listeners.toList()
            childrenToCancel = children.toList()
        }
        listenersToNotify.forEach { it(reason) }
        childrenToCancel.forEach { it.cancel(CancellationReason.ParentCancelled) }
    }

    /** 是否已取消（含父令牌状态） */
    fun isCancelled(): Boolean = cancelled || (parent?.isCancelled() ?: false)

    /** 取消原因（自身或父令牌） */
    fun cancellationReason(): CancellationReason? {
        if (cancelled) return reason
        return if (parent?.isCancelled() == true) CancellationReason.ParentCancelled else null
    }

    /**
     * 添加取消监听器。
     * 如果令牌已取消，立即调用监听器；否则在取消时调用。
     */
    fun addListener(listener: (CancellationReason) -> Unit) {
        synchronized(this) {
            if (cancelled) {
                // 已取消，跳出 synchronized 后立即调用
            } else {
                listeners.add(listener)
                return
            }
        }
        listener(reason!!)
    }

    /** 移除监听器 */
    fun removeListener(listener: (CancellationReason) -> Unit) {
        synchronized(this) { listeners.remove(listener) }
    }

    /** 检查取消状态，已取消则抛出 TaskCancelledException */
    fun throwIfCancelled() {
        if (isCancelled()) {
            throw TaskCancelledException(
                taskId = "",
                reason = cancellationReason() ?: CancellationReason.UserRequested,
            )
        }
    }
}
