package com.everflow.agent.api

import com.everflow.agent.config.AgentConfig
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.exception.NotFoundException
import com.everflow.core.hook.HookManager
import com.everflow.llm.api.LlmProvider
import com.everflow.memory.api.MemoryStore
import com.everflow.tools.api.Tool
import com.everflow.tools.api.ToolRegistry
import java.util.concurrent.ConcurrentHashMap

/**
 * 增强版 AgentFactory
 *
 * 创建 Agent 时注入 LlmProvider、ToolRegistry、MemoryStore 和 HookManager 依赖，
 * 并根据 ToolPolicy 过滤可用工具集。
 *
 * ToolPolicy 过滤逻辑：
 * 1. 若 allowedTools 非空，仅保留 allowedTools 中的工具
 * 2. 若 deniedTools 非空，排除 deniedTools 中的工具
 * 3. 同时存在时，先应用 allowedTools 再排除 deniedTools
 */
class EnhancedAgentFactory(
    private val llmProvider: LlmProvider,
    private val toolRegistry: ToolRegistry,
    private val memoryStore: MemoryStore,
    private val hookManager: HookManager,
    private val config: AgentConfig = AgentConfig(),
) : AgentFactory {

    private val specs = ConcurrentHashMap<String, AgentSpec>()

    override fun create(spec: AgentSpec): Agent {
        val filteredTools = filterTools(spec)
        return InjectedAgent(spec, llmProvider, filteredTools, memoryStore, hookManager)
    }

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
     * 根据 ToolPolicy 过滤工具集
     *
     * 先应用 allowedTools 白名单，再排除 deniedTools 黑名单。
     */
    internal fun filterTools(spec: AgentSpec): List<Tool> {
        val policy = spec.toolPolicy
        var tools = toolRegistry.list()
        if (policy.allowedTools.isNotEmpty()) {
            tools = tools.filter { it.name in policy.allowedTools }
        }
        if (policy.deniedTools.isNotEmpty()) {
            tools = tools.filter { it.name !in policy.deniedTools }
        }
        return tools
    }

    /**
     * 注入依赖的 Agent 实现
     *
     * 持有 LlmProvider、过滤后的工具列表、MemoryStore 和 HookManager。
     * 实际执行由 AgentLoop/AgentExecutor 驱动。
     */
    private class InjectedAgent(
        override val spec: AgentSpec,
        val llmProvider: LlmProvider,
        val tools: List<Tool>,
        val memoryStore: MemoryStore,
        val hookManager: HookManager,
    ) : Agent {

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
