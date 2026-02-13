package com.everflow.agent.api

import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState

/**
 * Agent 核心接口 — 端口
 *
 * Agent 是系统的核心执行单元。每个 Agent 绑定一个 AgentSpec，拥有独立的状态。
 */
interface Agent {
    val spec: AgentSpec
    val state: AgentState

    /** 同步执行任务 */
    suspend fun execute(task: String, context: AgentContext): AgentResult

    /** 取消当前执行 */
    fun cancel()
}
