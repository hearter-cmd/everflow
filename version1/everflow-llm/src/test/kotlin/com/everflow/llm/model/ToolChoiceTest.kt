package com.everflow.llm.model

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

class ToolChoiceTest : FunSpec({

    val json = Json { prettyPrint = false }

    test("ToolChoice.Auto — 序列化 round-trip") {
        val original: ToolChoice = ToolChoice.Auto
        val encoded = json.encodeToString<ToolChoice>(original)
        val decoded = json.decodeFromString<ToolChoice>(encoded)
        decoded shouldBe original
    }

    test("ToolChoice.None — 序列化 round-trip") {
        val original: ToolChoice = ToolChoice.None
        val encoded = json.encodeToString<ToolChoice>(original)
        val decoded = json.decodeFromString<ToolChoice>(encoded)
        decoded shouldBe original
    }

    test("ToolChoice.Required — 序列化 round-trip") {
        val original: ToolChoice = ToolChoice.Required
        val encoded = json.encodeToString<ToolChoice>(original)
        val decoded = json.decodeFromString<ToolChoice>(encoded)
        decoded shouldBe original
    }

    test("ToolChoice.Specific — 序列化 round-trip") {
        val original: ToolChoice = ToolChoice.Specific("read_file")
        val encoded = json.encodeToString<ToolChoice>(original)
        val decoded = json.decodeFromString<ToolChoice>(encoded)
        decoded shouldBe original
        decoded.shouldBeInstanceOf<ToolChoice.Specific>()
        (decoded as ToolChoice.Specific).toolName shouldBe "read_file"
    }

    test("ToolChoice.Auto — JSON 包含 type 字段") {
        val encoded = json.encodeToString<ToolChoice>(ToolChoice.Auto)
        encoded shouldBe """{"type":"auto"}"""
    }

    test("ToolChoice.Specific — JSON 包含 toolName 字段") {
        val encoded = json.encodeToString<ToolChoice>(ToolChoice.Specific("my_tool"))
        encoded shouldBe """{"type":"specific","toolName":"my_tool"}"""
    }

    // Feature: everflow-phase1-llm-tools, Property 17: ToolChoice 序列化 round-trip
    test("Property 17: ToolChoice 序列化 round-trip") {
        // 固定子类型
        val fixedChoices = listOf(ToolChoice.Auto, ToolChoice.None, ToolChoice.Required)
        fixedChoices.forEach { choice ->
            val encoded = json.encodeToString<ToolChoice>(choice)
            val decoded = json.decodeFromString<ToolChoice>(encoded)
            decoded shouldBe choice
        }

        // Specific 子类型 — 属性测试
        checkAll(100, Arb.string(1..50)) { toolName ->
            val original: ToolChoice = ToolChoice.Specific(toolName)
            val encoded = json.encodeToString<ToolChoice>(original)
            val decoded = json.decodeFromString<ToolChoice>(encoded)
            decoded shouldBe original
        }
    }

    // Feature: everflow-phase1-completion, Property 19: ToolChoice JSON round-trip
    // **Validates: Requirements 1.3**
    test("Property 19: ToolChoice JSON round-trip — 所有子类型") {
        // 生成任意 ToolChoice 实例，均匀覆盖 Auto、None、Required、Specific
        val toolChoiceArb: Arb<ToolChoice> = arbitrary {
            when (Arb.int(0..3).bind()) {
                0 -> ToolChoice.Auto
                1 -> ToolChoice.None
                2 -> ToolChoice.Required
                else -> ToolChoice.Specific(Arb.string(1..50).bind())
            }
        }

        checkAll(100, toolChoiceArb) { original ->
            val encoded = json.encodeToString<ToolChoice>(original)
            val decoded = json.decodeFromString<ToolChoice>(encoded)
            decoded shouldBe original
        }
    }
})
