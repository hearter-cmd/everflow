package com.everflow.agent.session

import com.everflow.agent.api.AgentFactory
import com.everflow.agent.api.AgentSession
import com.everflow.agent.api.SessionManager
import com.everflow.agent.event.SessionCompletedEvent
import com.everflow.agent.event.SessionCreatedEvent
import com.everflow.agent.event.SessionFailedEvent
import com.everflow.agent.event.SessionStartedEvent
import com.everflow.agent.executor.AgentExecutor
import com.everflow.agent.model.*
import com.everflow.core.event.EventBus
import com.everflow.core.util.IdGenerator
import com.everflow.task.cancel.CancellationToken
import com.everflow.task.cancel.CancellationReason
import kotlinx.coroutines.*
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * SessionManager 默认实现
 *
 * 管理所有 Agent 会话的创建、执行、等待和关闭。
 * 线程安全：使用 ConcurrentHashMap 存储会话。
 *
 * Requirements: 14.5, 14.6, 14.7, 16.1, 16.2, 16.3, 16.4
 */
class DefaultSessionManager(
    private val agentFactory: AgentFactory,
    private val executor: AgentExecutor,
    private val eventBus: EventBus? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob()),
) : SessionManager {

    private val logger = LoggerFactory.getLogger(DefaultSessionManager::class.java)
    private val sessions = ConcurrentHashMap<String, DefaultAgentSession>()

    override suspend fun create(
        agentName: String,
        task: String,
        context: AgentContext?,
        options: SessionOptions?,
    ): AgentSession {
        val agent = agentFactory.createByName(agentName)
        val sessionId = IdGenerator.sessionId()
        val ctx = context ?: AgentContext(sessionId = sessionId)
        val opts = options ?: SessionOptions()

        val session = DefaultAgentSession(
            sessionId = sessionId,
            agent = agent,
            executor = executor,
            context = ctx,
            options = opts,
        )

        sessions[sessionId] = session

        // Req 16.1: 发布会话创建事件
        publishEvent(SessionCreatedEvent(sessionId = sessionId, agentName = agentName))

        // 发送初始任务
        scope.launch {
            // Req 16.2: 发布会话开始执行事件
            publishEvent(SessionStartedEvent(sessionId = sessionId))
            try {
                val result = session.send(task)
                when (result) {
                    is AgentResult.Success -> {
                        session.completeSession(
                            finalState = SessionState.COMPLETED,
                            output = result.content,
                            learnings = result.learnings,
                        )
                        // Req 16.3: 发布会话成功完成事件
                        publishEvent(SessionCompletedEvent(sessionId = sessionId, result = result.content))
                    }
                    is AgentResult.Error -> {
                        session.completeSession(SessionState.FAILED, error = result.message)
                        // Req 16.4: 发布会话执行失败事件
                        publishEvent(SessionFailedEvent(sessionId = sessionId, error = result.message))
                    }
                }
            } catch (e: CancellationException) {
                session.completeSession(SessionState.CANCELLED)
            } catch (e: Exception) {
                session.completeSession(SessionState.FAILED, error = e.message)
                // Req 16.4: 发布会话执行失败事件
                publishEvent(SessionFailedEvent(sessionId = sessionId, error = e.message ?: "Unknown error"))
            }
        }

        return session
    }

    override suspend fun spawn(
        agentName: String,
        task: String,
        context: AgentContext?,
        callback: ((SessionResult) -> Unit)?,
    ): String {
        val session = create(agentName, task, context) as DefaultAgentSession

        if (callback != null) {
            scope.launch {
                val result = session.await()
                callback(result)
            }
        }

        return session.sessionId
    }

    override suspend fun get(sessionId: String): AgentSession? = sessions[sessionId]

    override fun listActive(): List<AgentSession> =
        sessions.values.filter {
            it.state == SessionState.CREATED ||
                it.state == SessionState.RUNNING ||
                it.state == SessionState.WAITING
        }

    override suspend fun send(sessionId: String, message: String): AgentResult {
        val session = sessions[sessionId]
            ?: return AgentResult.Error(message = "Session not found: $sessionId", code = "NOT_FOUND")
        return session.send(message)
    }

    override suspend fun await(sessionId: String, timeout: Long?): SessionResult {
        val session = sessions[sessionId]
            ?: return SessionResult(
                sessionId = sessionId,
                state = SessionState.FAILED,
                error = "Session not found: $sessionId",
            )

        return if (timeout != null) {
            try {
                withTimeout(timeout) { session.await() }
            } catch (e: TimeoutCancellationException) {
                session.cancel()
                SessionResult(
                    sessionId = sessionId,
                    state = SessionState.TIMEOUT,
                    error = "Session timed out after ${timeout}ms",
                )
            }
        } else {
            session.await()
        }
    }

    override suspend fun close(sessionId: String) {
        val session = sessions.remove(sessionId) ?: return
        if (session.state == SessionState.RUNNING || session.state == SessionState.WAITING) {
            session.cancel()
        }
    }

    override suspend fun closeAll() {
        val allSessions = sessions.keys.toList()
        allSessions.forEach { close(it) }
    }

    /**
     * 发布事件到 EventBus（如果已配置）。
     * eventBus 为 null 时静默跳过，保持向后兼容。
     */
    private suspend fun publishEvent(event: com.everflow.core.event.Event) {
        try {
            eventBus?.publish(event)
        } catch (e: Exception) {
            logger.warn("Failed to publish event {}: {}", event::class.simpleName, e.message)
        }
    }
}
