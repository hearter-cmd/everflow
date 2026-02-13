package com.everflow.agent.builtin

import com.everflow.agent.spec.AgentRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.property.checkAll
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element

class BuiltinAgentsTest : FunSpec({

    // ===== 单元测试 =====

    test("getAll — 返回恰好 6 个 Agent 规格") {
        val all = BuiltinAgents.getAll()
        all shouldHaveSize 6
    }

    test("getAll — 包含所有预期的 Agent 名称") {
        val names = BuiltinAgents.getAll().map { it.name }.toSet()
        names shouldBe setOf("sisyphus", "oracle", "developer", "researcher", "tester", "reporter")
    }

    test("sisyphus — COORDINATOR 角色，可委托给其他 5 个 Agent") {
        val spec = BuiltinAgents.sisyphus
        spec.name shouldBe "sisyphus"
        spec.displayName shouldBe "Sisyphus"
        spec.role shouldBe AgentRole.COORDINATOR
        spec.delegateTargets shouldBe setOf("oracle", "developer", "researcher", "tester", "reporter")
    }

    test("oracle — ADVISOR 角色") {
        val spec = BuiltinAgents.oracle
        spec.name shouldBe "oracle"
        spec.displayName shouldBe "Oracle"
        spec.role shouldBe AgentRole.ADVISOR
    }

    test("developer — EXECUTOR 角色") {
        val spec = BuiltinAgents.developer
        spec.name shouldBe "developer"
        spec.role shouldBe AgentRole.EXECUTOR
    }

    test("researcher — EXECUTOR 角色") {
        val spec = BuiltinAgents.researcher
        spec.name shouldBe "researcher"
        spec.role shouldBe AgentRole.EXECUTOR
    }

    test("tester — EXECUTOR 角色") {
        val spec = BuiltinAgents.tester
        spec.name shouldBe "tester"
        spec.role shouldBe AgentRole.EXECUTOR
    }

    test("reporter — EXECUTOR 角色") {
        val spec = BuiltinAgents.reporter
        spec.name shouldBe "reporter"
        spec.role shouldBe AgentRole.EXECUTOR
    }

    test("getByName — 已知名称返回对应规格") {
        BuiltinAgents.getByName("sisyphus") shouldBe BuiltinAgents.sisyphus
        BuiltinAgents.getByName("oracle") shouldBe BuiltinAgents.oracle
        BuiltinAgents.getByName("developer") shouldBe BuiltinAgents.developer
        BuiltinAgents.getByName("researcher") shouldBe BuiltinAgents.researcher
        BuiltinAgents.getByName("tester") shouldBe BuiltinAgents.tester
        BuiltinAgents.getByName("reporter") shouldBe BuiltinAgents.reporter
    }

    test("getByName — 未知名称返回 null") {
        BuiltinAgents.getByName("unknown") shouldBe null
        BuiltinAgents.getByName("") shouldBe null
        BuiltinAgents.getByName("Sisyphus") shouldBe null // 大小写敏感
    }

    // ===== Property 18: BuiltinAgents 完整性 =====
    // **Validates: Requirements 17.1, 17.2**

    test("Property 18: getAll 返回恰好 6 个规格，每个字段非空") {
        val all = BuiltinAgents.getAll()
        all shouldHaveSize 6

        checkAll(100, Arb.element(all)) { spec ->
            spec.name.shouldNotBeBlank()
            spec.displayName.shouldNotBeBlank()
            spec.systemPrompt.shouldNotBeBlank()
            spec.role shouldNotBe null
            AgentRole.entries.contains(spec.role) shouldBe true
            spec.toolPolicy shouldNotBe null
            spec.model.shouldNotBeBlank()
        }
    }

    test("Property 18: getAll 中每个规格可通过 getByName 检索") {
        val all = BuiltinAgents.getAll()
        checkAll(100, Arb.element(all)) { spec ->
            BuiltinAgents.getByName(spec.name) shouldBe spec
        }
    }

    test("Property 18: 角色分布正确 — 1 COORDINATOR, 1 ADVISOR, 4 EXECUTOR") {
        val all = BuiltinAgents.getAll()
        val byRole = all.groupBy { it.role }
        byRole[AgentRole.COORDINATOR]!! shouldHaveSize 1
        byRole[AgentRole.ADVISOR]!! shouldHaveSize 1
        byRole[AgentRole.EXECUTOR]!! shouldHaveSize 4
    }
})
