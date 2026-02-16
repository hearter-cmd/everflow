package com.everflow.agent.config

import io.kotest.assertions.throwables.shouldNotThrow
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase2-advanced, Property 17: AgentConfig 防御性校验

/**
 * AgentConfig 防御性校验属性测试
 *
 * **Validates: Requirements 13.2**
 *
 * 验证：对任意非法配置参数（负数、空字符串、超范围值），AgentConfig 构造应抛出 IllegalArgumentException。
 * 同时验证：对任意合法配置参数，AgentConfig 构造应成功。
 */
class AgentConfigPropertyTest : FunSpec({

    // ===== 合法值生成器 =====
    val validMaxConcurrentSessions = Arb.int(1..1000)
    val validDefaultTimeoutMs = Arb.long(1L..10_000_000L)
    val validDefaultModel = Arb.string(1..50).filter { it.isNotBlank() }
    val validDefaultTemperature = Arb.double(0.0..2.0)
    val validDefaultMaxTokens = Arb.int(1..100_000)
    val validMaxRetries = Arb.int(0..100)
    val validRetryDelayMs = Arb.long(0L..60_000L)

    // ===== 非法值生成器 =====
    val invalidMaxConcurrentSessions = Arb.int(Int.MIN_VALUE..0)
    val invalidDefaultTimeoutMs = Arb.long(Long.MIN_VALUE..0L)
    val invalidDefaultModel = Arb.element("", " ", "  ", "\t", "\n", "   \t  ")
    val invalidTemperatureTooLow = Arb.double(-100.0, -Double.MIN_VALUE)
    val invalidTemperatureTooHigh = Arb.double(2.0 + 1e-9, 100.0)
    val invalidDefaultMaxTokens = Arb.int(Int.MIN_VALUE..0)
    val invalidMaxRetries = Arb.int(Int.MIN_VALUE..-1)
    val invalidRetryDelayMs = Arb.long(Long.MIN_VALUE..-1L)

    test("Property 17: 合法参数 — 对任意合法配置参数组合，AgentConfig 构造应成功") {
        checkAll(
            100,
            validMaxConcurrentSessions,
            validDefaultTimeoutMs,
            validDefaultModel,
            validDefaultTemperature,
            validDefaultMaxTokens,
            validMaxRetries,
            validRetryDelayMs,
        ) { sessions, timeout, model, temp, tokens, retries, delay ->
            shouldNotThrow<IllegalArgumentException> {
                AgentConfig(
                    maxConcurrentSessions = sessions,
                    defaultTimeoutMs = timeout,
                    defaultModel = model,
                    defaultTemperature = temp,
                    defaultMaxTokens = tokens,
                    maxRetries = retries,
                    retryDelayMs = delay,
                )
            }
        }
    }

    test("Property 17: 非法 maxConcurrentSessions — 对任意 <= 0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidMaxConcurrentSessions) { sessions ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(maxConcurrentSessions = sessions)
            }
        }
    }

    test("Property 17: 非法 defaultTimeoutMs — 对任意 <= 0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidDefaultTimeoutMs) { timeout ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(defaultTimeoutMs = timeout)
            }
        }
    }

    test("Property 17: 非法 defaultModel — 对任意空白字符串应抛出 IllegalArgumentException") {
        checkAll(100, invalidDefaultModel) { model ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(defaultModel = model)
            }
        }
    }

    test("Property 17: 非法 defaultTemperature 过低 — 对任意 < 0.0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidTemperatureTooLow) { temp ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(defaultTemperature = temp)
            }
        }
    }

    test("Property 17: 非法 defaultTemperature 过高 — 对任意 > 2.0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidTemperatureTooHigh) { temp ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(defaultTemperature = temp)
            }
        }
    }

    test("Property 17: 非法 defaultMaxTokens — 对任意 <= 0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidDefaultMaxTokens) { tokens ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(defaultMaxTokens = tokens)
            }
        }
    }

    test("Property 17: 非法 maxRetries — 对任意 < 0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidMaxRetries) { retries ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(maxRetries = retries)
            }
        }
    }

    test("Property 17: 非法 retryDelayMs — 对任意 < 0 的值应抛出 IllegalArgumentException") {
        checkAll(100, invalidRetryDelayMs) { delay ->
            shouldThrow<IllegalArgumentException> {
                AgentConfig(retryDelayMs = delay)
            }
        }
    }
})
