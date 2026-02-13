package com.everflow.agent.spec

import com.everflow.tools.model.ToolPolicy
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

class AgentSpecTest : FunSpec({

    // ===== AgentRole 单元测试 =====

    test("AgentRole — 包含 4 种角色") {
        AgentRole.entries shouldHaveSize 4
        val expected = setOf(
            AgentRole.COORDINATOR, AgentRole.SPECIALIST,
            AgentRole.ADVISOR, AgentRole.EXECUTOR,
        )
        AgentRole.entries.toSet() shouldBe expected
    }

    // ===== AgentState 单元测试 =====

    test("AgentState — 包含 7 种状态") {
        AgentState.entries shouldHaveSize 7
        val expected = setOf(
            AgentState.IDLE, AgentState.EXECUTING, AgentState.COMPLETED,
            AgentState.FAILED, AgentState.CANCELLED,
            AgentState.WAITING_TOOL, AgentState.WAITING_APPROVAL,
        )
        AgentState.entries.toSet() shouldBe expected
    }

    // ===== AgentSpec 单元测试 =====

    test("AgentSpec — 默认值正确") {
        val spec = AgentSpec(
            name = "test-agent",
            displayName = "Test Agent",
            role = AgentRole.EXECUTOR,
            model = "gpt-4",
            systemPrompt = "You are a test agent.",
        )
        spec.temperature shouldBe 0.1
        spec.maxTokens shouldBe 4096
        spec.thinking shouldBe null
        spec.toolPolicy shouldBe ToolPolicy()
        spec.timeout shouldBe 0L
        spec.delegateTargets shouldBe emptySet()
    }

    test("AgentSpec — 拒绝空白 name") {
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt",
            )
        }
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "   ", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt",
            )
        }
    }

    test("AgentSpec — 拒绝空白 systemPrompt") {
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "",
            )
        }
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "   ",
            )
        }
    }

    test("AgentSpec — 拒绝非法 temperature") {
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt", temperature = -0.1,
            )
        }
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt", temperature = 2.1,
            )
        }
    }

    test("AgentSpec — 拒绝非法 maxTokens") {
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt", maxTokens = 0,
            )
        }
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt", maxTokens = -1,
            )
        }
    }

    test("AgentSpec — 拒绝非法 timeout") {
        shouldThrow<IllegalArgumentException> {
            AgentSpec(
                name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                model = "gpt-4", systemPrompt = "prompt", timeout = -1,
            )
        }
    }

    // ===== Property 15: AgentSpec 拒绝非法参数 =====
    // **Validates: Requirements 11.2**

    test("Property 15: AgentSpec 拒绝空白 name") {
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankName ->
            shouldThrow<IllegalArgumentException> {
                AgentSpec(
                    name = blankName, displayName = "X", role = AgentRole.EXECUTOR,
                    model = "gpt-4", systemPrompt = "prompt",
                )
            }
        }
    }

    test("Property 15: AgentSpec 拒绝空白 systemPrompt") {
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankPrompt ->
            shouldThrow<IllegalArgumentException> {
                AgentSpec(
                    name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                    model = "gpt-4", systemPrompt = blankPrompt,
                )
            }
        }
    }

    test("Property 15: AgentSpec 拒绝 temperature 超出 [0.0, 2.0]") {
        // temperature < 0
        checkAll(100, Arb.double(-100.0..-0.01)) { temp ->
            shouldThrow<IllegalArgumentException> {
                AgentSpec(
                    name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                    model = "gpt-4", systemPrompt = "prompt", temperature = temp,
                )
            }
        }
        // temperature > 2.0
        checkAll(100, Arb.double(2.01..100.0)) { temp ->
            shouldThrow<IllegalArgumentException> {
                AgentSpec(
                    name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                    model = "gpt-4", systemPrompt = "prompt", temperature = temp,
                )
            }
        }
    }

    test("Property 15: AgentSpec 拒绝 maxTokens <= 0") {
        checkAll(100, Arb.int(Int.MIN_VALUE..0)) { tokens ->
            shouldThrow<IllegalArgumentException> {
                AgentSpec(
                    name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                    model = "gpt-4", systemPrompt = "prompt", maxTokens = tokens,
                )
            }
        }
    }

    test("Property 15: AgentSpec 拒绝 timeout < 0") {
        checkAll(100, Arb.int(Int.MIN_VALUE..-1)) { timeout ->
            shouldThrow<IllegalArgumentException> {
                AgentSpec(
                    name = "agent", displayName = "X", role = AgentRole.EXECUTOR,
                    model = "gpt-4", systemPrompt = "prompt", timeout = timeout.toLong(),
                )
            }
        }
    }
})
