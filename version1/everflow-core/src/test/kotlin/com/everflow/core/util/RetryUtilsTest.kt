package com.everflow.core.util

import com.everflow.core.exception.RetryExhaustedException
import com.everflow.core.model.Result
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.flatMap
import io.kotest.property.checkAll
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.math.min
import kotlin.math.pow
import kotlin.reflect.KClass

class RetryUtilsTest : FunSpec({

    // ===== Requirement 1.1: 有效参数构造 =====

    test("RetryPolicy 有效参数构造 — 自定义参数正确存储") {
        val retryOn: Set<KClass<out Throwable>> = setOf(IOException::class)
        val retryIf: (Throwable) -> Boolean = { it.message != null }
        val policy = RetryPolicy(
            maxAttempts = 5,
            initialDelayMs = 500,
            maxDelayMs = 10_000,
            backoffMultiplier = 3.0,
            retryOn = retryOn,
            retryIf = retryIf,
        )

        policy.maxAttempts shouldBe 5
        policy.initialDelayMs shouldBe 500L
        policy.maxDelayMs shouldBe 10_000L
        policy.backoffMultiplier shouldBe 3.0
        policy.retryOn shouldBe retryOn
        policy.retryIf shouldBe retryIf
    }

    test("RetryPolicy.DEFAULT — 默认策略参数正确") {
        val policy = RetryPolicy.DEFAULT
        policy.maxAttempts shouldBe 3
        policy.initialDelayMs shouldBe 1_000L
        policy.maxDelayMs shouldBe 30_000L
        policy.backoffMultiplier shouldBe 2.0
        policy.retryOn shouldBe setOf(Exception::class)
    }

    test("RetryPolicy.NONE — 不重试策略 maxAttempts 为 1") {
        val policy = RetryPolicy.NONE
        policy.maxAttempts shouldBe 1
    }

    test("RetryPolicy.AGGRESSIVE — 激进重试策略参数正确") {
        val policy = RetryPolicy.AGGRESSIVE
        policy.maxAttempts shouldBe 5
        policy.initialDelayMs shouldBe 500L
        policy.maxDelayMs shouldBe 60_000L
        policy.backoffMultiplier shouldBe 2.0
    }

    test("RetryPolicy 边界值 — maxAttempts=1, initialDelayMs=1, maxDelayMs=initialDelayMs, backoffMultiplier=1.0") {
        val policy = RetryPolicy(
            maxAttempts = 1,
            initialDelayMs = 1,
            maxDelayMs = 1,
            backoffMultiplier = 1.0,
        )
        policy.maxAttempts shouldBe 1
        policy.initialDelayMs shouldBe 1L
        policy.maxDelayMs shouldBe 1L
        policy.backoffMultiplier shouldBe 1.0
    }

    // ===== Requirement 1.2: 无效参数抛出 IllegalArgumentException =====

    test("RetryPolicy 无效参数 — maxAttempts <= 0 抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            RetryPolicy(maxAttempts = 0)
        }.message shouldContain "maxAttempts"

        shouldThrow<IllegalArgumentException> {
            RetryPolicy(maxAttempts = -1)
        }.message shouldContain "maxAttempts"
    }

    test("RetryPolicy 无效参数 — initialDelayMs <= 0 抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            RetryPolicy(initialDelayMs = 0)
        }.message shouldContain "initialDelayMs"

        shouldThrow<IllegalArgumentException> {
            RetryPolicy(initialDelayMs = -100)
        }.message shouldContain "initialDelayMs"
    }

    test("RetryPolicy 无效参数 — maxDelayMs < initialDelayMs 抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            RetryPolicy(initialDelayMs = 1000, maxDelayMs = 500)
        }.message shouldContain "maxDelayMs"
    }

    test("RetryPolicy 无效参数 — backoffMultiplier < 1.0 抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            RetryPolicy(backoffMultiplier = 0.5)
        }.message shouldContain "backoffMultiplier"

        shouldThrow<IllegalArgumentException> {
            RetryPolicy(backoffMultiplier = 0.0)
        }.message shouldContain "backoffMultiplier"
    }

    // ===== Requirement 1.4: shouldRetry 类型匹配和谓词逻辑 =====

    test("shouldRetry — 异常类型匹配且谓词为 true 时返回 true") {
        val policy = RetryPolicy(retryOn = setOf(IOException::class))
        policy.shouldRetry(IOException("test")) shouldBe true
    }

    test("shouldRetry — 异常类型不匹配时返回 false") {
        val policy = RetryPolicy(retryOn = setOf(IOException::class))
        policy.shouldRetry(IllegalStateException("test")) shouldBe false
    }

    test("shouldRetry — 异常类型匹配但谓词为 false 时返回 false") {
        val policy = RetryPolicy(
            retryOn = setOf(IOException::class),
            retryIf = { false },
        )
        policy.shouldRetry(IOException("test")) shouldBe false
    }

    test("shouldRetry — 子类异常匹配父类类型时返回 true") {
        val policy = RetryPolicy(retryOn = setOf(Exception::class))
        policy.shouldRetry(IOException("test")) shouldBe true
        policy.shouldRetry(IllegalArgumentException("test")) shouldBe true
    }

    test("shouldRetry — 多个可重试类型中匹配任一即可") {
        val policy = RetryPolicy(
            retryOn = setOf(IOException::class, IllegalStateException::class),
        )
        policy.shouldRetry(IOException("io")) shouldBe true
        policy.shouldRetry(IllegalStateException("state")) shouldBe true
        policy.shouldRetry(IllegalArgumentException("arg")) shouldBe false
    }

    test("shouldRetry — 谓词基于异常内容做判断") {
        val policy = RetryPolicy(
            retryOn = setOf(Exception::class),
            retryIf = { it.message?.contains("retryable") == true },
        )
        policy.shouldRetry(Exception("retryable error")) shouldBe true
        policy.shouldRetry(Exception("fatal error")) shouldBe false
    }

    test("shouldRetry — 空 retryOn 集合时始终返回 false") {
        val policy = RetryPolicy(retryOn = emptySet())
        policy.shouldRetry(Exception("test")) shouldBe false
        policy.shouldRetry(IOException("test")) shouldBe false
    }

    // ===== Requirement 1.5: withRetry 首次成功直接返回 =====

    test("withRetry — 首次成功直接返回结果，不重试") {
        runTest {
            var callCount = 0
            val result = RetryUtils.withRetry(RetryPolicy.DEFAULT) { attempt ->
                callCount++
                "success"
            }
            result shouldBe "success"
            callCount shouldBe 1
        }
    }

    // ===== Requirement 1.6: withRetry 重试后成功 =====

    test("withRetry — 第一次失败、第二次成功时返回结果") {
        runTest {
            var callCount = 0
            val policy = RetryPolicy(maxAttempts = 3, initialDelayMs = 1, maxDelayMs = 1)
            val result = RetryUtils.withRetry(policy) { attempt ->
                callCount++
                if (attempt == 0) throw IOException("transient error")
                "recovered"
            }
            result shouldBe "recovered"
            callCount shouldBe 2
        }
    }

    test("withRetry — 多次失败后在最后一次尝试成功") {
        runTest {
            var callCount = 0
            val policy = RetryPolicy(maxAttempts = 4, initialDelayMs = 1, maxDelayMs = 1)
            val result = RetryUtils.withRetry(policy) { attempt ->
                callCount++
                if (attempt < 3) throw IOException("fail $attempt")
                "final success"
            }
            result shouldBe "final success"
            callCount shouldBe 4
        }
    }

    // ===== Requirement 1.7: withRetry 全部失败抛 RetryExhaustedException =====

    test("withRetry — 全部失败抛出 RetryExhaustedException，包含正确的 attempts 和 cause") {
        runTest {
            val policy = RetryPolicy(maxAttempts = 3, initialDelayMs = 1, maxDelayMs = 1)
            val ex = shouldThrow<RetryExhaustedException> {
                RetryUtils.withRetry(policy, "test-op") {
                    throw IOException("always fail")
                }
            }
            ex.attempts shouldBe 3
            ex.cause.shouldBeInstanceOf<IOException>()
            ex.message shouldContain "test-op"
            ex.message shouldContain "3 attempts"
        }
    }

    // ===== Requirement 1.8: 非可重试异常立即抛出 =====

    test("withRetry — 非可重试异常立即抛出，不再重试") {
        runTest {
            var callCount = 0
            val policy = RetryPolicy(
                maxAttempts = 3,
                initialDelayMs = 1,
                maxDelayMs = 1,
                retryOn = setOf(IOException::class),
            )
            shouldThrow<IllegalStateException> {
                RetryUtils.withRetry(policy) {
                    callCount++
                    throw IllegalStateException("non-retryable")
                }
            }
            callCount shouldBe 1
        }
    }

    test("withRetry — 谓词返回 false 的异常立即抛出") {
        runTest {
            var callCount = 0
            val policy = RetryPolicy(
                maxAttempts = 3,
                initialDelayMs = 1,
                maxDelayMs = 1,
                retryOn = setOf(Exception::class),
                retryIf = { it.message?.contains("retryable") == true },
            )
            shouldThrow<Exception> {
                RetryUtils.withRetry(policy) {
                    callCount++
                    throw Exception("fatal error")
                }
            }
            callCount shouldBe 1
        }
    }

    // ===== Requirement 1.9: withRetryResult 返回 Result 类型 =====

    test("withRetryResult — 成功时返回 Result.Success") {
        runTest {
            val policy = RetryPolicy(maxAttempts = 3, initialDelayMs = 1, maxDelayMs = 1)
            val result = RetryUtils.withRetryResult(policy) { "ok" }
            result.shouldBeInstanceOf<Result.Success<String>>()
            result.value shouldBe "ok"
        }
    }

    test("withRetryResult — 全部失败时返回 Result.Failure") {
        runTest {
            val policy = RetryPolicy(maxAttempts = 2, initialDelayMs = 1, maxDelayMs = 1)
            val result = RetryUtils.withRetryResult(policy, "test-op") {
                throw IOException("fail")
            }
            result.shouldBeInstanceOf<Result.Failure>()
            result.isFailure shouldBe true
        }
    }

    // ===== Property-Based Tests =====

    // Feature: everflow-phase0-completion, Property 2: RetryPolicy 延迟计算公式正确
    // **Validates: Requirements 1.3**
    test("属性测试 — RetryPolicy 延迟计算公式: delayForAttempt(n) == min(initialDelayMs * backoffMultiplier^n, maxDelayMs)") {
        checkAll(
            PropTestConfig(iterations = 200),
            Arb.long(1L..10_000L),          // initialDelayMs: positive
            Arb.double(1.0..5.0),            // backoffMultiplier: >= 1.0
            Arb.int(0..30),                  // attempt: non-negative, capped to avoid overflow
        ) { initialDelayMs, backoffMultiplier, attempt ->
            // maxDelayMs must be >= initialDelayMs; generate in range [initialDelayMs, initialDelayMs * 100]
            val maxDelayMs = initialDelayMs * 100

            val policy = RetryPolicy(
                maxAttempts = 3,
                initialDelayMs = initialDelayMs,
                maxDelayMs = maxDelayMs,
                backoffMultiplier = backoffMultiplier,
            )

            val actual = policy.delayForAttempt(attempt)
            val expected = min(
                (initialDelayMs * backoffMultiplier.pow(attempt.toDouble())).toLong(),
                maxDelayMs,
            )

            actual shouldBe expected
        }
    }

    // Feature: everflow-phase0-completion, Property 3: shouldRetry 是类型匹配与谓词的合取
    // **Validates: Requirements 1.4**
    test("属性测试 — shouldRetry 是类型匹配与谓词的合取: shouldRetry(t) == (t matches retryOn) AND retryIf(t)") {
        // Throwable pool: concrete types for generation
        val throwableFactories: List<() -> Throwable> = listOf(
            { IOException("io error") },
            { IllegalStateException("illegal state") },
            { RuntimeException("runtime error") },
            { IllegalArgumentException("illegal arg") },
            { UnsupportedOperationException("unsupported") },
            { NullPointerException("npe") },
            { NoSuchElementException("no such element") },
            { Exception("generic exception") },
        )

        // retryOn subsets: different combinations of exception types
        val retryOnSets: List<Set<KClass<out Throwable>>> = listOf(
            emptySet(),
            setOf(IOException::class),
            setOf(IllegalStateException::class),
            setOf(RuntimeException::class),
            setOf(IOException::class, IllegalStateException::class),
            setOf(Exception::class),
            setOf(IOException::class, IllegalArgumentException::class, NullPointerException::class),
        )

        // retryIf predicates: always-true, always-false, and content-based
        val predicates: List<Pair<String, (Throwable) -> Boolean>> = listOf(
            "always true" to { _: Throwable -> true },
            "always false" to { _: Throwable -> false },
            "message contains 'io'" to { t: Throwable -> t.message?.contains("io") == true },
        )

        // Generate indices into the pools
        val arbThrowableIdx = Arb.int(0 until throwableFactories.size)
        val arbRetryOnIdx = Arb.int(0 until retryOnSets.size)
        val arbPredicateIdx = Arb.int(0 until predicates.size)

        checkAll(
            PropTestConfig(iterations = 200),
            arbThrowableIdx,
            arbRetryOnIdx,
            arbPredicateIdx,
        ) { throwableIdx, retryOnIdx, predicateIdx ->
            val throwable = throwableFactories[throwableIdx]()
            val retryOn = retryOnSets[retryOnIdx]
            val (_, retryIf) = predicates[predicateIdx]

            val policy = RetryPolicy(
                retryOn = retryOn,
                retryIf = retryIf,
            )

            val typeMatch = retryOn.any { it.isInstance(throwable) }
            val predicateResult = retryIf(throwable)
            val expected = typeMatch && predicateResult

            policy.shouldRetry(throwable) shouldBe expected
        }
    }
})
