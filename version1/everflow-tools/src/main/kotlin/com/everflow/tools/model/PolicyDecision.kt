package com.everflow.tools.model

/**
 * 策略决策 — 密封接口
 *
 * 策略检查器对工具执行请求的裁决结果。
 */
sealed interface PolicyDecision {
    /** 允许执行 */
    data object Allow : PolicyDecision

    /** 拒绝执行 */
    data class Deny(val reason: String) : PolicyDecision

    /** 需要审批 */
    data class RequireApproval(val reason: String) : PolicyDecision
}
