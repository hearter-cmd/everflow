package com.everflow.agent.api

import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.model.SessionOptions
import com.everflow.agent.model.SessionResult

/**
 * 会话管理器接口 — 端口
 *
 * 管理所有 Agent 会话的创建、执行、等待和关闭。
 */
interface SessionManager {
    suspend fun create(
        agentName: String,
        task: String,
        context: AgentContext? = null,
        options: SessionOptions? = null,
    ): AgentSession

    suspend fun spawn(
        agentName: String,
        task: String,
        context: AgentContext? = null,
        callback: ((SessionResult) -> Unit)? = null,
    ): String

    suspend fun get(sessionId: String): AgentSession?
    fun listActive(): List<AgentSession>
    suspend fun send(sessionId: String, message: String): AgentResult
    suspend fun await(sessionId: String, timeout: Long? = null): SessionResult
    suspend fun close(sessionId: String)
    suspend fun closeAll()
}
