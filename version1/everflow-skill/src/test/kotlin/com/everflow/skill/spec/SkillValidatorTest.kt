package com.everflow.skill.spec

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase1-completion, Property 37: SkillValidator 校验正确性
// **Validates: Requirements 14.1, 14.2, 14.3, 14.4, 14.5**
class SkillValidatorTest : FunSpec({

    val lowercaseChars = ('a'..'z').toList()
    val digitChars = ('0'..'9').toList()
    val alphanumericLower = lowercaseChars + digitChars

    // 合法 name 生成器: 小写字母开头，仅含小写字母/数字/连字符，不以-结尾，不含--，长度 1..64
    val validNameArb: Arb<String> = arbitrary {
        val len = Arb.int(1..64).bind()
        if (len == 1) {
            Arb.element(lowercaseChars).bind().toString()
        } else {
            val sb = StringBuilder()
            sb.append(Arb.element(lowercaseChars).bind())
            for (i in 1 until len - 1) {
                val prev = sb.last()
                val c = if (prev == '-') {
                    Arb.element(alphanumericLower).bind()
                } else {
                    Arb.element(alphanumericLower + '-').bind()
                }
                sb.append(c)
            }
            sb.append(Arb.element(alphanumericLower).bind())
            sb.toString()
        }
    }

    // 合法 description 生成器: 非空，长度 1..1024
    val validDescArb: Arb<String> = Arb.string(1..100).filter { it.isNotBlank() }

    test("Property 37: SkillValidator 校验正确性 — 合法输入返回空错误列表") {
        checkAll(100, validNameArb, validDescArb) { name, desc ->
            val errors = SkillValidator.validate(name, desc)
            errors.shouldBeEmpty()
        }
    }

    test("Property 37: SkillValidator 校验正确性 — null/blank name 返回错误") {
        val blankArb = Arb.element(null, "", " ", "  ", "\t")
        checkAll(100, blankArb, validDescArb) { name, desc ->
            SkillValidator.validate(name, desc).shouldNotBeEmpty()
        }
    }

    test("Property 37: SkillValidator 校验正确性 — name 超过 64 字符返回错误") {
        val longNameArb = arbitrary {
            val len = Arb.int(65..128).bind()
            val sb = StringBuilder()
            sb.append(Arb.element(lowercaseChars).bind())
            for (i in 1 until len - 1) {
                sb.append(Arb.element(alphanumericLower).bind())
            }
            sb.append(Arb.element(lowercaseChars).bind())
            sb.toString()
        }
        checkAll(100, longNameArb, validDescArb) { name, desc ->
            SkillValidator.validate(name, desc).shouldNotBeEmpty()
        }
    }

    test("Property 37: SkillValidator 校验正确性 — name 以连字符结尾返回错误") {
        val hyphenEndArb = arbitrary {
            val len = Arb.int(2..10).bind()
            val sb = StringBuilder()
            sb.append(Arb.element(lowercaseChars).bind())
            for (i in 1 until len - 1) {
                sb.append(Arb.element(alphanumericLower).bind())
            }
            sb.append('-')
            sb.toString()
        }
        checkAll(100, hyphenEndArb, validDescArb) { name, desc ->
            SkillValidator.validate(name, desc).shouldNotBeEmpty()
        }
    }

    test("Property 37: SkillValidator 校验正确性 — name 含连续连字符返回错误") {
        val doubleHyphenArb = arbitrary {
            val prefix = buildString {
                val len = Arb.int(1..5).bind()
                repeat(len) { append(Arb.element(lowercaseChars).bind()) }
            }
            val suffix = buildString {
                val len = Arb.int(1..5).bind()
                repeat(len) { append(Arb.element(lowercaseChars).bind()) }
            }
            "${prefix}--${suffix}"
        }
        checkAll(100, doubleHyphenArb, validDescArb) { name, desc ->
            SkillValidator.validate(name, desc).shouldNotBeEmpty()
        }
    }

    test("Property 37: SkillValidator 校验正确性 — null/blank description 返回错误") {
        val blankDescArb = Arb.element(null, "", " ", "  ")
        checkAll(100, validNameArb, blankDescArb) { name, desc ->
            SkillValidator.validate(name, desc).shouldNotBeEmpty()
        }
    }

    test("Property 37: SkillValidator 校验正确性 — description 超过 1024 字符返回错误") {
        val longDescArb = Arb.string(1025..2000).filter { it.isNotBlank() }
        checkAll(100, validNameArb, longDescArb) { name, desc ->
            SkillValidator.validate(name, desc).shouldNotBeEmpty()
        }
    }
})
