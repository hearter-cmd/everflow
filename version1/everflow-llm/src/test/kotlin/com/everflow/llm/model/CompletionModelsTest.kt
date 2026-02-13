package com.everflow.llm.model

import com.everflow.core.model.Message
import com.everflow.core.model.TokenUsage
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import io.kotest.property.arbitrary.arbitrary

class CompletionModelsTest : FunSpec({

    // ========== CompletionRequest 单元测试 ==========

    test("CompletionRequest — 有效参数构造成功") {
        val request = CompletionRequest(
            model = "claude-3",
            messages = listOf(Message.user("hello")),
            temperature = 0.7,
            maxTokens = 1024,
        )
        request.model shouldBe "claude-3"
        request.messages.size shouldBe 1
        request.temperature shouldBe 0.7
        request.maxTokens shouldBe 1024
    }

    test("CompletionRequest — 默认值正确") {
        val request = CompletionRequest(
            model = "claude-3",
            messages = listOf(Message.user("hi")),
        )
        request.temperature shouldBe null
        request.maxTokens shouldBe null
        request.stopSequences shouldBe emptyList()
        request.tools shouldBe emptyList()
        request.toolChoice shouldBe null
        request.thinkingConfig shouldBe null
        request.systemPrompt shouldBe null
    }

    test("CompletionRequest — 空 model 抛出异常") {
        shouldThrow<IllegalArgumentException> {
            CompletionRequest(model = "  ", messages = listOf(Message.user("hi")))
        }.message shouldContain "model must not be blank"
    }

    test("CompletionRequest — 空 messages 抛出异常") {
        shouldThrow<IllegalArgumentException> {
            CompletionRequest(model = "claude-3", messages = emptyList())
        }.message shouldContain "messages must not be empty"
    }

    test("CompletionRequest — temperature 超出范围抛出异常") {
        shouldThrow<IllegalArgumentException> {
            CompletionRequest(model = "m", messages = listOf(Message.user("hi")), temperature = 2.1)
        }.message shouldContain "temperature"

        shouldThrow<IllegalArgumentException> {
            CompletionRequest(model = "m", messages = listOf(Message.user("hi")), temperature = -0.1)
        }.message shouldContain "temperature"
    }

    test("CompletionRequest — maxTokens 非正数抛出异常") {
        shouldThrow<IllegalArgumentException> {
            CompletionRequest(model = "m", messages = listOf(Message.user("hi")), maxTokens = 0)
        }.message shouldContain "maxTokens"

        shouldThrow<IllegalArgumentException> {
            CompletionRequest(model = "m", messages = listOf(Message.user("hi")), maxTokens = -1)
        }.message shouldContain "maxTokens"
    }

    test("CompletionRequest — temperature 边界值 0.0 和 2.0 合法") {
        shouldNotThrowAny {
            CompletionRequest(model = "m", messages = listOf(Message.user("hi")), temperature = 0.0)
        }
        shouldNotThrowAny {
            CompletionRequest(model = "m", messages = listOf(Message.user("hi")), temperature = 2.0)
        }
    }

    // ========== CompletionResponse 单元测试 ==========

    test("CompletionResponse — 构造成功") {
        val response = CompletionResponse(
            content = "Hello!",
            stopReason = StopReason.STOP,
            tokenUsage = TokenUsage(10, 5, 15),
            model = "claude-3",
        )
        response.content shouldBe "Hello!"
        response.stopReason shouldBe StopReason.STOP
        response.toolCalls shouldBe emptyList()
        response.thinkingContent shouldBe null
    }

    // ========== CompletionChunk 单元测试 ==========

    test("CompletionChunk — 所有字段可选") {
        val chunk = CompletionChunk()
        chunk.content shouldBe null
        chunk.stopReason shouldBe null
        chunk.tokenUsage shouldBe null
        chunk.toolCalls shouldBe null
    }

    // ========== ThinkingConfig 单元测试 ==========

    test("ThinkingConfig — budgetTokens 为 0 抛出异常") {
        shouldThrow<IllegalArgumentException> {
            ThinkingConfig(enabled = true, budgetTokens = 0)
        }.message shouldContain "budgetTokens must be positive"
    }

    test("ThinkingConfig — budgetTokens 为负数抛出异常") {
        shouldThrow<IllegalArgumentException> {
            ThinkingConfig(enabled = true, budgetTokens = -100)
        }.message shouldContain "budgetTokens"
    }

    test("ThinkingConfig — budgetTokens 为 null 合法") {
        shouldNotThrowAny { ThinkingConfig(enabled = true, budgetTokens = null) }
    }

    // ========== ToolDefinition 单元测试 ==========

    test("ToolDefinition — 空 name 抛出异常") {
        shouldThrow<IllegalArgumentException> {
            ToolDefinition(name = "  ", description = "desc", parameters = JsonSchema())
        }.message shouldContain "Tool name must not be blank"
    }

    test("ToolDefinition — 有效参数构造成功") {
        val td = ToolDefinition(
            name = "read_file",
            description = "读取文件",
            parameters = JsonSchema(
                properties = mapOf("path" to PropertySchema(type = "string")),
                required = listOf("path"),
            ),
        )
        td.name shouldBe "read_file"
        td.parameters.required shouldBe listOf("path")
    }

    // ========== 属性测试 ==========

    // Feature: everflow-phase1-llm-tools, Property 1: CompletionRequest 拒绝非法参数
    test("Property 1: CompletionRequest 拒绝非法参数") {
        // 空白 model
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankModel ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(model = blankModel, messages = listOf(Message.user("hi")))
            }
        }

        // 空 messages
        val nonBlankStrings = arbitrary { rs ->
            val s = Arb.string(1..10).bind()
            if (s.isBlank()) "model-${rs.random.nextInt()}" else s
        }
        checkAll(100, nonBlankStrings) { model ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(model = model, messages = emptyList())
            }
        }

        // temperature 超出范围
        val outOfRangeTemp = arbitrary {
            val d = Arb.double().bind()
            if (d.isFinite() && (d < 0.0 || d > 2.0)) d
            else if (Arb.boolean().bind()) -1.0 * (Arb.double(0.01..1000.0).bind())
            else 2.0 + Arb.double(0.01..1000.0).bind()
        }
        checkAll(100, outOfRangeTemp) { temp ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(
                    model = "m",
                    messages = listOf(Message.user("hi")),
                    temperature = temp,
                )
            }
        }

        // maxTokens <= 0
        checkAll(100, Arb.int(Int.MIN_VALUE..0)) { tokens ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(
                    model = "m",
                    messages = listOf(Message.user("hi")),
                    maxTokens = tokens,
                )
            }
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 2: ToolDefinition 和 ThinkingConfig 拒绝非法参数
    test("Property 2: ToolDefinition 和 ThinkingConfig 拒绝非法参数") {
        // 空白 tool name
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankName ->
            shouldThrow<IllegalArgumentException> {
                ToolDefinition(name = blankName, description = "d", parameters = JsonSchema())
            }
        }

        // budgetTokens <= 0
        checkAll(100, Arb.int(Int.MIN_VALUE..0)) { budget ->
            shouldThrow<IllegalArgumentException> {
                ThinkingConfig(enabled = true, budgetTokens = budget)
            }
        }
    }

    // ========== Property 18: CompletionRequest 构造不变量 ==========
    // Feature: everflow-phase1-completion, Property 18: CompletionRequest 构造不变量

    /**
     * **Validates: Requirements 1.1, 1.2, 1.4, 1.5**
     *
     * Property 18: 对任意 model 字符串、messages 列表、temperature 和 maxTokens 值，
     * 当 model 非空且 messages 非空且 temperature 在 [0, 2] 范围内（或为 null）
     * 且 maxTokens > 0（或为 null）时，CompletionRequest 应成功创建；
     * 否则应抛出 IllegalArgumentException。
     */

    // --- 需求 1.2: 合法参数成功创建且字段值正确 ---
    test("Property 18a: 合法参数时 CompletionRequest 成功创建且字段值正确") {
        // 生成非空白 model
        val nonBlankModel = arbitrary { rs ->
            val s = Arb.string(1..20).bind()
            if (s.isBlank()) "model-${rs.random.nextInt(1, 10000)}" else s
        }
        // 生成非空 messages 列表
        val nonEmptyMessages = arbitrary {
            val size = Arb.int(1..5).bind()
            (1..size).map { Message.user("msg-$it") }
        }
        // 生成合法 temperature: null 或 [0.0, 2.0]
        val validTemp = arbitrary {
            if (Arb.boolean().bind()) null
            else Arb.double(0.0..2.0).bind()
        }
        // 生成合法 maxTokens: null 或 > 0
        val validMaxTokens = arbitrary {
            if (Arb.boolean().bind()) null
            else Arb.int(1..100000).bind()
        }

        checkAll(100, nonBlankModel, nonEmptyMessages, validTemp, validMaxTokens) { model, msgs, temp, tokens ->
            val request = shouldNotThrowAny {
                CompletionRequest(
                    model = model,
                    messages = msgs,
                    temperature = temp,
                    maxTokens = tokens,
                )
            }
            request.model shouldBe model
            request.messages shouldBe msgs
            request.temperature shouldBe temp
            request.maxTokens shouldBe tokens
        }
    }

    // --- 需求 1.1: 非法参数抛出 IllegalArgumentException ---
    test("Property 18b: 非法参数时 CompletionRequest 抛出 IllegalArgumentException") {
        // 生成至少一个非法维度的输入组合
        // 策略: 随机选择一个维度使其非法，其余合法
        val validModel = "valid-model"
        val validMessages = listOf(Message.user("hi"))

        // 空白 model
        val blankModel = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankModel) { model ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(model = model, messages = validMessages)
            }
        }

        // 空 messages
        checkAll(100, Arb.string(1..10).filter { it.isNotBlank() }) { model ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(model = model, messages = emptyList())
            }
        }

        // temperature 超出范围 (< 0 或 > 2)
        val invalidTemp = arbitrary {
            if (Arb.boolean().bind()) {
                -(Arb.double(0.001..1000.0).bind()) // 负数
            } else {
                2.0 + Arb.double(0.001..1000.0).bind() // > 2
            }
        }
        checkAll(100, invalidTemp) { temp ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(model = validModel, messages = validMessages, temperature = temp)
            }
        }

        // maxTokens <= 0
        checkAll(100, Arb.int(Int.MIN_VALUE..0)) { tokens ->
            shouldThrow<IllegalArgumentException> {
                CompletionRequest(model = validModel, messages = validMessages, maxTokens = tokens)
            }
        }
    }

    // --- 需求 1.4: ToolDefinition 空白 name 抛出 IllegalArgumentException ---
    test("Property 18c: ToolDefinition 空白 name 抛出 IllegalArgumentException") {
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankName ->
            shouldThrow<IllegalArgumentException> {
                ToolDefinition(name = blankName, description = "desc", parameters = JsonSchema())
            }
        }
    }

    // --- 需求 1.5: ThinkingConfig 非正 budgetTokens 抛出 IllegalArgumentException ---
    test("Property 18d: ThinkingConfig 非正 budgetTokens 抛出 IllegalArgumentException") {
        checkAll(100, Arb.int(Int.MIN_VALUE..0)) { budget ->
            shouldThrow<IllegalArgumentException> {
                ThinkingConfig(enabled = true, budgetTokens = budget)
            }
        }
    }
})
