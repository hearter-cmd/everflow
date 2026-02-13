package com.everflow.tools.util

import com.everflow.tools.model.PathRestrictions
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase1-completion, Property 34: PathValidator 路径校验正确性
class PathValidatorTest : FunSpec({

    // 生成简单的路径段（字母数字，避免特殊字符导致正则问题）
    val segmentArb = Arb.string(2..8, Codepoint.alphanumeric()).filter { it.isNotBlank() }

    // 生成文件路径（1-4 段，用 / 连接）
    val pathArb = Arb.list(segmentArb, 1..4).map { it.joinToString("/") }

    // **Validates: Requirements 11.2, 11.3, 11.4**
    test("Property 34: 匹配 deniedPatterns 的路径应返回 false") {
        checkAll(100, pathArb) { path ->
            // 使用路径本身作为 denied pattern（转义为字面量正则）
            val restrictions = PathRestrictions(
                deniedPatterns = listOf(Regex.escape(path)),
                allowedPaths = emptyList(),
            )
            PathValidator.isAllowed(path, restrictions) shouldBe false
        }
    }

    // **Validates: Requirements 11.2, 11.3, 11.4**
    test("Property 34: allowedPaths 非空时不在前缀下的路径应返回 false") {
        checkAll(100, segmentArb, segmentArb) { allowedDir, otherDir ->
            // 确保 allowedDir 和 otherDir 不同
            val actualOther = if (otherDir == allowedDir) otherDir + "x" else otherDir
            val path = "$actualOther/somefile.txt"
            val restrictions = PathRestrictions(
                deniedPatterns = emptyList(),
                allowedPaths = listOf(allowedDir),
            )
            PathValidator.isAllowed(path, restrictions) shouldBe false
        }
    }

    // **Validates: Requirements 11.2, 11.3, 11.4**
    test("Property 34: allowedPaths 非空时在前缀下的路径应返回 true") {
        checkAll(100, segmentArb, segmentArb) { allowedDir, filename ->
            val path = "$allowedDir/$filename"
            val restrictions = PathRestrictions(
                deniedPatterns = emptyList(),
                allowedPaths = listOf(allowedDir),
            )
            PathValidator.isAllowed(path, restrictions) shouldBe true
        }
    }

    // **Validates: Requirements 11.2, 11.3, 11.4**
    test("Property 34: allowedPaths 为空且不匹配 denied 的路径应返回 true") {
        checkAll(100, pathArb) { path ->
            // denied pattern 是一个不可能匹配的模式
            val restrictions = PathRestrictions(
                deniedPatterns = listOf("^IMPOSSIBLE_PATTERN_THAT_NEVER_MATCHES\$"),
                allowedPaths = emptyList(),
            )
            PathValidator.isAllowed(path, restrictions) shouldBe true
        }
    }

    // **Validates: Requirements 11.2, 11.3, 11.4**
    test("Property 34: 综合属性 — denied 优先于 allowed") {
        checkAll(100, segmentArb, segmentArb) { dir, filename ->
            val path = "$dir/$filename"
            // 路径同时在 allowedPaths 前缀下且匹配 deniedPatterns
            val restrictions = PathRestrictions(
                deniedPatterns = listOf(Regex.escape(filename)),
                allowedPaths = listOf(dir),
            )
            // denied 应优先，返回 false
            PathValidator.isAllowed(path, restrictions) shouldBe false
        }
    }

    // **Validates: Requirements 11.2, 11.3, 11.4**
    test("Property 34: 无任何限制时所有路径应返回 true") {
        checkAll(100, pathArb) { path ->
            val restrictions = PathRestrictions(
                deniedPatterns = emptyList(),
                allowedPaths = emptyList(),
            )
            PathValidator.isAllowed(path, restrictions) shouldBe true
        }
    }
})
