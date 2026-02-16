package com.everflow.agent.executor

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase2-advanced, Property 15: ResponseParser 往返一致性
// Feature: everflow-phase2-advanced, Property 16: ResponseParser 降级安全

/**
 * ResponseParser 属性测试
 *
 * **Validates: Requirements 12.3, 12.5**
 *
 * Property 15: 对任意有效的 ParsedResponse 对象，先通过 ResponseParserPrinter 格式化为文本
 *              再通过 ResponseParser 解析，应产生等价的对象。
 *
 * Property 16: 对任意格式异常的 LLM 响应文本，ResponseParser 应返回 Degraded 类型结果
 *             （包含原始文本）而非抛出异常。
 */
class ResponseParserPropertyTest : FunSpec({

    val parser = ResponseParser()
    val printer = ResponseParserPrinter()

    // ===== 生成器 =====

    // 安全文本：不包含 <tool_call> 标记的非空字符串
    val safeTextArb = Arb.string(1..200)
        .filter { !it.contains("<tool_call>") && !it.contains("</tool_call>") && it.isNotBlank() }

    // 工具名称：字母数字下划线组成的标识符
    val toolNameArb = arbitrary {
        val chars = ('a'..'z') + ('A'..'Z') + ('0'..'9') + listOf('_')
        val len = Arb.int(1..30).bind()
        buildString { repeat(len) { append(chars[Arb.int(0 until chars.size).bind()]) } }
    }.filter { it.isNotBlank() }

    // 参数键：简单字母字符串
    val argKeyArb = arbitrary {
        val chars = ('a'..'z') + ('A'..'Z')
        val len = Arb.int(1..20).bind()
        buildString { repeat(len) { append(chars[Arb.int(0 until chars.size).bind()]) } }
    }.filter { it.isNotBlank() }

    // 参数值：简单字符串值
    val argValueArb = Arb.string(0..50)
        .filter { !it.contains("<tool_call>") && !it.contains("</tool_call>") }

    // 参数 Map 生成器：0~5 个键值对，值为 String
    val argumentsArb = arbitrary {
        val size = Arb.int(0..5).bind()
        val map = mutableMapOf<String, Any?>()
        repeat(size) {
            val key = argKeyArb.bind()
            val value = argValueArb.bind()
            map[key] = value
        }
        map.toMap()
    }

    // ===== Property 15: 往返一致性 =====

    test("Property 15: Text 往返一致性 — 纯文本 print→parse 应产生等价 Text 对象") {
        checkAll(100, safeTextArb) { content ->
            val original = ParsedResponse.Text(content = content)
            val printed = printer.print(original)
            val parsed = parser.parse(printed)

            parsed.shouldBeInstanceOf<ParsedResponse.Text>()
            parsed.content shouldBe content
        }
    }

    test("Property 15: ToolCall 往返一致性 — 工具调用 print→parse 应产生等价 ToolCall 对象") {
        checkAll(100, toolNameArb, argumentsArb) { name, args ->
            val original = ParsedResponse.ToolCall(toolName = name, arguments = args)
            val printed = printer.print(original)
            val parsed = parser.parse(printed)

            parsed.shouldBeInstanceOf<ParsedResponse.ToolCall>()
            parsed.toolName shouldBe name
            parsed.arguments shouldBe args
        }
    }

    test("Property 15: ToolCall 空参数往返一致性 — 无参数工具调用 print→parse 应产生等价对象") {
        checkAll(100, toolNameArb) { name ->
            val original = ParsedResponse.ToolCall(toolName = name, arguments = emptyMap())
            val printed = printer.print(original)
            val parsed = parser.parse(printed)

            parsed.shouldBeInstanceOf<ParsedResponse.ToolCall>()
            parsed.toolName shouldBe name
            parsed.arguments shouldBe emptyMap()
        }
    }

    // ===== Property 16: 降级安全 =====

    test("Property 16: 格式异常的 tool_call 标记 — 应返回 Degraded 而非抛出异常") {
        // 注意: parser 对 name 字段很宽容（数字、null 都会转为字符串），
        // 这里只测试真正无法解析的格式
        val malformedToolCallArb = Arb.element(
            "<tool_call>not json</tool_call>",
            "<tool_call>{\"no_name\":true}</tool_call>",
            "<tool_call>{\"invalid\": }</tool_call>",
            "<tool_call>{}</tool_call>",
            "<tool_call>null</tool_call>",
            "<tool_call>[1,2,3]</tool_call>",
            "<tool_call>{\"arguments\":{\"key\":\"val\"}}</tool_call>",
            "<tool_call>{{bad json}}</tool_call>",
            "<tool_call>\"just a string\"</tool_call>",
        )

        checkAll(100, malformedToolCallArb) { malformed ->
            val result = parser.parse(malformed)
            // 应该不抛异常，返回 Degraded
            result.shouldBeInstanceOf<ParsedResponse.Degraded>()
            result.rawText shouldBe malformed
        }
    }

    test("Property 16: 任意随机字符串 — parse 永远不抛异常") {
        checkAll(100, Arb.string(0..500)) { randomText ->
            // 不应抛出任何异常
            val result = parser.parse(randomText)
            // 结果应该是某种 ParsedResponse（Text、ToolCall、Mixed 或 Degraded）
            result.shouldBeInstanceOf<ParsedResponse>()
        }
    }

    test("Property 16: 包含不完整 tool_call 标记的文本 — parse 永远不抛异常") {
        val incompleteMarkerArb = Arb.element(
            "<tool_call>",
            "</tool_call>",
            "<tool_call>some content",
            "text before <tool_call> text after",
            "<tool_call><tool_call></tool_call>",
            "hello <tool_call>{\"name\":\"test\"} world",
        )

        checkAll(100, incompleteMarkerArb) { text ->
            val result = parser.parse(text)
            result.shouldBeInstanceOf<ParsedResponse>()
        }
    }
})
