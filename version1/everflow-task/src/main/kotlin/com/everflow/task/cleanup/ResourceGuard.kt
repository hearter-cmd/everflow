package com.everflow.task.cleanup

import java.io.Closeable

/**
 * 资源保护器
 *
 * 封装 Closeable 资源，自动向 CleanupManager 注册关闭回调。
 * 任务清理时自动释放资源。
 */
class ResourceGuard<T : Closeable>(
    private val resource: T,
    taskId: String,
    cleanupManager: CleanupManager,
) : Closeable {

    init {
        cleanupManager.registerCleanup(taskId) { resource.close() }
    }

    fun get(): T = resource

    override fun close() {
        resource.close()
    }
}
