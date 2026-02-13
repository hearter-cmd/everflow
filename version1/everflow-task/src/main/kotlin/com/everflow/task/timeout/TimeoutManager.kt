package com.everflow.task.timeout

import com.everflow.task.cancel.CancellationReason
import com.everflow.task.cancel.CancellationToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * 超时管理器
 *
 * 为任务、LLM 请求和工具执行配置独立超时。
 * 超时后自动通过 CancellationToken 取消。
 * 配置更新仅影响后续新任务。
 */
class TimeoutManager(
    @Volatile
    private var config: TimeoutConfig = TimeoutConfig(),
) {
    private val activeTimers = ConcurrentHashMap<String, Job>()

    /** 当前生效的配置 */
    fun currentConfig(): TimeoutConfig = config

    /**
     * 启动任务超时计时器。
     * 超时后通过 CancellationToken 以 Timeout 原因取消任务。
     */
    fun startTaskTimeout(
        taskId: String,
        token: CancellationToken,
        scope: CoroutineScope,
        timeoutMs: Long = config.taskTimeoutMs,
    ) {
        cancelTimeout(taskId) // 取消已有计时器（如果存在）
        val job = scope.launch {
            delay(timeoutMs)
            token.cancel(CancellationReason.Timeout)
        }
        activeTimers[taskId] = job
    }

    /** 取消指定任务的超时计时器 */
    fun cancelTimeout(taskId: String) {
        activeTimers.remove(taskId)?.cancel()
    }

    /** 更新超时配置，仅影响后续新任务 */
    fun updateConfig(newConfig: TimeoutConfig) {
        config = newConfig
    }
}
