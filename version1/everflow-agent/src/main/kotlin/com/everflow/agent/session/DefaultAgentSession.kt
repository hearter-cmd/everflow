package com.everflow.agent.session

import com.everflow.agent.api.Agent
import com.everflow.agent.api.AgentSession
import com.everflow.agent.executor.AgentExecutor
import com.everflow.agent.model.*
import com.everflow.core.model.Message
import com.everflow.core.model.TokenUsage
import com.everflow.core.util.IdGenerator
import com.everflow.task.cancel.CancellationToken
import com.everflow.task.cancel.CancellationReason
import kotlinx.coroutines.CompletableDeferred
import org.slf4j.LoggerFactory

/**
 * AgentSession 默认实现
 *
 * 会话是 Agent 执行的运行时容器，持有对话历史和状态。
 * 线程安全：使用 @Volatile 和 synchronized 保护共享可变状态。
 *
 * Requirements: 14.4
 */
class DefaultAgentSession(
    override val sessionId: String = IdGenerator.sessionId(),
    private val agent: Agent,
    private val executor: AgentExecutor,
    private val context: AgentContext,
    private val options: SessionOptions = SessionOptions(),
    private val cancellationToken: CancellationToken = CancellationToken.create(),
) : AgentSession {

    private val logger = LoggerFactory.getLogger(DefaultAgentSession::class.java)
    private val history = mutableListOf<Message>()
    private val completion = CompletableDeferred<SessionResult>()
    private val startTime = System.currentTimeMillis()

    @Volatile
    private var totalUsage = TokenUsage.ZERO

    @Volatile
    override var state: SessionState = SessionState.CREATED
        private set

    override suspend fun send(message: String): AgentResult {
        if (state == SessionState.CREATED) {
            state = SessionState.RUNNING
        }

        if (state != SessionState.RUNNING && state != SessionState.WAITING) {
            return AgentResult.Error(
                message = "Session is in state $state, cannot send messages",
                code = "INVALID_SESSION_STATE",
            )
        }

        synchronized(history) {
            history.add(Message.user(message))
        }

        return try {
            val result = executor.execute(agent, message, context, cancellationToken)

            when (result) {
                is AgentResult.Success -> {
                    synchronized(history) {
                        history.add(Message.assistant(result.content))
                    }
                    totalUsage += result.usage
                }
                is AgentResult.Error -> {
                    // 记录错误但不改变会话状态
                }
            }

            result
        } catch (e: Exception) {
            state = SessionState.FAILED
            val errorResult = AgentResult.Error(
                message = e.message ?: "Unknown error",
                cause = e,
            )
            completeSession(SessionState.FAILED, error = e.message)
            errorResult
        }
    }

    override fun getHistory(): List<Message> = synchronized(history) { history.toList() }

    override fun cancel() {
        if (state == SessionState.COMPLETED || state == SessionState.CANCELLED) return
        state = SessionState.CANCELLED
        cancellationToken.cancel(CancellationReason.UserRequested)
        completeSession(SessionState.CANCELLED)
    }

    override suspend fun await(): SessionResult = completion.await()

    /**
     * 完成会话，设置最终状态和结果。
     * 内部使用，由 send 或 cancel 触发。
     */
    internal fun completeSession(
        finalState: SessionState = SessionState.COMPLETED,
        output: String? = null,
        learnings: List<String> = emptyList(),
        error: String? = null,
    ) {
        state = finalState
        val result = SessionResult(
            sessionId = sessionId,
            state = finalState,
            output = output,
            learnings = learnings,
            duration = System.currentTimeMillis() - startTime,
            tokenUsage = totalUsage,
            error = error,
        )
        completion.complete(result)
    }
}
