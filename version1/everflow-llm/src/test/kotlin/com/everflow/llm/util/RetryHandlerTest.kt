package com.everflow.llm.util

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import java.util.concurrent.atomic.AtomicInteger

// Feature: everflow-phase1-completion, Property 31: RetryHandler 重试行为正确性

class RetryHandlerTest : FunSpec({

    /**
     * **Validates: Requirements 5.2, 5.3, 5.4, 5.5**
     *
     * Property 31: 对任意 maxRetries 值和操作序列，如果操作在第 K 次（K <= maxRetries+1）成功，
     * RetryHandler 应返回该次结果；如果所有尝试都失败，应抛出最后一次异常；
     * 如果异常被判定为不可重试，应立即抛出不再重试。
     */

    // --- 需求 5.2: 操作首次成功，直接返回结果不进行重试 ---
    test("Property 31a: 操作首次成功时直接返回结果，不进行重试") {
        checkAll(100, Arb.int(0..5), Arb.string(1..20)) { maxRetries, expectedResult ->
            val handler = RetryHandler(
                maxRetries = maxRetries,
                initialDelayMs = 1,
                maxDelayMs = 2,
            )
            val callCount = AtomicInteger(0)

            val result = handler.execute {
                callCount.incrementAndGet()
                expectedResult
            }

            result shouldBe expectedResult
            callCount.get() shouldBe 1
        }
    }

    // --- 需求 5.3: 操作在第 K 次成功（K <= maxRetries+1），返回该次结果 ---
    test("Property 31b: 操作在第 K 次尝试成功时返回该次结果") {
        // Generate maxRetries in [1..5] so there's room for at least one retry
        checkAll(100, Arb.int(1..5)) { maxRetries ->
            // successAttempt: 1-indexed attempt number where it succeeds (1..maxRetries+1)
            val successAttempt = Arb.int(1..maxRetries + 1).bind()
            val expectedResult = "success-at-$successAttempt"

            val handler = RetryHandler(
                maxRetries = maxRetries,
                initialDelayMs = 1,
                maxDelayMs = 2,
            )
            val callCount = AtomicInteger(0)

            val result = handler.execute {
                val attempt = callCount.incrementAndGet()
                if (attempt < successAttempt) {
                    throw RuntimeException("fail-attempt-$attempt")
                }
                expectedResult
            }

            result shouldBe expectedResult
            callCount.get() shouldBe successAttempt
        }
    }

    // --- 需求 5.4: 所有尝试都失败，抛出最后一次异常 ---
    test("Property 31c: 所有尝试都失败时抛出最后一次异常") {
        checkAll(100, Arb.int(0..5)) { maxRetries ->
            val handler = RetryHandler(
                maxRetries = maxRetries,
                initialDelayMs = 1,
                maxDelayMs = 2,
            )
            val callCount = AtomicInteger(0)
            val totalAttempts = maxRetries + 1

            val thrown = shouldThrow<RuntimeException> {
                handler.execute<String> {
                    val attempt = callCount.incrementAndGet()
                    throw RuntimeException("fail-attempt-$attempt")
                }
            }

            thrown.message shouldBe "fail-attempt-$totalAttempts"
            callCount.get() shouldBe totalAttempts
        }
    }

    // --- 需求 5.5: 异常被 isRetryable 判定为不可重试，立即抛出不再重试 ---
    test("Property 31d: 不可重试异常立即抛出，不再重试") {
        checkAll(100, Arb.int(1..5)) { maxRetries ->
            // failAttempt: the 1-indexed attempt where a non-retryable exception occurs
            val failAttempt = Arb.int(1..maxRetries + 1).bind()

            val handler = RetryHandler(
                maxRetries = maxRetries,
                initialDelayMs = 1,
                maxDelayMs = 2,
            )
            val callCount = AtomicInteger(0)

            val thrown = shouldThrow<IllegalStateException> {
                handler.execute<String>(
                    isRetryable = { it !is IllegalStateException },
                ) {
                    val attempt = callCount.incrementAndGet()
                    if (attempt < failAttempt) {
                        throw RuntimeException("retryable-$attempt")
                    }
                    throw IllegalStateException("non-retryable-at-$failAttempt")
                }
            }

            thrown.message shouldBe "non-retryable-at-$failAttempt"
            callCount.get() shouldBe failAttempt
        }
    }
})
