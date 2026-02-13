package com.everflow.agent.delegate

/**
 * 委托服务接口 — 端口
 *
 * 允许一个 Agent 将子任务分配给另一个 Agent。
 */
interface DelegationService {
    /** 单个委托 */
    suspend fun delegate(fromAgent: String, task: DelegateTask): DelegateResult

    /** 批量并行委托 */
    suspend fun delegateAll(fromAgent: String, tasks: List<DelegateTask>): List<DelegateResult>
}
