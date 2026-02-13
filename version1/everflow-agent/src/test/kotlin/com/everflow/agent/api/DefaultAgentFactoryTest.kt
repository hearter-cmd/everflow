package com.everflow.agent.api

import com.everflow.agent.builtin.BuiltinAgents
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.exception.NotFoundException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

class DefaultAgentFactoryTest : FunSpec({

    // ===== 单元测试 =====

    test("初始化 — 自动注册所有内置 Agent 规格") {
        val factory = DefaultAgentFactory()
        val specs = factory.listSpecs()
        val names = specs.map { it.name }.toSet()
        names shouldContainAll setOf("sisyphus", "oracle", "developer", "researcher", "tester", "reporter")
        specs.size shouldBe BuiltinAgents.getAll().size
    }

    test("create — 根据 spec 创建 Agent") {
        val factory = DefaultAgentFactory()
        val spec = AgentSpec(
            name = "custom-agent",
            displayName = "Custom",
            role = AgentRole.EXECUTOR,
            model = "gpt-4",
            systemPrompt = "You are a custom agent.",
        )
        val agent = factory.create(spec)
        agent.spec shouldBe spec
        agent.state shouldBe AgentState.IDLE
    }

    test("createByName — 已注册名称返回对应 Agent") {
        val factory = DefaultAgentFactory()
        val agent = factory.createByName("sisyphus")
        agent.spec shouldBe BuiltinAgents.sisyphus
        agent.state shouldBe AgentState.IDLE
    }

    test("createByName — 未注册名称抛出 NotFoundException") {
        val factory = DefaultAgentFactory()
        val ex = shouldThrow<NotFoundException> {
            factory.createByName("nonexistent-agent")
        }
        ex.resourceType shouldBe "AgentSpec"
        ex.resourceId shouldBe "nonexistent-agent"
    }

    test("register — 注册新规格后可通过 getSpec 检索") {
        val factory = DefaultAgentFactory()
        val spec = AgentSpec(
            name = "new-agent",
            displayName = "New Agent",
            role = AgentRole.SPECIALIST,
            model = "gpt-4",
            systemPrompt = "You are a new agent.",
        )
        factory.register(spec)
        factory.getSpec("new-agent") shouldBe spec
    }

    test("register — 覆盖已有同名规格") {
        val factory = DefaultAgentFactory()
        val original = factory.getSpec("sisyphus")
        original shouldNotBe null

        val updated = AgentSpec(
            name = "sisyphus",
            displayName = "Updated Sisyphus",
            role = AgentRole.COORDINATOR,
            model = "gpt-4o",
            systemPrompt = "Updated prompt.",
        )
        factory.register(updated)
        factory.getSpec("sisyphus") shouldBe updated
    }

    test("getSpec — 不存在的名称返回 null") {
        val factory = DefaultAgentFactory()
        factory.getSpec("unknown") shouldBe null
    }

    test("listSpecs — 包含注册的自定义规格") {
        val factory = DefaultAgentFactory()
        val initialSize = factory.listSpecs().size
        val spec = AgentSpec(
            name = "extra-agent",
            displayName = "Extra",
            role = AgentRole.ADVISOR,
            model = "gpt-4",
            systemPrompt = "Extra agent prompt.",
        )
        factory.register(spec)
        factory.listSpecs().size shouldBe initialSize + 1
    }

    test("create 返回的 Agent — cancel 后状态变为 CANCELLED") {
        val factory = DefaultAgentFactory()
        val agent = factory.createByName("developer")
        agent.state shouldBe AgentState.IDLE
        agent.cancel()
        agent.state shouldBe AgentState.CANCELLED
    }

    // ===== Property 16: AgentFactory 注册后可检索 =====
    // **Validates: Requirements 13.3**

    test("Property 16: 注册任意 AgentSpec 后，getSpec 返回相同规格") {
        val factory = DefaultAgentFactory()

        val arbSpec = arbitrary {
            val suffix = Arb.int(1..100_000).bind()
            AgentSpec(
                name = "agent-$suffix",
                displayName = "Agent $suffix",
                role = Arb.element(AgentRole.entries).bind(),
                model = "model-$suffix",
                systemPrompt = "Prompt for agent $suffix",
            )
        }

        checkAll(100, arbSpec) { spec ->
            factory.register(spec)
            factory.getSpec(spec.name) shouldBe spec
        }
    }

    // ===== Property 17: AgentFactory 获取不存在的规格返回 null =====
    // **Validates: Requirements 13.1**

    test("Property 17: 未注册的名称调用 getSpec 返回 null") {
        val factory = DefaultAgentFactory()
        val registeredNames = factory.listSpecs().map { it.name }.toSet()

        val arbUnregisteredName = arbitrary {
            val suffix = Arb.int(100_000..999_999).bind()
            "unregistered-$suffix"
        }

        checkAll(100, arbUnregisteredName) { name ->
            if (name !in registeredNames) {
                factory.getSpec(name) shouldBe null
            }
        }
    }
})
