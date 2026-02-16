package com.everflow.agent.executor

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ResponseParserTest : FunSpec({

    val parser = ResponseParser()
    val printer = ResponseParserPrinter()

    // ===== Req 12.2: 纯文本解析 =====

    test("ResponseParser — 纯文本返回 Text") {
        val result = parser.parse("Hello, world!")
        result.shouldBeInstanceOf<ParsedResponse.Text>()
        result.content shouldBe "Hello, world!"
    }

    test("ResponseParser — 空字符串返回 Text") {
        val result = parser.parse("")
        result.shouldBeInstanceOf<ParsedResponse.Text>()
        result.content shouldBe ""
    }

    test("ResponseParser — 多行纯文本返回 Text") {
        val text = "Line 1\nLine 2\nLine 3"
        val result = parser.parse(text)
        result.shouldBeInstanceOf<ParsedResponse.Text>()
        result.content shouldBe text
    }

    // ===== Req 12.1: 工具调用解析 =====

    test("ResponseParser — 单个工具调用返回 ToolCall") {
        val raw = """<tool_call>{"name":"readFile","arguments":{"path":"src/main.kt"}}</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.ToolCall>()
        result.toolName shouldBe "readFile"
        result.arguments shouldBe mapOf("path" to "src/main.kt")
    }

    test("ResponseParser — 工具调用无参数") {
        val raw = """<tool_call>{"name":"listFiles","arguments":{}}</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.ToolCall>()
        result.toolName shouldBe "listFiles"
        result.arguments shouldBe emptyMap()
    }

    test("ResponseParser — 工具调用多种参数类型") {
        val raw = """<tool_call>{"name":"search","arguments":{"query":"test","limit":10,"verbose":true}}</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.ToolCall>()
        result.toolName shouldBe "search"
        result.arguments shouldBe mapOf("query" to "test", "limit" to 10L, "verbose" to true)
    }

    // ===== 混合内容解析 =====

    test("ResponseParser — 文本 + 工具调用返回 Mixed") {
        val raw = """Let me read the file for you.
<tool_call>{"name":"readFile","arguments":{"path":"build.gradle.kts"}}</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.Mixed>()
        result.textParts.size shouldBe 1
        result.textParts[0] shouldBe "Let me read the file for you."
        result.toolCalls.size shouldBe 1
        result.toolCalls[0].toolName shouldBe "readFile"
    }

    test("ResponseParser — 多个工具调用 + 文本返回 Mixed") {
        val raw = """I'll check both files.
<tool_call>{"name":"readFile","arguments":{"path":"a.kt"}}</tool_call>
Now the second one.
<tool_call>{"name":"readFile","arguments":{"path":"b.kt"}}</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.Mixed>()
        result.textParts.size shouldBe 2
        result.toolCalls.size shouldBe 2
        result.toolCalls[0].arguments["path"] shouldBe "a.kt"
        result.toolCalls[1].arguments["path"] shouldBe "b.kt"
    }

    // ===== Req 12.3: 降级处理 =====

    test("ResponseParser — 格式异常的工具调用 JSON 返回 Degraded") {
        val raw = """<tool_call>not valid json</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.Degraded>()
        result.rawText shouldBe raw
    }

    test("ResponseParser — 缺少 name 字段返回 Degraded") {
        val raw = """<tool_call>{"arguments":{"path":"test"}}</tool_call>"""
        val result = parser.parse(raw)
        result.shouldBeInstanceOf<ParsedResponse.Degraded>()
        result.rawText shouldBe raw
    }

    // ===== Req 12.4: ResponseParserPrinter 格式化 =====

    test("ResponseParserPrinter — Text 格式化") {
        val text = ParsedResponse.Text("Hello, world!")
        printer.print(text) shouldBe "Hello, world!"
    }

    test("ResponseParserPrinter — ToolCall 格式化") {
        val toolCall = ParsedResponse.ToolCall(
            toolName = "readFile",
            arguments = mapOf("path" to "src/main.kt"),
        )
        val printed = printer.print(toolCall)
        printed shouldBe """<tool_call>{"name":"readFile","arguments":{"path":"src/main.kt"}}</tool_call>"""
    }

    test("ResponseParserPrinter — Degraded 格式化返回原始文本") {
        val degraded = ParsedResponse.Degraded(rawText = "broken content", parseError = "some error")
        printer.print(degraded) shouldBe "broken content"
    }

    // ===== Req 12.5: 往返一致性 =====

    test("ResponseParser — Text 往返一致") {
        val original = ParsedResponse.Text("Hello, world!")
        val printed = printer.print(original)
        val reparsed = parser.parse(printed)
        reparsed shouldBe original
    }

    test("ResponseParser — ToolCall 往返一致") {
        val original = ParsedResponse.ToolCall(
            toolName = "readFile",
            arguments = mapOf("path" to "src/main.kt"),
        )
        val printed = printer.print(original)
        val reparsed = parser.parse(printed)
        reparsed.shouldBeInstanceOf<ParsedResponse.ToolCall>()
        (reparsed as ParsedResponse.ToolCall).toolName shouldBe original.toolName
        reparsed.arguments shouldBe original.arguments
    }

    test("ResponseParser — Mixed 往返一致") {
        val original = ParsedResponse.Mixed(
            textParts = listOf("Before", "After"),
            toolCalls = listOf(
                ParsedResponse.ToolCall("readFile", mapOf("path" to "a.kt")),
            ),
        )
        val printed = printer.print(original)
        val reparsed = parser.parse(printed)
        reparsed.shouldBeInstanceOf<ParsedResponse.Mixed>()
        (reparsed as ParsedResponse.Mixed).textParts shouldBe original.textParts
        reparsed.toolCalls.size shouldBe original.toolCalls.size
        reparsed.toolCalls[0].toolName shouldBe original.toolCalls[0].toolName
        reparsed.toolCalls[0].arguments shouldBe original.toolCalls[0].arguments
    }
})
