package com.everflow.agent.api

import com.everflow.agent.config.AgentConfig
import com.everflow.agent.model.AgentContext
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.exception.NotFoundException
import com.everflow.core.hook.HookManager
import com.everflow.llm.api.LlmProvider
import com.everflow.memory.api.MemoryStore
import com.everflow.tools.api.Tool
import com.everflow.tools.api.ToolRegistry
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolPolicy
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk

class EnhancedAgentFactoryTest : FunSpec({

    // ===== 辅助函数 =====

    fun createTool(name: String): Tool {
        val tool = mockk<Tool>()
        every { tool.name } returns name
        return tool
    }

    fun createSpec(
        name: String = "test-agent",
        toolPolicy: ToolPolicy = ToolPolicy(),
    ) = AgentSpec(
        name = name,
        displayName = "Test Agent",
        role = AgentRole.EXECUTOR,
        model = "gpt-4",
        systemPrompt = "You are a test agent.",
        toolPolicy = toolPolicy,
    )

    fun createFactory(tools: List<Tool> = emptyList()): EnhancedAgentFactory {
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

    // ===== Req 15.1: 依赖注入 =====

    test("create — 注入 LlmProvider、ToolRegistry、MemoryStore 和 HookManager 依赖") {
        val factory = createFactory()
        val spec = createSpec()
        val agent = factory.create(spec)

        agent.spec shouldBe spec
        agent.state shouldBe AgentState.IDLE
    }

    test("create — 返回的 Agent 可正常执行和取消") {
        val factory = createFactory()
        val agent = factory.create(createSpec())

        agent.state shouldBe AgentState.IDLE
        agent.cancel()
        agent.state shouldBe AgentState.CANCELLED
    }

    // ===== Req 15.2: allowedTools 过滤 =====

    test("filterTools — allowedTools 非空时仅保留白名单中的工具") {
        val tools = listOf(createTool("read"), createTool("write"), createTool("delete"))
        val factory = createFactory(tools)
        val spec = createSpec(toolPolicy = ToolPolicy(allowedTools = setOf("read", "write")))

        val filtered = factory.filterTools(spec)

        filtered.map { it.name } shouldContainExactlyInAnyOrder listOf("read", "write")
    }

    test("filterTools — allowedTools 为空时保留所有工具") {
        val tools = listOf(createTool("read"), createTool("write"))
        val factory = createFactory(tools)
        val spec = createSpec(toolPolicy = ToolPolicy(allowedTools = emptySet()))

        val filtered = factory.filterTools(spec)

        filtered shouldHaveSize 2
    }

    test("filterTools — allowedTools 包含不存在的工具名时忽略") {
        val tools = listOf(createTool("read"))
        val factory = createFactory(tools)
        val spec = createSpec(toolPolicy = ToolPolicy(allowedTools = setOf("read", "nonexistent")))

        val filtered = factory.filterTools(spec)

        filtered.map { it.name } shouldContainExactlyInAnyOrder listOf("read")
    }

    // ===== Req 15.3: deniedTools 过滤 =====

    test("filterTools — deniedTools 非空时排除黑名单中的工具") {
        val tools = listOf(createTool("read"), createTool("write"), createTool("delete"))
        val factory = createFactory(tools)
        val spec = createSpec(toolPolicy = ToolPolicy(deniedTools = setOf("delete")))

        val filtered = factory.filterTools(spec)

        filtered.map { it.name } shouldContainExactlyInAnyOrder listOf("read", "write")
    }

    test("filterTools — deniedTools 为空时不排除任何工具") {
        val tools = listOf(createTool("read"), createTool("write"))
        val factory = createFactory(tools)
        val spec = createSpec(toolPolicy = ToolPolicy(deniedTools = emptySet()))

        val filtered = factory.filterTools(spec)

        filtered shouldHaveSize 2
    }

    // ===== Req 15.4: allowedTools + deniedTools 组合 =====

    test("filterTools — 同时包含 allowedTools 和 deniedTools 时先白名单再黑名单") {
        val tools = listOf(createTool("read"), createTool("write"), createTool("delete"), createTool("exec"))
        val factory = createFactory(tools)
        val spec = createSpec(
            toolPolicy = ToolPolicy(
                allowedTools = setOf("read", "write", "delete"),
                deniedTools = setOf("delete"),
            ),
        )

        val filtered = factory.filterTools(spec)

        filtered.map { it.name } shouldContainExactlyInAnyOrder listOf("read", "write")
    }

    test("filterTools — allowedTools 和 deniedTools 完全重叠时结果为空") {
        val tools = listOf(createTool("read"), createTool("write"))
        val factory = createFactory(tools)
        val spec = createSpec(
            toolPolicy = ToolPolicy(
                allowedTools = setOf("read"),
                deniedTools = setOf("read"),
            ),
        )

        val filtered = factory.filterTools(spec)

        filtered.shouldBeEmpty()
    }

    test("filterTools — 无策略时返回所有工具") {
        val tools = listOf(createTool("read"), createTool("write"), createTool("delete"))
        val factory = createFactory(tools)
        val spec = createSpec(toolPolicy = ToolPolicy())

        val filtered = factory.filterTools(spec)

        filtered shouldHaveSize 3
    }

    // ===== AgentFactory 接口方法 =====

    test("register 和 createByName — 注册后可按名称创建 Agent") {
        val factory = createFactory()
        val spec = createSpec(name = "my-agent")
        factory.register(spec)

        val agent = factory.createByName("my-agent")
        agent.spec shouldBe spec
    }

    test("createByName — 未注册名称抛出 NotFoundException") {
        val factory = createFactory()

        val ex = shouldThrow<NotFoundException> {
            factory.createByName("nonexistent")
        }
        ex.resourceType shouldBe "AgentSpec"
    }

    test("getSpec — 已注册返回 spec，未注册返回 null") {
        val factory = createFactory()
        val spec = createSpec(name = "registered")
        factory.register(spec)

        factory.getSpec("registered") shouldBe spec
        factory.getSpec("unknown") shouldBe null
    }

    test("listSpecs — 返回所有已注册的规格") {
        val factory = createFactory()
        factory.register(createSpec(name = "a"))
        factory.register(createSpec(name = "b"))

        factory.listSpecs() shouldHaveSize 2
    }
})
