package com.everflow.skill.model

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

class SkillModelsTest : FunSpec({

    test("Skill — 有效参数构造成功") {
        val skill = Skill(name = "code-review", description = "代码审查")
        skill.name shouldBe "code-review"
        skill.description shouldBe "代码审查"
        skill.source shouldBe SkillSource.BUNDLED
        skill.enabled shouldBe true
    }

    test("Skill — 空 name 抛出异常") {
        shouldThrow<IllegalArgumentException> {
            Skill(name = "  ", description = "desc")
        }.message shouldContain "Skill name must not be blank"
    }

    test("SkillSource — 优先级正确") {
        SkillSource.BUNDLED.priority shouldBe 0
        SkillSource.MANAGED.priority shouldBe 10
        SkillSource.WORKSPACE.priority shouldBe 20
    }

    test("SkillSource — WORKSPACE 优先级最高") {
        val sources = SkillSource.entries.sortedBy { it.priority }
        sources.last() shouldBe SkillSource.WORKSPACE
    }

    test("SkillTriggerConfig — 构造正确") {
        val trigger = SkillTriggerConfig(type = TriggerType.KEYWORD, pattern = "spring")
        trigger.type shouldBe TriggerType.KEYWORD
        trigger.pattern shouldBe "spring"
    }

    test("McpServerRef — 默认值正确") {
        val ref = McpServerRef(name = "server", command = "uvx")
        ref.args shouldBe emptyList()
        ref.env shouldBe emptyMap()
    }

    // Feature: everflow-phase1-llm-tools, Property 3: 值对象 init 校验 — Skill name
    test("Property 3: 值对象 init 校验 — Skill name") {
        // 空白 name 抛异常
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankName ->
            shouldThrow<IllegalArgumentException> {
                Skill(name = blankName, description = "desc")
            }
        }

        // 有效 name 成功
        val nonBlankStrings = arbitrary { rs ->
            val s = Arb.string(1..30).bind()
            if (s.isBlank()) "skill-${rs.random.nextInt()}" else s
        }
        checkAll(100, nonBlankStrings) { validName ->
            shouldNotThrowAny {
                Skill(name = validName, description = "desc")
            }
        }
    }
})
