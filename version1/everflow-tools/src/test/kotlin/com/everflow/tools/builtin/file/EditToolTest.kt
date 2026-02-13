package com.everflow.tools.builtin.file

import com.everflow.tools.model.ToolResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import java.nio.file.Files

// Feature: everflow-phase1-completion, Property 35: EditTool 字符串替换正确性
class EditToolTest : FunSpec({

    val editTool = EditTool()

    // 生成非空字符串（用作文件内容片段）
    val contentFragmentArb = Arb.string(1..30, Codepoint.alphanumeric())
        .filter { it.isNotBlank() }

    // 生成唯一子串：prefix + unique + suffix 构成文件内容，unique 恰好出现一次
    // 为确保 oldString 在内容中恰好出现一次，我们构造内容使得 unique 不出现在 prefix 和 suffix 中
    val uniqueSubstringArb = arbitrary {
        val prefix = contentFragmentArb.bind()
        val suffix = contentFragmentArb.bind()
        // 使用特殊分隔符确保 unique 不会在 prefix/suffix 中出现
        val uniqueMarker = "<<UNIQUE>>"
        val uniqueCore = contentFragmentArb.bind()
        val unique = "$uniqueMarker$uniqueCore$uniqueMarker"
        Triple(prefix, unique, suffix)
    }

    // **Validates: Requirements 12.4**
    test("Property 35: EditTool 字符串替换正确性 — 替换后文件包含新串且不包含旧串") {
        checkAll(100, uniqueSubstringArb, contentFragmentArb) { (prefix, oldString, suffix), newString ->
            val tempDir = Files.createTempDirectory("edittool-test")
            try {
                val content = "$prefix$oldString$suffix"
                val filePath = tempDir.resolve("test.txt")
                Files.writeString(filePath, content)

                val result = editTool.execute(
                    mapOf(
                        "path" to filePath.toString(),
                        "old_string" to oldString,
                        "new_string" to newString,
                    ),
                )

                result.shouldBeInstanceOf<ToolResult.Success>()

                val newContent = Files.readString(filePath)
                newContent shouldContain newString
                newContent shouldNotContain oldString

                // 文件其余部分不变：prefix 和 suffix 应保留
                newContent shouldBe "$prefix$newString$suffix"
            } finally {
                tempDir.toFile().deleteRecursively()
            }
        }
    }

    // **Validates: Requirements 12.4**
    test("Property 35: EditTool 字符串替换正确性 — 文件不存在时返回 Error") {
        val tempDir = Files.createTempDirectory("edittool-test-missing")
        try {
            val result = editTool.execute(
                mapOf(
                    "path" to tempDir.resolve("nonexistent.txt").toString(),
                    "old_string" to "old",
                    "new_string" to "new",
                ),
            )
            result.shouldBeInstanceOf<ToolResult.Error>()
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    // **Validates: Requirements 12.4**
    test("Property 35: EditTool 字符串替换正确性 — old_string 不存在时返回 Error") {
        val tempDir = Files.createTempDirectory("edittool-test-notfound")
        try {
            val filePath = tempDir.resolve("test.txt")
            Files.writeString(filePath, "hello world")

            val result = editTool.execute(
                mapOf(
                    "path" to filePath.toString(),
                    "old_string" to "nonexistent_string",
                    "new_string" to "replacement",
                ),
            )
            result.shouldBeInstanceOf<ToolResult.Error>()
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    // **Validates: Requirements 12.4**
    test("Property 35: EditTool 字符串替换正确性 — 多次出现且非 replace_all 时返回 Error") {
        val tempDir = Files.createTempDirectory("edittool-test-ambiguous")
        try {
            val filePath = tempDir.resolve("test.txt")
            Files.writeString(filePath, "abc abc abc")

            val result = editTool.execute(
                mapOf(
                    "path" to filePath.toString(),
                    "old_string" to "abc",
                    "new_string" to "xyz",
                    "replace_all" to false,
                ),
            )
            result.shouldBeInstanceOf<ToolResult.Error>()
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }
})
