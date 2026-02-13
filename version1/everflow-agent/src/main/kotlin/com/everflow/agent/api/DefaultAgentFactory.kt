package com.everflow.agent.api

import com.everflow.agent.builtin.BuiltinAgents
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.exception.NotFoundException
import java.util.concurrent.ConcurrentHashMap

/**
 * AgentFactory 默认实现
 *
 * 使用 ConcurrentHashMap 存储规格，线程安全。
 * 初始化时自动注册所有内置 Agent 规格。
 */
class DefaultAgentFactory : AgentFactory {

    private val specs = ConcurrentHashMap<String, AgentSpec>()

    init {
        BuiltinAgents.getAll().forEach { register(it) }
    }

    override fun create(spec: AgentSpec): Agent = DefaultAgent(spec)

    override fun createByName(name: String): Agent {
        val spec = specs[name]
            ?: throw NotFoundException(
                message = "Agent spec not found: $name",
                resourceType = "AgentSpec",
                resourceId = name,
            )
        return create(spec)
    }

    override fun register(spec: AgentSpec) {
        specs[spec.name] = spec
    }

    override fun getSpec(name: String): AgentSpec? = specs[name]

    override fun listSpecs(): List<AgentSpec> = specs.values.toList()

    /**
     * 简单 Agent 实现 — 工厂创建的 Agent 包装器
     *
     * 持有 spec 和 state，真正的执行由 AgentLoop/AgentExecutor 驱动。
     */
    private class DefaultAgent(override val spec: AgentSpec) : Agent {

        @Volatile
        override var state: AgentState = AgentState.IDLE
            private set

        override suspend fun execute(task: String, context: AgentContext): AgentResult {
            state = AgentState.EXECUTING
            return try {
                // 实际执行由 AgentLoop 驱动，此处返回占位结果
                AgentResult.Success(content = "")
            } catch (e: Exception) {
                state = AgentState.FAILED
                AgentResult.Error(message = e.message ?: "Unknown error")
            }
        }

        override fun cancel() {
            state = AgentState.CANCELLED
        }
    }
}
