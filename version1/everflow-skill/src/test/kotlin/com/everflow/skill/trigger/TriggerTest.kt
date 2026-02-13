package com.everflow.skill.trigger

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class TriggerTest : FunSpec({

    val lowercaseChars = ('a'..'z').toList()
    val upperHalfChars = ('n'..'z').toList()
    val lowerHalfChars = ('a'..'m').toList()

    // Feature: everflow-phase1-completion, Property 38: KeywordTrigger 匹配正确性
    // **Validates: Requirements 15.1, 15.2, 15.3**
    test("Property 38: KeywordTrigger 匹配正确性 — 包含关键词时返回 true") {
        val keywordArb = Arb.string(1..10).filter { it.isNotBlank() }
        val prefixArb = Arb.string(0..20)
        val suffixArb = Arb.string(0..20)

        checkAll(100, keywordArb, prefixArb, suffixArb) { keyword, prefix, suffix ->
            val input = "$prefix$keyword$suffix"
            val trigger = KeywordTrigger(keyword)
            trigger.matches(input) shouldBe true
        }
    }

    test("Property 38: KeywordTrigger 匹配正确性 — 大小写不敏感匹配") {
        val keywordArb = arbitrary {
            val len = Arb.int(1..10).bind()
            buildString { repeat(len) { append(Arb.element(lowercaseChars).bind()) } }
        }
        val prefixArb = Arb.string(0..10)
        val suffixArb = Arb.string(0..10)

        checkAll(100, keywordArb, prefixArb, suffixArb) { keyword, prefix, suffix ->
            val upperInput = "$prefix${keyword.uppercase()}$suffix"
            val trigger = KeywordTrigger(keyword)
            trigger.matches(upperInput) shouldBe true
        }
    }

    test("Property 38: KeywordTrigger 匹配正确性 — 不包含关键词时返回 false") {
        // 使用不重叠的字符集确保不包含
        val keywordArb = arbitrary {
            val len = Arb.int(1..5).bind()
            buildString { repeat(len) { append(Arb.element(lowerHalfChars).bind()) } }
        }.filter { it.isNotBlank() }
        val inputArb = arbitrary {
            val len = Arb.int(0..20).bind()
            buildString { repeat(len) { append(Arb.element(upperHalfChars).bind()) } }
        }

        checkAll(100, keywordArb, inputArb) { keyword, input ->
            val trigger = KeywordTrigger(keyword)
            trigger.matches(input) shouldBe false
        }
    }

    // Feature: everflow-phase1-completion, Property 39: AlwaysOnTrigger 始终匹配
    // **Validates: Requirements 15.6**
    test("Property 39: AlwaysOnTrigger 始终匹配") {
        val trigger = AlwaysOnTrigger()
        checkAll(100, Arb.string(0..100)) { input ->
            trigger.matches(input) shouldBe true
        }
    }
})
