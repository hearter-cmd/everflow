package com.everflow.skill.builtin

import com.everflow.skill.model.SkillSource
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank

// Feature: everflow-phase1-completion, Property 40: BuiltinSkills 不变量
// **Validates: Requirements 17.1, 17.2, 17.3, 17.4**
class BuiltinSkillsTest : FunSpec({

    val allSkills = BuiltinSkills.all()

    test("Property 40: BuiltinSkills 不变量 — all() 返回 6 个预定义技能") {
        allSkills shouldHaveSize 6
    }

    test("Property 40: BuiltinSkills 不变量 — 包含所有预期技能名称") {
        val expectedNames = setOf(
            "git-master", "code-review", "frontend-design",
            "spring-boot", "doc-writing", "test-expert",
        )
        allSkills.map { it.name }.toSet() shouldBe expectedNames
    }

    test("Property 40: BuiltinSkills 不变量 — 所有技能名称唯一") {
        val names = allSkills.map { it.name }
        names.toSet() shouldHaveSize names.size
    }

    test("Property 40: BuiltinSkills 不变量 — 每个技能 name 非空") {
        allSkills.forEach { skill ->
            skill.name.shouldNotBeBlank()
        }
    }

    test("Property 40: BuiltinSkills 不变量 — 每个技能 description 非空") {
        allSkills.forEach { skill ->
            skill.description.shouldNotBeBlank()
        }
    }

    test("Property 40: BuiltinSkills 不变量 — 每个技能 source 为 BUNDLED") {
        allSkills.forEach { skill ->
            skill.source shouldBe SkillSource.BUNDLED
        }
    }

    test("Property 40: BuiltinSkills 不变量 — 每个技能 triggers 非空") {
        allSkills.forEach { skill ->
            skill.triggers.size shouldBe skill.triggers.size // non-empty check
            assert(skill.triggers.isNotEmpty()) { "Skill '${skill.name}' should have non-empty triggers" }
        }
    }
})
