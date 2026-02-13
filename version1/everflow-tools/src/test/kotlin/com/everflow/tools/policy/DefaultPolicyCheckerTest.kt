package com.everflow.tools.policy

import com.everflow.tools.model.PolicyDecision
import com.everflow.tools.model.ToolPolicy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase1-completion, Property 32: DefaultPolicyChecker 策略决策正确性
class DefaultPolicyCheckerTest : FunSpec({

    // 生成合法的工具名称
    val toolNameArb = Arb.string(3..20, Codepoint.alphanumeric())
        .filter { it.isNotBlank() }

    // 生成不重复的工具名称集合
    fun distinctToolNamesArb(size: IntRange = 0..5): Arb<Set<String>> =
        Arb.list(toolNameArb, size).map { it.toSet() }

    // 生成 ToolPolicy
    val toolPolicyArb: Arb<ToolPolicy> = arbitrary {
        val denied = distinctToolNamesArb(0..3).bind()
        val requireApproval = distinctToolNamesArb(0..3).bind()
        val allowed = distinctToolNamesArb(0..5).bind()
        ToolPolicy(
            allowedTools = allowed,
            deniedTools = denied,
            requireApprovalTools = requireApproval,
        )
    }

    // **Validates: Requirements 9.2, 9.3, 9.4, 9.5, 9.6**
    test("Property 32: DefaultPolicyChecker 策略决策正确性 — 全局策略") {
        checkAll(100, toolPolicyArb, toolNameArb) { policy, toolName ->
            val checker = DefaultPolicyChecker(globalPolicy = policy)
            val decision = checker.check(toolName, "agent-1", emptyMap())

            val expected = when {
                toolName in policy.deniedTools -> PolicyDecision.Deny("denied by policy")
                toolName in policy.requireApprovalTools -> PolicyDecision.RequireApproval("requires approval")
                policy.allowedTools.isNotEmpty() && toolName !in policy.allowedTools ->
                    PolicyDecision.Deny("not in allowed list")
                else -> PolicyDecision.Allow
            }

            decision shouldBe expected
        }
    }

    // **Validates: Requirements 9.2, 9.3, 9.4, 9.5, 9.6**
    test("Property 32: DefaultPolicyChecker 策略决策正确性 — Agent 策略优先于全局策略") {
        checkAll(100, toolPolicyArb, toolPolicyArb, toolNameArb) { globalPolicy, agentPolicy, toolName ->
            val agentId = "test-agent"
            val checker = DefaultPolicyChecker(
                globalPolicy = globalPolicy,
                agentPolicies = mapOf(agentId to agentPolicy),
            )
            val decision = checker.check(toolName, agentId, emptyMap())

            // Agent 策略应被使用，而非全局策略
            val expected = when {
                toolName in agentPolicy.deniedTools -> PolicyDecision.Deny("denied by policy")
                toolName in agentPolicy.requireApprovalTools -> PolicyDecision.RequireApproval("requires approval")
                agentPolicy.allowedTools.isNotEmpty() && toolName !in agentPolicy.allowedTools ->
                    PolicyDecision.Deny("not in allowed list")
                else -> PolicyDecision.Allow
            }

            decision shouldBe expected
        }
    }

    // **Validates: Requirements 9.6**
    test("Property 32: Agent 无策略时回退到全局策略") {
        checkAll(100, toolPolicyArb, toolNameArb) { globalPolicy, toolName ->
            val checker = DefaultPolicyChecker(
                globalPolicy = globalPolicy,
                agentPolicies = mapOf("other-agent" to ToolPolicy(deniedTools = setOf("everything"))),
            )
            // 使用不存在于 agentPolicies 中的 agentId，应回退到全局策略
            val decision = checker.check(toolName, "unknown-agent", emptyMap())

            val expected = when {
                toolName in globalPolicy.deniedTools -> PolicyDecision.Deny("denied by policy")
                toolName in globalPolicy.requireApprovalTools -> PolicyDecision.RequireApproval("requires approval")
                globalPolicy.allowedTools.isNotEmpty() && toolName !in globalPolicy.allowedTools ->
                    PolicyDecision.Deny("not in allowed list")
                else -> PolicyDecision.Allow
            }

            decision shouldBe expected
        }
    }

    // **Validates: Requirements 9.2**
    test("deniedTools 中的工具始终返回 Deny") {
        checkAll(100, toolNameArb) { toolName ->
            val policy = ToolPolicy(
                deniedTools = setOf(toolName),
                requireApprovalTools = setOf(toolName), // 即使同时在 requireApproval 中
                allowedTools = setOf(toolName),          // 即使同时在 allowed 中
            )
            val checker = DefaultPolicyChecker(globalPolicy = policy)
            val decision = checker.check(toolName, "agent", emptyMap())
            decision.shouldBeInstanceOf<PolicyDecision.Deny>()
        }
    }

    // **Validates: Requirements 9.5**
    test("allowedTools 为空且不在 denied/requireApproval 中时返回 Allow") {
        checkAll(100, toolNameArb) { toolName ->
            val policy = ToolPolicy(
                allowedTools = emptySet(),
                deniedTools = emptySet(),
                requireApprovalTools = emptySet(),
            )
            val checker = DefaultPolicyChecker(globalPolicy = policy)
            checker.check(toolName, "agent", emptyMap()) shouldBe PolicyDecision.Allow
        }
    }
})
