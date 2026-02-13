package com.everflow.task.cleanup

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * 清理回调管理器
 *
 * 按注册逆序执行清理回调。
 * 在不可取消的协程上下文中执行，确保清理不被中断。
 * 单个回调失败不影响其余回调。
 */
class CleanupManager {
    private val logger = LoggerFactory.getLogger(CleanupManager::class.java)
    private val callbacks = ConcurrentHashMap<String, MutableList<suspend () -> Unit>>()

    fun registerCleanup(taskId: String, callback: suspend () -> Unit) {
        callbacks.getOrPut(taskId) { mutableListOf() }.add(callback)
    }

    suspend fun cleanup(taskId: String) {
        val taskCallbacks = callbacks.remove(taskId) ?: return
        withContext(NonCancellable) {
            for (callback in taskCallbacks.reversed()) {
                try {
                    callback()
                } catch (e: Exception) {
                    logger.error("Cleanup callback failed for task {}: {}", taskId, e.message)
                }
            }
        }
    }

    fun hasCallbacks(taskId: String): Boolean =
        callbacks.containsKey(taskId) && callbacks[taskId]?.isNotEmpty() == true
}
