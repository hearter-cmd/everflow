package com.everflow.task.cancel

/**
 * 取消原因 — 密封接口
 *
 * 定义任务取消的所有可能原因，支持预定义原因和自定义原因。
 */
sealed interface CancellationReason {
    /** 用户主动请求取消 */
    data object UserRequested : CancellationReason

    /** 超时取消 */
    data object Timeout : CancellationReason

    /** 父令牌取消导致的级联取消 */
    data object ParentCancelled : CancellationReason

    /** 系统关闭 */
    data object SystemShutdown : CancellationReason

    /** 资源耗尽 */
    data object ResourceExhausted : CancellationReason

    /** 错误导致的取消 */
    data class Error(val message: String) : CancellationReason

    /** 自定义取消原因 */
    data class Custom(val message: String) : CancellationReason
}
