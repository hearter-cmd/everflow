package com.everflow.llm.util

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 令牌桶速率限制器
 *
 * 按 [permitsPerSecond] 速率补充令牌，最大突发容量为 [burstCapacity]。
 * 调用 [acquire] 消耗一个令牌，令牌不足时挂起等待。
 */
class RateLimiter(
    private val permitsPerSecond: Double,
    private val burstCapacity: Int = 1,
) {
    init {
        require(permitsPerSecond > 0) { "permitsPerSecond must be > 0" }
        require(burstCapacity >= 1) { "burstCapacity must be >= 1" }
    }

    private val mutex = Mutex()
    private var availableTokens: Double = burstCapacity.toDouble()
    private var lastRefillTime: Long = System.nanoTime()

    /**
     * 获取一个令牌。令牌可用时立即返回，不足时挂起等待直到令牌可用。
     */
    suspend fun acquire() {
        mutex.withLock {
            refill()
            if (availableTokens < 1.0) {
                val waitMs = ((1.0 - availableTokens) / permitsPerSecond * 1000).toLong()
                delay(maxOf(1, waitMs))
                refill()
            }
            availableTokens -= 1.0
        }
    }

    private fun refill() {
        val now = System.nanoTime()
        val elapsed = (now - lastRefillTime) / 1_000_000_000.0
        availableTokens = minOf(burstCapacity.toDouble(), availableTokens + elapsed * permitsPerSecond)
        lastRefillTime = now
    }
}
