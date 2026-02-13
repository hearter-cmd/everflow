package com.everflow.tools.policy

import com.everflow.tools.model.PolicyDecision

/**
 * 策略检查器接口 — 端口
 *
 * 检查工具执行权限，返回策略决策。
 */
interface PolicyChecker {
    /**
     * 检查工具执行权限
     *
     * @param toolName 工具名称
     * @param agentId 调用方 Agent ID
     * @param arguments 工具参数
     * @return 策略决策
     */
    fun check(
        toolName: String,
        agentId: String,
        arguments: Map<String, Any?>,
    ): PolicyDecision
}
