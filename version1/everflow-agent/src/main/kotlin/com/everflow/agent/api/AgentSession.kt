package com.everflow.agent.api

import com.everflow.agent.model.AgentResult
import com.everflow.agent.model.SessionResult
import com.everflow.agent.model.SessionState
import com.everflow.core.model.Message

/**
 * Agent 会话接口
 *
 * 会话是 Agent 执行的运行时容器，持有对话历史和状态。
 */
interface AgentSession {
    val sessionId: String
    val state: SessionState

    suspend fun send(message: String): AgentResult
    fun getHistory(): List<Message>
    fun cancel()
    suspend fun await(): SessionResult
}
