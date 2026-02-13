package com.everflow.skill.registry

import com.everflow.skill.model.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.checkAll

class DefaultSkillRegistryTest : FunSpec({

    fun skill(name: String, source: SkillSource = SkillSource.BUNDLED) =
        Skill(name = name, description = "desc", source = source)

    test("注册技能后可获取") {
        val registry = DefaultSkillRegistry()
        val s = skill("test")
        registry.register(s)
        registry.get("test") shouldBe s
    }

    test("获取不存在的技能返回 null") {
        val registry = DefaultSkillRegistry()
        registry.get("nonexistent").shouldBeNull()
    }

    test("高优先级覆盖低优先级") {
        val registry = DefaultSkillRegistry()
        val bundled = skill("test", SkillSource.BUNDLED)
        val workspace = skill("test", SkillSource.WORKSPACE)
        registry.register(bundled)
        registry.register(workspace)
        registry.get("test")!!.source shouldBe SkillSource.WORKSPACE
    }

    test("低优先级不覆盖高优先级") {
        val registry = DefaultSkillRegistry()
        val workspace = skill("test", SkillSource.WORKSPACE)
        val bundled = skill("test", SkillSource.BUNDLED)
        registry.register(workspace)
        registry.register(bundled)
        registry.get("test")!!.source shouldBe SkillSource.WORKSPACE
    }

    test("同优先级覆盖") {
        val registry = DefaultSkillRegistry()
        val s1 = Skill(name = "test", description = "first", source = SkillSource.MANAGED)
        val s2 = Skill(name = "test", description = "second", source = SkillSource.MANAGED)
        registry.register(s1)
        registry.register(s2)
        registry.get("test")!!.description shouldBe "second"
    }

    test("注销技能后不可获取") {
        val registry = DefaultSkillRegistry()
        registry.register(skill("test"))
        registry.unregister("test")
        registry.get("test").shouldBeNull()
    }

    test("findByTrigger — KEYWORD 匹配") {
        val registry = DefaultSkillRegistry()
        registry.register(Skill(
            name = "spring",
            description = "Spring",
            triggers = listOf(SkillTriggerConfig(TriggerType.KEYWORD, "spring")),
        ))
        registry.register(Skill(
            name = "react",
            description = "React",
            triggers = listOf(SkillTriggerConfig(TriggerType.KEYWORD, "react")),
        ))
        registry.findByTrigger("I use spring boot") shouldHaveSize 1
        registry.findByTrigger("I use react") shouldHaveSize 1
        registry.findByTrigger("I use python") shouldHaveSize 0
    }

    test("findByTrigger — ALWAYS 匹配") {
        val registry = DefaultSkillRegistry()
        registry.register(Skill(
            name = "always-on",
            description = "Always",
            triggers = listOf(SkillTriggerConfig(TriggerType.ALWAYS)),
        ))
        registry.findByTrigger("anything") shouldHaveSize 1
    }

    test("findByTrigger — MANUAL 不匹配") {
        val registry = DefaultSkillRegistry()
        registry.register(Skill(
            name = "manual",
            description = "Manual",
            triggers = listOf(SkillTriggerConfig(TriggerType.MANUAL)),
        ))
        registry.findByTrigger("anything") shouldHaveSize 0
    }

    // Feature: everflow-phase1-completion, Property 25: DefaultSkillRegistry 优先级覆盖规则
    // **Validates: Requirements 3.6, 3.7**
    test("Property 25: DefaultSkillRegistry 优先级覆盖规则") {
        val sourceArb = Arb.element(SkillSource.entries)
        checkAll(100, sourceArb, sourceArb) { source1, source2 ->
            val registry = DefaultSkillRegistry()
            val s1 = Skill(name = "test", description = "first", source = source1)
            val s2 = Skill(name = "test", description = "second", source = source2)
            registry.register(s1)
            registry.register(s2)
            val result = registry.get("test")!!
            if (source2.priority >= source1.priority) {
                result.description shouldBe "second"
            } else {
                result.description shouldBe "first"
            }
        }
    }
})
