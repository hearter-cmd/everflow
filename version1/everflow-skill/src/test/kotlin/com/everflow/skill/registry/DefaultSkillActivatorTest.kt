package com.everflow.skill.registry

import com.everflow.core.exception.NotFoundException
import com.everflow.skill.model.ActivationReason
import com.everflow.skill.model.Skill
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

class DefaultSkillActivatorTest : FunSpec({

    test("激活技能 — 出现在活跃列表") {
        val registry = DefaultSkillRegistry()
        registry.register(Skill(name = "test", description = "desc"))
        val activator = DefaultSkillActivator(registry)

        val activation = activator.activate("test", ActivationReason.MANUAL)
        activation.skill.name shouldBe "test"
        activation.active shouldBe true
        activator.getActiveSkills() shouldHaveSize 1
    }

    test("停用技能 — 从活跃列表移除") {
        val registry = DefaultSkillRegistry()
        registry.register(Skill(name = "test", description = "desc"))
        val activator = DefaultSkillActivator(registry)

        activator.activate("test", ActivationReason.MANUAL)
        activator.deactivate("test")
        activator.getActiveSkills() shouldHaveSize 0
    }

    test("激活不存在的技能 — 抛出 NotFoundException") {
        val registry = DefaultSkillRegistry()
        val activator = DefaultSkillActivator(registry)

        shouldThrow<NotFoundException> {
            activator.activate("nonexistent", ActivationReason.MANUAL)
        }
    }

    test("多次激活同一技能 — 覆盖") {
        val registry = DefaultSkillRegistry()
        registry.register(Skill(name = "test", description = "desc"))
        val activator = DefaultSkillActivator(registry)

        activator.activate("test", ActivationReason.MANUAL)
        activator.activate("test", ActivationReason.TRIGGER_MATCH)
        activator.getActiveSkills() shouldHaveSize 1
        activator.getActiveSkills()[0].reason shouldBe ActivationReason.TRIGGER_MATCH
    }

    test("停用未激活的技能 — 无异常") {
        val registry = DefaultSkillRegistry()
        val activator = DefaultSkillActivator(registry)
        activator.deactivate("nonexistent") // 不抛异常
        activator.getActiveSkills() shouldHaveSize 0
    }

    // Feature: everflow-phase1-completion, Property 26: DefaultSkillActivator activate/deactivate round-trip
    // **Validates: Requirements 3.8, 3.9, 3.10**
    test("Property 26: DefaultSkillActivator activate/deactivate round-trip") {
        val nameArb = arbitrary { rs ->
            val s = Arb.string(1..20).bind()
            if (s.isBlank()) "skill-${rs.random.nextInt(1000)}" else s
        }
        checkAll(100, nameArb) { name ->
            val registry = DefaultSkillRegistry()
            registry.register(Skill(name = name, description = "desc"))
            val activator = DefaultSkillActivator(registry)

            // 激活后出现
            activator.activate(name, ActivationReason.MANUAL)
            activator.getActiveSkills().any { it.skill.name == name } shouldBe true

            // 停用后消失
            activator.deactivate(name)
            activator.getActiveSkills().any { it.skill.name == name } shouldBe false
        }
    }
})
