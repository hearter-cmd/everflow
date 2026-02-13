package com.everflow.llm.util

import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.random.Random

/**
 * 指数退避重试处理器
 *
 * 延迟计算: delay = min(initialDelayMs * multiplier^attempt + jitter, maxDelayMs)
 */
class RetryHandler(
    private val maxRetries: Int = 3,
    private val initialDelayMs: Long = 1000,
    private val maxDelayMs: Long = 30000,
    private val backoffMultiplier: Double = 2.0,
) {
    init {
        require(maxRetries >= 0) { "maxRetries must be >= 0" }
        require(initialDelayMs > 0) { "initialDelayMs must be > 0" }
        require(maxDelayMs >= initialDelayMs) { "maxDelayMs must be >= initialDelayMs" }
        require(backoffMultiplier >= 1.0) { "backoffMultiplier must be >= 1.0" }
    }

    /**
     * 执行操作，失败时按指数退避策略重试。
     *
     * @param isRetryable 判断异常是否可重试，默认所有异常均可重试
     * @param operation 要执行的挂起操作
     * @return 操作成功的返回值
     * @throws Throwable 当重试耗尽或异常不可重试时抛出最后一次异常
     */
    suspend fun <T> execute(
        isRetryable: (Throwable) -> Boolean = { true },
        operation: suspend () -> T,
    ): T {
        var lastException: Throwable? = null
        var currentDelay = initialDelayMs

        repeat(maxRetries + 1) { attempt ->
            try {
                return operation()
            } catch (e: Throwable) {
                lastException = e
                if (attempt >= maxRetries || !isRetryable(e)) throw e
                delay(currentDelay + Random.nextLong(0, maxOf(1, currentDelay / 4)))
                currentDelay = min((currentDelay * backoffMultiplier).toLong(), maxDelayMs)
            }
        }
        throw lastException!!
    }
}
