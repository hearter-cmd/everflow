package com.everflow.tools.registry

import com.everflow.tools.api.ToolExecutor
import com.everflow.tools.api.ToolRegistry
import com.everflow.tools.model.PolicyDecision
import com.everflow.tools.model.ToolResult
import com.everflow.tools.model.ValidationResult
import com.everflow.tools.policy.PolicyChecker

/**
 * 默认工具执行器实现
 *
 * 执行顺序：检查策略 → 验证参数 → 执行工具。
 */
class DefaultToolExecutor(
    private val registry: ToolRegistry,
    private val policyChecker: PolicyChecker,
) : ToolExecutor {

    override suspend fun execute(
        toolName: String,
        arguments: Map<String, Any?>,
        agentId: String,
    ): ToolResult {
        // 1. 查找工具
        val tool = registry.get(toolName)
            ?: return ToolResult.Error(error = "Tool not found: $toolName", code = "TOOL_NOT_FOUND")

        // 2. 检查策略
        when (val decision = policyChecker.check(toolName, agentId, arguments)) {
            is PolicyDecision.Allow -> { /* 继续 */ }
            is PolicyDecision.Deny -> return ToolResult.Error(
                error = "Policy denied: ${decision.reason}",
                code = "POLICY_DENIED",
            )
            is PolicyDecision.RequireApproval -> return ToolResult.NeedsApproval(
                reason = decision.reason,
                tool = toolName,
            )
        }

        // 3. 验证参数
        when (val validation = tool.validate(arguments)) {
            is ValidationResult.Valid -> { /* 继续 */ }
            is ValidationResult.Invalid -> return ToolResult.Error(
                error = "Validation failed: ${validation.errors.joinToString("; ")}",
                code = "VALIDATION_ERROR",
            )
        }

        // 4. 执行工具
        return try {
            tool.execute(arguments)
        } catch (e: Exception) {
            ToolResult.Error(
                error = "Tool execution failed: ${e.message}",
                code = "EXECUTION_ERROR",
            )
        }
    }
}
