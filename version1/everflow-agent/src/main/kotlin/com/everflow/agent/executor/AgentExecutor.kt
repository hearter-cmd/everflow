package com.everflow.agent.executor

import com.everflow.agent.api.Agent
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.task.cancel.CancellationToken

/**
 * Agent 执行引擎接口 — 端口
 */
interface AgentExecutor {
    suspend fun execute(
        agent: Agent,
        task: String,
        context: AgentContext,
        cancellationToken: CancellationToken,
    ): AgentResult
}
