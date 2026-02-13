package com.everflow.core.util

import com.everflow.core.exception.RetryExhaustedException
import com.everflow.core.model.Result
import kotlinx.coroutines.delay
import org.slf4j.LoggerFactory
import kotlin.math.min
import kotlin.math.pow
import kotlin.reflect.KClass

/**
 * 重试策略 — 值对象
 *
 * 可配置的指数退避重试策略。
 * 对应架构文档中的 RetryPolicy 定义。
 */
data class RetryPolicy(
    val maxAttempts: Int = 3,
    val initialDelayMs: Long = 1_000,
    val maxDelayMs: Long = 30_000,
    val backoffMultiplier: Double = 2.0,
    val retryOn: Set<KClass<out Throwable>> = setOf(Exception::class),
    val retryIf: (Throwable) -> Boolean = { true },
) {
    init {
        require(maxAttempts > 0) { "maxAttempts must be positive" }
        require(initialDelayMs > 0) { "initialDelayMs must be positive" }
        require(maxDelayMs >= initialDelayMs) { "maxDelayMs must be >= initialDelayMs" }
        require(backoffMultiplier >= 1.0) { "backoffMultiplier must be >= 1.0" }
    }

    /** 计算第 n 次重试的延迟 (0-indexed) */
    fun delayForAttempt(attempt: Int): Long {
        val delay = (initialDelayMs * backoffMultiplier.pow(attempt.toDouble())).toLong()
        return min(delay, maxDelayMs)
    }

    /** 判断异常是否应该重试 */
    fun shouldRetry(throwable: Throwable): Boolean {
        val typeMatch = retryOn.any { it.isInstance(throwable) }
        return typeMatch && retryIf(throwable)
    }

    companion object {
        /** 默认策略 */
        val DEFAULT = RetryPolicy()

        /** 不重试 */
        val NONE = RetryPolicy(maxAttempts = 1)

        /** 激进重试（适用于网络错误） */
        val AGGRESSIVE = RetryPolicy(
            maxAttempts = 5,
            initialDelayMs = 500,
            maxDelayMs = 60_000,
            backoffMultiplier = 2.0,
        )
    }
}

/**
 * 重试工具类
 *
 * 实现指数退避重试模式。支持同步和异步操作。
 */
object RetryUtils {

    private val logger = LoggerFactory.getLogger(RetryUtils::class.java)

    /**
     * 带重试的异步操作
     *
     * @param policy 重试策略
     * @param operationName 操作名称（用于日志）
     * @param block 要执行的操作
     * @return 操作结果
     * @throws RetryExhaustedException 重试耗尽时抛出
     */
    suspend fun <T> withRetry(
        policy: RetryPolicy = RetryPolicy.DEFAULT,
        operationName: String = "operation",
        block: suspend (attempt: Int) -> T,
    ): T {
        var lastException: Throwable? = null

        repeat(policy.maxAttempts) { attempt ->
            try {
                return block(attempt)
            } catch (e: Throwable) {
                lastException = e

                if (attempt >= policy.maxAttempts - 1 || !policy.shouldRetry(e)) {
                    throw if (attempt >= policy.maxAttempts - 1) {
                        RetryExhaustedException(
                            "Retry exhausted for $operationName after ${attempt + 1} attempts",
                            attempts = attempt + 1,
                            cause = e,
                        )
                    } else {
                        e
                    }
                }

                val delayMs = policy.delayForAttempt(attempt)
                logger.warn(
                    "Attempt {} of {} failed for {}: {}. Retrying in {}ms",
                    attempt + 1, policy.maxAttempts, operationName, e.message, delayMs,
                )
                delay(delayMs)
            }
        }

        throw RetryExhaustedException(
            "Retry exhausted for $operationName",
            attempts = policy.maxAttempts,
            cause = lastException,
        )
    }

    /**
     * 带重试的异步操作，返回 Result
     */
    suspend fun <T> withRetryResult(
        policy: RetryPolicy = RetryPolicy.DEFAULT,
        operationName: String = "operation",
        block: suspend (attempt: Int) -> T,
    ): Result<T> = Result.suspendCatching {
        withRetry(policy, operationName, block)
    }
}
