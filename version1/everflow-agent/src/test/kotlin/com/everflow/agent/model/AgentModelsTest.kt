package com.everflow.agent.model

import com.everflow.agent.delegate.DelegateResult
import com.everflow.agent.delegate.DelegateStatus
import com.everflow.agent.delegate.DelegateTask
import com.everflow.core.model.TokenUsage
import com.everflow.core.model.ToolCall
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

class AgentModelsTest : FunSpec({

    // ===== AgentContext 单元测试 =====

    test("AgentContext — 默认值正确") {
        val ctx = AgentContext(sessionId = "sess_001")
        ctx.sessionId shouldBe "sess_001"
        ctx.parentSessionId shouldBe null
        ctx.memory shouldBe emptyMap()
        ctx.wisdom shouldBe emptyList()
        ctx.variables shouldBe emptyMap()
    }

    test("AgentContext — 可设置所有字段") {
        val ctx = AgentContext(
            sessionId = "sess_001",
            parentSessionId = "sess_000",
            memory = mapOf("key" to "value"),
            wisdom = listOf("经验1"),
            variables = mapOf("var1" to "val1"),
        )
        ctx.parentSessionId shouldBe "sess_000"
        ctx.memory shouldBe mapOf("key" to "value")
        ctx.wisdom shouldBe listOf("经验1")
        ctx.variables shouldBe mapOf("var1" to "val1")
    }

    // ===== AgentResult 单元测试 =====

    test("AgentResult.Success — 默认值正确") {
        val result = AgentResult.Success(content = "done")
        result.content shouldBe "done"
        result.toolCalls shouldBe emptyList()
        result.usage shouldBe TokenUsage.ZERO
        result.learnings shouldBe emptyList()
    }

    test("AgentResult.Success — 可设置所有字段") {
        val toolCall = ToolCall(id = "tc_001", name = "read_file", argumentsJson = "{}")
        val usage = TokenUsage(100, 50, 150)
        val result = AgentResult.Success(
            content = "完成",
            toolCalls = listOf(toolCall),
            usage = usage,
            learnings = listOf("学到了新知识"),
        )
        result.toolCalls shouldHaveSize 1
        result.usage.totalTokens shouldBe 150
        result.learnings shouldBe listOf("学到了新知识")
    }

    test("AgentResult.Error — 默认值正确") {
        val result = AgentResult.Error(message = "失败")
        result.message shouldBe "失败"
        result.code shouldBe null
        result.retryable shouldBe false
        result.cause shouldBe null
    }

    test("AgentResult.Error — 可设置所有字段") {
        val cause = RuntimeException("底层错误")
        val result = AgentResult.Error(
            message = "执行失败",
            code = "E001",
            retryable = true,
            cause = cause,
        )
        result.code shouldBe "E001"
        result.retryable shouldBe true
        result.cause shouldBe cause
    }

    // ===== AgentChunk 单元测试 =====

    test("AgentChunk — 默认值正确") {
        val chunk = AgentChunk()
        chunk.content shouldBe null
        chunk.toolCalls shouldBe null
        chunk.done shouldBe false
    }

    test("AgentChunk — 可设置所有字段") {
        val toolCall = ToolCall(id = "tc_001", name = "exec", argumentsJson = "{}")
        val chunk = AgentChunk(
            content = "部分内容",
            toolCalls = listOf(toolCall),
            done = true,
        )
        chunk.content shouldBe "部分内容"
        chunk.toolCalls!! shouldHaveSize 1
        chunk.done shouldBe true
    }

    // ===== SessionState 单元测试 =====

    test("SessionState — 包含 7 种状态") {
        SessionState.entries shouldHaveSize 7
        val expected = setOf(
            SessionState.CREATED, SessionState.RUNNING, SessionState.COMPLETED,
            SessionState.FAILED, SessionState.CANCELLED,
            SessionState.TIMEOUT, SessionState.WAITING,
        )
        SessionState.entries.toSet() shouldBe expected
    }

    // ===== SessionResult 单元测试 =====

    test("SessionResult — 默认值正确") {
        val result = SessionResult(sessionId = "sess_001", state = SessionState.COMPLETED)
        result.output shouldBe null
        result.learnings shouldBe emptyList()
        result.duration shouldBe 0L
        result.tokenUsage shouldBe TokenUsage.ZERO
        result.error shouldBe null
    }

    test("SessionResult — 可设置所有字段") {
        val usage = TokenUsage(200, 100, 300)
        val result = SessionResult(
            sessionId = "sess_002",
            state = SessionState.FAILED,
            output = "部分输出",
            learnings = listOf("经验"),
            duration = 5000L,
            tokenUsage = usage,
            error = "超时",
        )
        result.output shouldBe "部分输出"
        result.duration shouldBe 5000L
        result.error shouldBe "超时"
    }

    // ===== SessionOptions 单元测试 =====

    test("SessionOptions — 默认值正确") {
        val opts = SessionOptions()
        opts.timeout shouldBe 1_800_000L
        opts.keepHistory shouldBe true
        opts.wisdomEnabled shouldBe true
    }

    test("SessionOptions — 可自定义") {
        val opts = SessionOptions(timeout = 60_000L, keepHistory = false, wisdomEnabled = false)
        opts.timeout shouldBe 60_000L
        opts.keepHistory shouldBe false
        opts.wisdomEnabled shouldBe false
    }

    // ===== DelegateTask 单元测试 =====

    test("DelegateTask — 默认值正确") {
        val task = DelegateTask(targetAgent = "developer", prompt = "写代码")
        task.category shouldBe null
        task.background shouldBe false
        task.timeout shouldBe null
        task.context shouldBe null
    }

    test("DelegateTask — 拒绝空白 targetAgent") {
        shouldThrow<IllegalArgumentException> {
            DelegateTask(targetAgent = "", prompt = "写代码")
        }
        shouldThrow<IllegalArgumentException> {
            DelegateTask(targetAgent = "   ", prompt = "写代码")
        }
    }

    test("DelegateTask — 拒绝空白 prompt") {
        shouldThrow<IllegalArgumentException> {
            DelegateTask(targetAgent = "developer", prompt = "")
        }
        shouldThrow<IllegalArgumentException> {
            DelegateTask(targetAgent = "developer", prompt = "   ")
        }
    }

    // ===== DelegateStatus 单元测试 =====

    test("DelegateStatus — 包含 4 种状态") {
        DelegateStatus.entries shouldHaveSize 4
        val expected = setOf(
            DelegateStatus.COMPLETED, DelegateStatus.FAILED,
            DelegateStatus.TIMEOUT, DelegateStatus.CANCELLED,
        )
        DelegateStatus.entries.toSet() shouldBe expected
    }

    // ===== DelegateResult 单元测试 =====

    test("DelegateResult — 默认值正确") {
        val result = DelegateResult(
            taskId = "task_001",
            sessionId = "sess_001",
            status = DelegateStatus.COMPLETED,
        )
        result.output shouldBe null
        result.learnings shouldBe emptyList()
        result.duration shouldBe 0L
        result.error shouldBe null
    }

    test("DelegateResult — 可设置所有字段") {
        val result = DelegateResult(
            taskId = "task_002",
            sessionId = "sess_002",
            status = DelegateStatus.FAILED,
            output = "部分结果",
            learnings = listOf("经验"),
            duration = 3000L,
            error = "目标 Agent 不可用",
        )
        result.output shouldBe "部分结果"
        result.duration shouldBe 3000L
        result.error shouldBe "目标 Agent 不可用"
    }

    // ===== Property 19: DelegateTask 拒绝非法参数 =====
    // **Validates: Requirements 16.1**

    test("Property 19: DelegateTask 拒绝空白 targetAgent") {
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankTarget ->
            shouldThrow<IllegalArgumentException> {
                DelegateTask(targetAgent = blankTarget, prompt = "有效提示")
            }
        }
    }

    test("Property 19: DelegateTask 拒绝空白 prompt") {
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankPrompt ->
            shouldThrow<IllegalArgumentException> {
                DelegateTask(targetAgent = "developer", prompt = blankPrompt)
            }
        }
    }
})
