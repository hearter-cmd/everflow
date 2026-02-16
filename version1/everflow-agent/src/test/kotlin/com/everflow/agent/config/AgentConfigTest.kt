package com.everflow.agent.config

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class AgentConfigTest : FunSpec({

    // ===== 默认值测试 =====

    test("AgentConfig — 默认值正确") {
        val config = AgentConfig()
        config.maxConcurrentSessions shouldBe 10
        config.defaultTimeoutMs shouldBe 1_800_000L
        config.defaultModel shouldBe "claude-sonnet-4-20250514"
        config.defaultTemperature shouldBe 0.1
        config.defaultMaxTokens shouldBe 4096
        config.maxRetries shouldBe 3
        config.retryDelayMs shouldBe 1000L
    }

    test("AgentConfig — 自定义值正确") {
        val config = AgentConfig(
            maxConcurrentSessions = 20,
            defaultTimeoutMs = 60_000L,
            defaultModel = "gpt-4",
            defaultTemperature = 0.7,
            defaultMaxTokens = 8192,
            maxRetries = 5,
            retryDelayMs = 2000L,
        )
        config.maxConcurrentSessions shouldBe 20
        config.defaultTimeoutMs shouldBe 60_000L
        config.defaultModel shouldBe "gpt-4"
        config.defaultTemperature shouldBe 0.7
        config.defaultMaxTokens shouldBe 8192
        config.maxRetries shouldBe 5
        config.retryDelayMs shouldBe 2000L
    }

    // ===== 防御性校验测试 =====

    test("AgentConfig — 拒绝 maxConcurrentSessions <= 0") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(maxConcurrentSessions = 0)
        }
        shouldThrow<IllegalArgumentException> {
            AgentConfig(maxConcurrentSessions = -1)
        }
    }

    test("AgentConfig — 拒绝 defaultTimeoutMs <= 0") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultTimeoutMs = 0)
        }
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultTimeoutMs = -1)
        }
    }

    test("AgentConfig — 拒绝空白 defaultModel") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultModel = "")
        }
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultModel = "   ")
        }
    }

    test("AgentConfig — 拒绝 defaultTemperature 超出 [0.0, 2.0]") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultTemperature = -0.1)
        }
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultTemperature = 2.1)
        }
    }

    test("AgentConfig — 接受 defaultTemperature 边界值") {
        AgentConfig(defaultTemperature = 0.0).defaultTemperature shouldBe 0.0
        AgentConfig(defaultTemperature = 2.0).defaultTemperature shouldBe 2.0
    }

    test("AgentConfig — 拒绝 defaultMaxTokens <= 0") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultMaxTokens = 0)
        }
        shouldThrow<IllegalArgumentException> {
            AgentConfig(defaultMaxTokens = -1)
        }
    }

    test("AgentConfig — 拒绝 maxRetries < 0") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(maxRetries = -1)
        }
    }

    test("AgentConfig — 接受 maxRetries = 0") {
        AgentConfig(maxRetries = 0).maxRetries shouldBe 0
    }

    test("AgentConfig — 拒绝 retryDelayMs < 0") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(retryDelayMs = -1)
        }
    }

    test("AgentConfig — 接受 retryDelayMs = 0") {
        AgentConfig(retryDelayMs = 0).retryDelayMs shouldBe 0
    }

    // ===== data class 行为测试 =====

    test("AgentConfig — copy 保持不可变语义") {
        val original = AgentConfig()
        val copied = original.copy(maxConcurrentSessions = 20)
        original.maxConcurrentSessions shouldBe 10
        copied.maxConcurrentSessions shouldBe 20
    }

    test("AgentConfig — copy 也触发校验") {
        val config = AgentConfig()
        shouldThrow<IllegalArgumentException> {
            config.copy(maxConcurrentSessions = -1)
        }
    }

    test("AgentConfig — equals 和 hashCode 正确") {
        val a = AgentConfig()
        val b = AgentConfig()
        (a == b) shouldBe true
        (a.hashCode() == b.hashCode()) shouldBe true
    }
})
