package com.everflow.core.resilience

import com.everflow.core.config.CircuitBreakerConfig
import com.everflow.core.exception.ErrorCode
import com.everflow.core.exception.EverflowException

/**
 * 熔断器状态
 */
enum class CircuitBreakerState {
    /** 正常运行，允许所有调用 */
    CLOSED,
    /** 熔断打开，拒绝所有调用 */
    OPEN,
    /** 半开状态，允许一次试探调用 */
    HALF_OPEN
}

/**
 * 熔断器打开异常
 */
class CircuitBreakerOpenException(
    message: String = "CircuitBreaker is OPEN"
) : EverflowException(ErrorCode.INTERNAL_ERROR, message)

/**
 * 熔断器 — 防止级联故障
 *
 * 实现状态机模式的熔断器（CLOSED → OPEN → HALF_OPEN）。
 * 线程安全，使用 @Synchronized 保护状态转换，@Volatile 保护 state 字段。
 *
 * @param config 熔断器配置
 * @param clock 时间源（便于测试注入）
 */
class CircuitBreaker(
    private val config: CircuitBreakerConfig,
    private val clock: () -> Long = System::currentTimeMillis
) {
    @Volatile
    var state: CircuitBreakerState = CircuitBreakerState.CLOSED
        private set

    private var failureCount: Int = 0
    private var lastFailureTime: Long = 0L

    /**
     * 通过熔断器执行操作
     *
     * CLOSED 状态：允许调用通过，成功则重置计数器，失败则记录。
     * OPEN 状态：检查是否超时，超时则转入 HALF_OPEN，否则拒绝调用。
     * HALF_OPEN 状态：允许一次试探调用，成功回到 CLOSED，失败回到 OPEN。
     *
     * @throws CircuitBreakerOpenException 当熔断器处于 OPEN 状态且未超时时
     */
    suspend fun <T> execute(block: suspend () -> T): T {
        checkState()
        return try {
            val result = block()
            recordSuccess()
            result
        } catch (e: Throwable) {
            recordFailure()
            throw e
        }
    }

    /**
     * 检查当前状态，决定是否允许调用通过。
     * OPEN 状态下检查超时，超时则转入 HALF_OPEN。
     */
    @Synchronized
    private fun checkState() {
        when (state) {
            CircuitBreakerState.CLOSED -> { /* 允许通过 */ }
            CircuitBreakerState.OPEN -> {
                val elapsed = clock() - lastFailureTime
                if (elapsed >= config.resetTimeoutMs) {
                    state = CircuitBreakerState.HALF_OPEN
                } else {
                    throw CircuitBreakerOpenException()
                }
            }
            CircuitBreakerState.HALF_OPEN -> { /* 允许试探调用 */ }
        }
    }

    /**
     * 记录成功调用
     *
     * CLOSED 状态：重置失败计数器。
     * HALF_OPEN 状态：转回 CLOSED 并重置计数器。
     */
    @Synchronized
    fun recordSuccess() {
        when (state) {
            CircuitBreakerState.CLOSED -> {
                failureCount = 0
            }
            CircuitBreakerState.HALF_OPEN -> {
                state = CircuitBreakerState.CLOSED
                failureCount = 0
                lastFailureTime = 0L
            }
            CircuitBreakerState.OPEN -> { /* 不应到达此处 */ }
        }
    }

    /**
     * 记录失败调用
     *
     * CLOSED 状态：递增失败计数器，达到阈值则转入 OPEN。
     * HALF_OPEN 状态：试探失败，转回 OPEN。
     */
    @Synchronized
    fun recordFailure() {
        when (state) {
            CircuitBreakerState.CLOSED -> {
                failureCount++
                lastFailureTime = clock()
                if (failureCount >= config.failureThreshold) {
                    state = CircuitBreakerState.OPEN
                }
            }
            CircuitBreakerState.HALF_OPEN -> {
                state = CircuitBreakerState.OPEN
                lastFailureTime = clock()
            }
            CircuitBreakerState.OPEN -> { /* 不应到达此处 */ }
        }
    }

    /**
     * 重置熔断器到 CLOSED 状态
     */
    @Synchronized
    fun reset() {
        state = CircuitBreakerState.CLOSED
        failureCount = 0
        lastFailureTime = 0L
    }
}
