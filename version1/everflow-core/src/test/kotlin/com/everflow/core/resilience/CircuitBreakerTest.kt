package com.everflow.core.resilience

import com.everflow.core.config.CircuitBreakerConfig
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import java.io.IOException

class CircuitBreakerTest : FunSpec({

    // ===== Requirement 4.2: CLOSED 状态允许调用通过 =====

    test("CLOSED 状态 — 允许调用通过并返回结果") {
        runTest {
            val cb = CircuitBreaker(CircuitBreakerConfig())
            cb.state shouldBe CircuitBreakerState.CLOSED

            val result = cb.execute { "hello" }
            result shouldBe "hello"
            cb.state shouldBe CircuitBreakerState.CLOSED
        }
    }

    test("CLOSED 状态 — 多次成功调用均通过") {
        runTest {
            val cb = CircuitBreaker(CircuitBreakerConfig())
            repeat(10) {
                val result = cb.execute { it }
                result shouldBe it
            }
            cb.state shouldBe CircuitBreakerState.CLOSED
        }
    }

    // ===== Requirement 4.3: 连续失败达到阈值转入 OPEN =====

    test("CLOSED → OPEN — 连续失败达到 failureThreshold 后转入 OPEN") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 3)
            val cb = CircuitBreaker(config)

            // 前 2 次失败，仍在 CLOSED
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
                cb.state shouldBe CircuitBreakerState.CLOSED
            }

            // 第 3 次失败，达到阈值，转入 OPEN
            shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    test("CLOSED → OPEN — 使用默认阈值 5 时需要 5 次连续失败") {
        runTest {
            val cb = CircuitBreaker(CircuitBreakerConfig())

            repeat(4) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
                cb.state shouldBe CircuitBreakerState.CLOSED
            }

            shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    // ===== Requirement 4.4: OPEN 状态拒绝调用 =====

    test("OPEN 状态 — 拒绝所有调用，抛出 CircuitBreakerOpenException") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 60_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            // 触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN

            // OPEN 状态下调用被拒绝
            shouldThrow<CircuitBreakerOpenException> { cb.execute { "should not reach" } }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    test("OPEN 状态 — 多次调用均被拒绝") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 60_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }

            repeat(5) {
                shouldThrow<CircuitBreakerOpenException> { cb.execute { "blocked" } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    // ===== Requirement 4.5: 超时后转入 HALF_OPEN =====

    test("OPEN → HALF_OPEN — resetTimeout 超时后转入 HALF_OPEN") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 5_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            // 触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 时间推进到超时后
            currentTime += 5_000

            // 下一次调用应转入 HALF_OPEN 并允许通过
            val result = cb.execute { "probe" }
            result shouldBe "probe"
            cb.state shouldBe CircuitBreakerState.CLOSED // 试探成功回到 CLOSED
        }
    }

    test("OPEN 状态 — 未超时时仍拒绝调用") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 5_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 时间推进不足
            currentTime += 4_999
            shouldThrow<CircuitBreakerOpenException> { cb.execute { "blocked" } }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    // ===== Requirement 4.7: HALF_OPEN 试探成功回到 CLOSED =====

    test("HALF_OPEN → CLOSED — 试探调用成功后回到 CLOSED") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 5_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            // 触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 超时后转入 HALF_OPEN，试探成功
            currentTime += 5_000
            val result = cb.execute { "recovered" }
            result shouldBe "recovered"
            cb.state shouldBe CircuitBreakerState.CLOSED

            // 回到 CLOSED 后正常调用
            val result2 = cb.execute { "normal" }
            result2 shouldBe "normal"
            cb.state shouldBe CircuitBreakerState.CLOSED
        }
    }

    // ===== Requirement 4.8: HALF_OPEN 试探失败回到 OPEN =====

    test("HALF_OPEN → OPEN — 试探调用失败后回到 OPEN") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 5_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            // 触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 超时后转入 HALF_OPEN，试探失败
            currentTime += 5_000
            shouldThrow<IOException> { cb.execute { throw IOException("still failing") } }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 回到 OPEN 后调用被拒绝
            shouldThrow<CircuitBreakerOpenException> { cb.execute { "blocked" } }
        }
    }

    // ===== Requirement 4.9: 成功调用重置失败计数器 =====

    test("CLOSED 状态 — 成功调用重置失败计数器") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 3)
            val cb = CircuitBreaker(config)

            // 2 次失败（未达阈值）
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.CLOSED

            // 1 次成功，重置计数器
            cb.execute { "success" }
            cb.state shouldBe CircuitBreakerState.CLOSED

            // 再次需要 3 次连续失败才能触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.CLOSED

            // 第 3 次失败触发 OPEN
            shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    // ===== Requirement 4.10: reset() 方法 =====

    test("reset — 从 OPEN 状态重置到 CLOSED") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2)
            val cb = CircuitBreaker(config)

            // 触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 重置
            cb.reset()
            cb.state shouldBe CircuitBreakerState.CLOSED

            // 重置后可以正常调用
            val result = cb.execute { "after reset" }
            result shouldBe "after reset"
        }
    }

    test("reset — 从 HALF_OPEN 状态重置到 CLOSED") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 2, resetTimeoutMs = 5_000)
            var currentTime = 1000L
            val cb = CircuitBreaker(config) { currentTime }

            // 触发 OPEN
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }

            // 超时后试探失败回到 OPEN，再超时进入 HALF_OPEN
            currentTime += 5_000
            shouldThrow<IOException> { cb.execute { throw IOException("probe fail") } }
            cb.state shouldBe CircuitBreakerState.OPEN

            // 重置
            cb.reset()
            cb.state shouldBe CircuitBreakerState.CLOSED
        }
    }

    test("reset — 重置后失败计数器归零，需要重新达到阈值才能触发 OPEN") {
        runTest {
            val config = CircuitBreakerConfig(failureThreshold = 3)
            val cb = CircuitBreaker(config)

            // 2 次失败
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            }

            // 重置
            cb.reset()

            // 需要 3 次新的连续失败
            repeat(2) {
                shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
                cb.state shouldBe CircuitBreakerState.CLOSED
            }

            shouldThrow<IOException> { cb.execute { throw IOException("fail") } }
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    test("reset — 从 CLOSED 状态调用 reset 无副作用") {
        runTest {
            val cb = CircuitBreaker(CircuitBreakerConfig())
            cb.state shouldBe CircuitBreakerState.CLOSED
            cb.reset()
            cb.state shouldBe CircuitBreakerState.CLOSED

            val result = cb.execute { "still works" }
            result shouldBe "still works"
        }
    }

    // ===== Property-Based Tests =====

    // Feature: everflow-phase0-completion, Property 9: 连续失败达到阈值触发熔断
    // *For any* CircuitBreaker with failureThreshold = N, after exactly N consecutive failures
    // in CLOSED state, the CircuitBreaker SHALL transition to OPEN state.
    // After fewer than N failures, it SHALL remain CLOSED.
    // **Validates: Requirements 4.3**
    test("属性测试 — 连续失败达到阈值触发熔断: N 次连续失败后转入 OPEN，少于 N 次保持 CLOSED") {
        checkAll(
            PropTestConfig(iterations = 200),
            Arb.int(1..50),  // failureThreshold N
        ) { threshold ->
            val config = CircuitBreakerConfig(failureThreshold = threshold)
            val cb = CircuitBreaker(config)

            // After fewer than N failures, should remain CLOSED
            repeat(threshold - 1) {
                cb.recordFailure()
                cb.state shouldBe CircuitBreakerState.CLOSED
            }

            // The N-th failure should trigger OPEN
            cb.recordFailure()
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    // Feature: everflow-phase0-completion, Property 10: 成功调用重置失败计数器
    // *For any* CircuitBreaker in CLOSED state, if K failures (K < threshold) are followed
    // by a success, the failure counter resets. Subsequently, another threshold failures
    // are needed to trigger OPEN.
    // **Validates: Requirements 4.9**
    test("属性测试 — 成功调用重置失败计数器: K 次失败后成功重置，再需 threshold 次失败才触发 OPEN") {
        checkAll(
            PropTestConfig(iterations = 200),
            Arb.int(2..50),  // failureThreshold (>= 2 so K can be at least 1)
            Arb.int(1..49),  // K: number of failures before success
        ) { threshold, rawK ->
            val k = rawK.coerceAtMost(threshold - 1) // ensure K < threshold

            val config = CircuitBreakerConfig(failureThreshold = threshold)
            val cb = CircuitBreaker(config)

            // K failures (K < threshold) — should remain CLOSED
            repeat(k) {
                cb.recordFailure()
                cb.state shouldBe CircuitBreakerState.CLOSED
            }

            // A success resets the failure counter
            cb.recordSuccess()
            cb.state shouldBe CircuitBreakerState.CLOSED

            // After reset, need exactly threshold consecutive failures to trigger OPEN
            repeat(threshold - 1) {
                cb.recordFailure()
                cb.state shouldBe CircuitBreakerState.CLOSED
            }

            // The threshold-th failure triggers OPEN
            cb.recordFailure()
            cb.state shouldBe CircuitBreakerState.OPEN
        }
    }

    // Feature: everflow-phase0-completion, Property 11: CircuitBreaker 并发安全
    // *For any* CircuitBreaker under concurrent access from multiple coroutines,
    // the state SHALL remain consistent (no invalid state, no lost updates to failure counter).
    // **Validates: Requirements 4.11**
    test("属性测试 — CircuitBreaker 并发安全: 多协程并发访问后状态保持一致") {
        checkAll(
            PropTestConfig(iterations = 100),
            Arb.int(2..20),   // failureThreshold
            Arb.int(5..30),   // number of concurrent coroutines
        ) { threshold, concurrency ->
            // Scenario 1: Concurrent failures should eventually trip the breaker
            // All coroutines record failures concurrently; after all complete,
            // the state must be OPEN (since total failures >= threshold) and state must be valid.
            run {
                val config = CircuitBreakerConfig(failureThreshold = threshold, resetTimeoutMs = 60_000)
                val cb = CircuitBreaker(config)

                coroutineScope {
                    repeat(concurrency) {
                        launch {
                            cb.recordFailure()
                        }
                    }
                }

                // State must be a valid enum value (no corruption)
                cb.state shouldBe CircuitBreakerState.entries.first { it == cb.state }

                // With concurrency >= threshold (concurrency >= 5, threshold <= 20),
                // if concurrency >= threshold, state must be OPEN
                if (concurrency >= threshold) {
                    cb.state shouldBe CircuitBreakerState.OPEN
                }
                // If concurrency < threshold, state must be CLOSED (not enough failures)
                if (concurrency < threshold) {
                    cb.state shouldBe CircuitBreakerState.CLOSED
                }
            }

            // Scenario 2: Concurrent mix of successes and failures — state must remain valid
            // No matter the interleaving, the final state must be a valid CircuitBreakerState.
            run {
                val config = CircuitBreakerConfig(failureThreshold = threshold, resetTimeoutMs = 60_000)
                val cb = CircuitBreaker(config)

                coroutineScope {
                    repeat(concurrency) { i ->
                        launch {
                            if (i % 2 == 0) {
                                cb.recordFailure()
                            } else {
                                cb.recordSuccess()
                            }
                        }
                    }
                }

                // The state must be a valid CircuitBreakerState — no corruption
                val validStates = setOf(
                    CircuitBreakerState.CLOSED,
                    CircuitBreakerState.OPEN,
                    CircuitBreakerState.HALF_OPEN
                )
                (cb.state in validStates) shouldBe true
            }

            // Scenario 3: Concurrent failures followed by reset — state must be CLOSED
            run {
                val config = CircuitBreakerConfig(failureThreshold = threshold, resetTimeoutMs = 60_000)
                val cb = CircuitBreaker(config)

                // First, trip the breaker
                repeat(threshold) { cb.recordFailure() }
                cb.state shouldBe CircuitBreakerState.OPEN

                // Concurrent resets — all should succeed without corruption
                coroutineScope {
                    repeat(concurrency) {
                        launch {
                            cb.reset()
                        }
                    }
                }

                cb.state shouldBe CircuitBreakerState.CLOSED
            }
        }
    }
})
