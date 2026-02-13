package com.everflow.tools.policy

import com.everflow.tools.model.PolicyDecision
import com.everflow.tools.model.ToolPolicy

/**
 * 默认策略检查器 — 适配器
 *
 * 基于 [ToolPolicy] 的策略检查实现。
 * 检查顺序：Agent 策略优先 → 全局策略；deniedTools → requireApprovalTools → allowedTools → Allow。
 *
 * @param globalPolicy 全局工具策略
 * @param agentPolicies Agent 级别策略映射（agentId → ToolPolicy）
 */
class DefaultPolicyChecker(
    private val globalPolicy: ToolPolicy = ToolPolicy(),
    private val agentPolicies: Map<String, ToolPolicy> = emptyMap(),
) : PolicyChecker {

    override fun check(toolName: String, agentId: String, arguments: Map<String, Any?>): PolicyDecision {
        val policy = agentPolicies[agentId] ?: globalPolicy

        if (toolName in policy.deniedTools) return PolicyDecision.Deny("denied by policy")
        if (toolName in policy.requireApprovalTools) return PolicyDecision.RequireApproval("requires approval")
        if (policy.allowedTools.isNotEmpty() && toolName !in policy.allowedTools) {
            return PolicyDecision.Deny("not in allowed list")
        }
        return PolicyDecision.Allow
    }
}
