package com.everflow.tools.model

/**
 * 参数验证结果 — 密封接口
 */
sealed interface ValidationResult {
    /** 验证通过 */
    data object Valid : ValidationResult

    /** 验证失败，携带错误列表 */
    data class Invalid(val errors: List<String>) : ValidationResult
}
