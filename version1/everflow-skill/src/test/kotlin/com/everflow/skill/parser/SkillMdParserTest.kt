package com.everflow.skill.parser

import com.everflow.skill.model.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.result.shouldBeFailure
import io.kotest.matchers.result.shouldBeSuccess
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

class SkillMdParserTest : FunSpec({

    test("有效 SKILL.md — 解析成功") {
        val content = """
            |---
            |name: code-review
            |description: "代码审查技能"
            |triggers:
            |  - type: KEYWORD
            |    pattern: "review"
            |enabled: true
            |---
            |# 代码审查指令
            |
            |请审查以下代码。
        """.trimMargin()

        val result = SkillMdParser.parse(content)
        result.shouldBeSuccess()
        val skill = result.getOrThrow()
        skill.name shouldBe "code-review"
        skill.description shouldBe "代码审查技能"
        skill.triggers.size shouldBe 1
        skill.triggers[0].type shouldBe TriggerType.KEYWORD
        skill.triggers[0].pattern shouldBe "review"
        skill.instructions shouldBe "# 代码审查指令\n\n请审查以下代码。"
    }

    test("无 frontmatter 分隔符 — 解析失败") {
        val content = "name: test\n# Instructions"
        val result = SkillMdParser.parse(content)
        result.shouldBeFailure()
    }

    test("缺少关闭分隔符 — 解析失败") {
        val content = "---\nname: test\n# Instructions"
        val result = SkillMdParser.parse(content)
        result.shouldBeFailure()
    }

    test("无效 YAML — 解析失败") {
        val content = "---\n: invalid yaml [[\n---\n# Body"
        val result = SkillMdParser.parse(content)
        result.shouldBeFailure()
    }

    test("空 body — 解析成功") {
        val content = "---\nname: minimal\n---\n"
        val result = SkillMdParser.parse(content)
        result.shouldBeSuccess()
        result.getOrThrow().name shouldBe "minimal"
        result.getOrThrow().instructions shouldBe ""
    }

    test("完整字段 — 解析成功") {
        val content = """
            |---
            |name: spring-boot
            |description: "Spring Boot 技能"
            |triggers:
            |  - type: GLOB
            |    pattern: "*.java"
            |  - type: KEYWORD
            |    pattern: "spring"
            |tools:
            |  - read_file
            |  - write_file
            |enabled: true
            |---
            |使用 Spring Boot 最佳实践。
        """.trimMargin()

        val result = SkillMdParser.parse(content)
        result.shouldBeSuccess()
        val skill = result.getOrThrow()
        skill.triggers.size shouldBe 2
        skill.tools shouldBe listOf("read_file", "write_file")
    }

    test("SkillMdPrinter — 格式化输出") {
        val skill = Skill(
            name = "test-skill",
            description = "测试技能",
            instructions = "# 指令内容",
            triggers = listOf(SkillTriggerConfig(TriggerType.KEYWORD, "test")),
        )
        val output = SkillMdPrinter.print(skill)
        output.contains("---") shouldBe true
        output.contains("name: \"test-skill\"") shouldBe true
        output.contains("# 指令内容") shouldBe true
    }

    // Feature: everflow-phase1-completion, Property 24: SkillMdParser/Printer round-trip
    // **Validates: Requirements 3.3, 3.4, 3.5**
    test("Property 24: SkillMdParser/Printer round-trip") {
        val safeStringArb = arbitrary { rs ->
            val chars = ('a'..'z') + ('A'..'Z') + ('0'..'9') + listOf('-', '_')
            val len = Arb.int(1..15).bind()
            (1..len).map { chars[rs.random.nextInt(chars.size)] }.joinToString("")
        }

        val triggerArb = arbitrary {
            val type = Arb.element(listOf(TriggerType.KEYWORD, TriggerType.GLOB, TriggerType.ALWAYS, TriggerType.MANUAL)).bind()
            val pattern = if (type == TriggerType.ALWAYS || type == TriggerType.MANUAL) null else safeStringArb.bind()
            SkillTriggerConfig(type = type, pattern = pattern)
        }

        val triggerListArb = arbitrary {
            val size = Arb.int(0..3).bind()
            (0 until size).map { triggerArb.bind() }
        }

        val sourceArb = Arb.element(SkillSource.entries)

        checkAll(100, safeStringArb, safeStringArb, triggerListArb, sourceArb) { name, desc, triggers, source ->
            val original = Skill(
                name = name,
                description = desc,
                instructions = "Some instructions for $name",
                source = source,
                triggers = triggers,
            )
            val printed = SkillMdPrinter.print(original)
            val parsed = SkillMdParser.parse(printed, source)
            parsed.shouldBeSuccess()
            val roundTripped = parsed.getOrThrow()
            roundTripped.name shouldBe original.name
            roundTripped.description shouldBe original.description
            roundTripped.source shouldBe original.source
            roundTripped.triggers shouldBe original.triggers
        }
    }
})
