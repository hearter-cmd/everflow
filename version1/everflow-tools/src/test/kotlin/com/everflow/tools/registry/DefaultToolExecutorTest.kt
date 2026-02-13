package com.everflow.tools.registry

import com.everflow.tools.api.Tool
import com.everflow.tools.model.*
import com.everflow.tools.policy.PolicyChecker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import io.mockk.every
import io.mockk.mockk

class DefaultToolExecutorTest : FunSpec({

    fun stubTool(name: String, validateResult: ValidationResult = ValidationResult.Valid): Tool =
        object : Tool {
            override val name = name
            override val description = "stub"
            override val category = ToolCategory.OTHER
            override val parameters = ToolParameters()
            override suspend fun execute(arguments: Map<String, Any?>) =
                ToolResult.Success("executed $name")
            override fun validate(arguments: Map<String, Any?>) = validateResult
        }

    test("正常执行 — 策略允许、参数合法") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("my_tool"))
        val checker = mockk<PolicyChecker>()
        every { checker.check(any(), any(), any()) } returns PolicyDecision.Allow
        val executor = DefaultToolExecutor(registry, checker)

        val result = executor.execute("my_tool", emptyMap(), "agent-1")
        result.shouldBeInstanceOf<ToolResult.Success>()
        (result as ToolResult.Success).output shouldBe "executed my_tool"
    }

    test("工具不存在 — 返回 Error") {
        val registry = DefaultToolRegistry()
        val checker = mockk<PolicyChecker>()
        val executor = DefaultToolExecutor(registry, checker)

        val result = executor.execute("missing", emptyMap(), "agent-1")
        result.shouldBeInstanceOf<ToolResult.Error>()
        (result as ToolResult.Error).code shouldBe "TOOL_NOT_FOUND"
    }

    test("策略拒绝 — 返回 Error") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("my_tool"))
        val checker = mockk<PolicyChecker>()
        every { checker.check(any(), any(), any()) } returns PolicyDecision.Deny("not allowed")
        val executor = DefaultToolExecutor(registry, checker)

        val result = executor.execute("my_tool", emptyMap(), "agent-1")
        result.shouldBeInstanceOf<ToolResult.Error>()
        (result as ToolResult.Error).code shouldBe "POLICY_DENIED"
    }

    test("策略需审批 — 返回 NeedsApproval") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("my_tool"))
        val checker = mockk<PolicyChecker>()
        every { checker.check(any(), any(), any()) } returns PolicyDecision.RequireApproval("needs review")
        val executor = DefaultToolExecutor(registry, checker)

        val result = executor.execute("my_tool", emptyMap(), "agent-1")
        result.shouldBeInstanceOf<ToolResult.NeedsApproval>()
        (result as ToolResult.NeedsApproval).reason shouldBe "needs review"
    }

    test("参数校验失败 — 返回 Error") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("my_tool", ValidationResult.Invalid(listOf("missing path"))))
        val checker = mockk<PolicyChecker>()
        every { checker.check(any(), any(), any()) } returns PolicyDecision.Allow
        val executor = DefaultToolExecutor(registry, checker)

        val result = executor.execute("my_tool", emptyMap(), "agent-1")
        result.shouldBeInstanceOf<ToolResult.Error>()
        (result as ToolResult.Error).code shouldBe "VALIDATION_ERROR"
    }

    test("工具执行抛异常 — 返回 Error") {
        val registry = DefaultToolRegistry()
        val failingTool = object : Tool {
            override val name = "fail_tool"
            override val description = "fails"
            override val category = ToolCategory.OTHER
            override val parameters = ToolParameters()
            override suspend fun execute(arguments: Map<String, Any?>) =
                throw RuntimeException("boom")
            override fun validate(arguments: Map<String, Any?>) = ValidationResult.Valid
        }
        registry.register(failingTool)
        val checker = mockk<PolicyChecker>()
        every { checker.check(any(), any(), any()) } returns PolicyDecision.Allow
        val executor = DefaultToolExecutor(registry, checker)

        val result = executor.execute("fail_tool", emptyMap(), "agent-1")
        result.shouldBeInstanceOf<ToolResult.Error>()
        (result as ToolResult.Error).code shouldBe "EXECUTION_ERROR"
    }

    // Feature: everflow-phase1-llm-tools, Property 7: ToolExecutor 策略拒绝返回 Error
    test("Property 7: ToolExecutor 策略拒绝返回 Error") {
        val nonBlankString = arbitrary { rs ->
            val s = Arb.string(1..20).bind()
            if (s.isBlank()) "tool-${rs.random.nextInt()}" else s
        }
        checkAll(100, nonBlankString, nonBlankString) { toolName, agentId ->
            val registry = DefaultToolRegistry()
            registry.register(object : Tool {
                override val name = toolName
                override val description = "stub"
                override val category = ToolCategory.OTHER
                override val parameters = ToolParameters()
                override suspend fun execute(arguments: Map<String, Any?>) =
                    ToolResult.Success("should not reach")
                override fun validate(arguments: Map<String, Any?>) = ValidationResult.Valid
            })
            val checker = mockk<PolicyChecker>()
            every { checker.check(any(), any(), any()) } returns PolicyDecision.Deny("denied")
            val executor = DefaultToolExecutor(registry, checker)

            val result = executor.execute(toolName, emptyMap(), agentId)
            result.shouldBeInstanceOf<ToolResult.Error>()
            (result as ToolResult.Error).code shouldBe "POLICY_DENIED"
        }
    }

    // Feature: everflow-phase1-completion, Property 23: DefaultToolExecutor 策略执行一致性
    // **Validates: Requirements 2.7, 2.8, 2.9**

    val toolNameArb: Arb<String> = Arb.string(1..30, Codepoint.alphanumeric()).filter { it.isNotBlank() }
    val agentIdArb: Arb<String> = Arb.string(1..20, Codepoint.alphanumeric()).filter { it.isNotBlank() }
    val denyReasonArb: Arb<String> = Arb.string(1..50, Codepoint.alphanumeric()).filter { it.isNotBlank() }

    test("Property 23: PolicyChecker 返回 Deny 时工具不应被执行，返回 Error") {
        checkAll(100, toolNameArb, agentIdArb, denyReasonArb) { toolName, agentId, reason ->
            var toolExecuted = false
            val registry = DefaultToolRegistry()
            registry.register(object : Tool {
                override val name = toolName
                override val description = "stub"
                override val category = ToolCategory.OTHER
                override val parameters = ToolParameters()
                override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
                    toolExecuted = true
                    return ToolResult.Success("should not reach")
                }
                override fun validate(arguments: Map<String, Any?>) = ValidationResult.Valid
            })
            val checker = mockk<PolicyChecker>()
            every { checker.check(toolName, agentId, any()) } returns PolicyDecision.Deny(reason)
            val executor = DefaultToolExecutor(registry, checker)

            val result = executor.execute(toolName, emptyMap(), agentId)
            result.shouldBeInstanceOf<ToolResult.Error>()
            (result as ToolResult.Error).code shouldBe "POLICY_DENIED"
            toolExecuted shouldBe false
        }
    }

    test("Property 23: PolicyChecker 返回 Allow 且参数合法时工具应被执行并返回结果") {
        checkAll(100, toolNameArb, agentIdArb) { toolName, agentId ->
            var toolExecuted = false
            val expectedOutput = "result-$toolName"
            val registry = DefaultToolRegistry()
            registry.register(object : Tool {
                override val name = toolName
                override val description = "stub"
                override val category = ToolCategory.OTHER
                override val parameters = ToolParameters()
                override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
                    toolExecuted = true
                    return ToolResult.Success(expectedOutput)
                }
                override fun validate(arguments: Map<String, Any?>) = ValidationResult.Valid
            })
            val checker = mockk<PolicyChecker>()
            every { checker.check(toolName, agentId, any()) } returns PolicyDecision.Allow
            val executor = DefaultToolExecutor(registry, checker)

            val result = executor.execute(toolName, emptyMap(), agentId)
            result.shouldBeInstanceOf<ToolResult.Success>()
            (result as ToolResult.Success).output shouldBe expectedOutput
            toolExecuted shouldBe true
        }
    }

    test("Property 23: 工具参数校验失败时返回 Error 且 code 为 VALIDATION_ERROR") {
        val errorMsgArb = Arb.string(1..40, Codepoint.alphanumeric()).filter { it.isNotBlank() }
        checkAll(100, toolNameArb, agentIdArb, errorMsgArb) { toolName, agentId, errorMsg ->
            var toolExecuted = false
            val registry = DefaultToolRegistry()
            registry.register(object : Tool {
                override val name = toolName
                override val description = "stub"
                override val category = ToolCategory.OTHER
                override val parameters = ToolParameters()
                override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
                    toolExecuted = true
                    return ToolResult.Success("should not reach")
                }
                override fun validate(arguments: Map<String, Any?>) =
                    ValidationResult.Invalid(listOf(errorMsg))
            })
            val checker = mockk<PolicyChecker>()
            every { checker.check(toolName, agentId, any()) } returns PolicyDecision.Allow
            val executor = DefaultToolExecutor(registry, checker)

            val result = executor.execute(toolName, emptyMap(), agentId)
            result.shouldBeInstanceOf<ToolResult.Error>()
            (result as ToolResult.Error).code shouldBe "VALIDATION_ERROR"
            toolExecuted shouldBe false
        }
    }
})
