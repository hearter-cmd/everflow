package com.everflow.agent.delegate

import com.everflow.agent.api.AgentFactory
import com.everflow.agent.api.SessionManager
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.model.SessionState
import com.everflow.core.util.IdGenerator
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.slf4j.LoggerFactory

/**
 * 委托服务默认实现
 *
 * 允许一个 Agent 将子任务分配给另一个 Agent。
 * 委托前校验 fromAgent 的 delegateTargets 是否包含目标 Agent。
 *
 * Requirements: 16.3, 16.4, 16.5
 */
class DefaultDelegationService(
    private val agentFactory: AgentFactory,
    private val sessionManager: SessionManager,
) : DelegationService {

    private val logger = LoggerFactory.getLogger(DefaultDelegationService::class.java)

    override suspend fun delegate(fromAgent: String, task: DelegateTask): DelegateResult {
        val taskId = IdGenerator.taskId()
        val startTime = System.currentTimeMillis()

        // 校验委托权限
        val fromSpec = agentFactory.getSpec(fromAgent)
        if (fromSpec == null || !fromSpec.delegateTargets.contains(task.targetAgent)) {
            logger.warn("Agent '{}' 无权委托给 '{}'", fromAgent, task.targetAgent)
            return DelegateResult(
                taskId = taskId,
                sessionId = "",
                status = DelegateStatus.FAILED,
                error = "Agent '$fromAgent' is not allowed to delegate to '${task.targetAgent}'",
                duration = System.currentTimeMillis() - startTime,
            )
        }

        return try {
            val context = AgentContext(
                sessionId = IdGenerator.sessionId(),
                parentSessionId = null,
                variables = if (task.context != null) mapOf("delegateContext" to task.context) else emptyMap(),
            )

            val session = sessionManager.create(
                agentName = task.targetAgent,
                task = task.prompt,
                context = context,
            )

            val result = if (task.timeout != null) {
                sessionManager.await(session.sessionId, task.timeout)
            } else {
                session.await()
            }

            val duration = System.currentTimeMillis() - startTime
            val status = when (result.state) {
                SessionState.COMPLETED -> DelegateStatus.COMPLETED
                SessionState.FAILED -> DelegateStatus.FAILED
                SessionState.TIMEOUT -> DelegateStatus.TIMEOUT
                SessionState.CANCELLED -> DelegateStatus.CANCELLED
                else -> DelegateStatus.FAILED
            }

            DelegateResult(
                taskId = taskId,
                sessionId = session.sessionId,
                status = status,
                output = result.output,
                learnings = result.learnings,
                duration = duration,
                error = result.error,
            )
        } catch (e: Exception) {
            logger.error("委托执行失败: fromAgent={}, target={}", fromAgent, task.targetAgent, e)
            DelegateResult(
                taskId = taskId,
                sessionId = "",
                status = DelegateStatus.FAILED,
                error = e.message ?: "Unknown delegation error",
                duration = System.currentTimeMillis() - startTime,
            )
        }
    }

    override suspend fun delegateAll(
        fromAgent: String,
        tasks: List<DelegateTask>,
    ): List<DelegateResult> = coroutineScope {
        tasks.map { task ->
            async { delegate(fromAgent, task) }
        }.awaitAll()
    }
}
