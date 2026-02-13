package com.everflow.llm.model

import kotlinx.serialization.Serializable

/**
 * 思考模式配置 — 值对象
 *
 * 控制 LLM 的扩展思考（Extended Thinking）行为。
 */
@Serializable
data class ThinkingConfig(
    /** 是否启用思考模式 */
    val enabled: Boolean = false,
    /** 思考预算 token 数，启用时必须为正数 */
    val budgetTokens: Int? = null,
) {
    init {
        budgetTokens?.let { require(it > 0) { "budgetTokens must be positive" } }
    }
}
