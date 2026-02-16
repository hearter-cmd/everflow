@file:OptIn(io.kotest.common.ExperimentalKotest::class)

package com.everflow.agent.api

// Feature: everflow-phase2-advanced, Property 20: ToolPolicy 过滤正确性
// **Validates: Requirements 15.2, 15.3, 15.4**

import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.core.hook.HookManager
import com.everflow.llm.api.LlmProvider
import com.everflow.memory.api.MemoryStore
import com.everflow.tools.api.Tool
import com.everflow.tools.api.ToolRegistry
import com.everflow.tools.model.ToolPolicy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.set
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.mockk.every
import io.mockk.mockk

class ToolPolicyPropertyTest : FunSpec({

    // ===== 辅助函数 =====

    fun createMockTool(name: String): Tool {
        val tool = mockk<Tool>()
        every { tool.name } returns name
        return tool
    }

    fun createFactory(tools: List<Tool>): EnhancedAgentFactory {
        val llmProvider = mockk<LlmProvider>()
        val toolRegistry = mockk<ToolRegistry>()
        val memoryStore = mockk<MemoryStore>()
        val hookManager = HookManager()

        every { toolRegistry.list() } returns tools

        return EnhancedAgentFactory(
            llmProvider = llmProvider,
            toolRegistry = toolRegistry,
            memoryStore = memoryStore,
            hookManager = hookManager,
        )
    }

    fun createSpec(toolPolicy: ToolPolicy) = AgentSpec(
        name = "test-agent",
        displayName = "Test Agent",
        role = AgentRole.EXECUTOR,
        model = "gpt-4",
        systemPrompt = "You are a test agent.",
        toolPolicy = toolPolicy,
    )

    // 生成器：随机工具名集合（注册表中的全部工具）
    val toolNameSetArb: Arb<Set<String>> = Arb.set(
        gen = Arb.string(minSize = 1, maxSize = 10),
        range = 1..20,
    )

    // 生成器：随机 ToolPolicy，allowedTools 和 deniedTools 是全部工具名的随机子集
    data class TestInput(
        val allToolNames: Set<String>,
        val allowedTools: Set<String>,
        val deniedTools: Set<String>,
    )

    val testInputArb: Arb<TestInput> = arbitrary {
        val allNames = toolNameSetArb.bind()
        val namesList = allNames.toList()
        // allowedTools: random subset (can be empty)
        val allowedSize = (0..namesList.size).random()
        val allowed = namesList.shuffled().take(allowedSize).toSet()
        // deniedTools: random subset (can be empty)
        val deniedSize = (0..namesList.size).random()
        val denied = namesList.shuffled().take(deniedSize).toSet()
        TestInput(allNames, allowed, denied)
    }

    // ===== Property 20: ToolPolicy 过滤正确性 =====

    test("Property 20: ToolPolicy 过滤正确性 — 过滤结果等于 (allowedTools ∩ 全部工具) - deniedTools") {
        checkAll(PropTestConfig(iterations = 200), testInputArb) { input ->
            val tools = input.allToolNames.map { createMockTool(it) }
            val factory = createFactory(tools)
            val policy = ToolPolicy(
                allowedTools = input.allowedTools,
                deniedTools = input.deniedTools,
            )
            val spec = createSpec(policy)

            val filtered = factory.filterTools(spec)
            val filteredNames = filtered.map { it.name }.toSet()

            // 计算期望结果
            val expected = if (input.allowedTools.isEmpty()) {
                // allowedTools 为空 → 全部工具 - deniedTools
                input.allToolNames - input.deniedTools
            } else {
                // allowedTools 非空 → (allowedTools ∩ 全部工具) - deniedTools
                (input.allowedTools intersect input.allToolNames) - input.deniedTools
            }

            filteredNames shouldContainExactlyInAnyOrder expected
        }
    }
})
