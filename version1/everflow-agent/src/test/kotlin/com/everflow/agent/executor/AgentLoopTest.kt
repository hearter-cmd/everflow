package com.everflow.agent.executor

import com.everflow.agent.api.Agent
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookManager
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import com.everflow.core.model.TokenUsage
import com.everflow.core.model.ToolCall
import com.everflow.llm.api.LlmProvider
import com.everflow.llm.model.CompletionRequest
import com.everflow.llm.model.CompletionResponse
import com.everflow.llm.model.StopReason
import com.everflow.task.cancel.CancellationToken
import com.everflow.task.cancel.TaskCancelledException
import com.everflow.tools.api.ToolExecutor
import com.everflow.tools.model.ToolResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.*

class AgentLoopTest : FunSpec({

    // ===== 共享 fixtures =====

    val testSpec = AgentSpec(
        name = "test-agent",
        displayName = "Test Agent",
        role = AgentRole.EXECUTOR,
        model = "gpt-4",
        systemPrompt = "You are a test agent.",
    )

    val testContext = AgentContext(sessionId = "session-1")

    fun mockAgent(spec: AgentSpec = testSpec): Agent {
        val agent = mockk<Agent>()
        every { agent.spec } returns spec
        every { agent.state } returns AgentState.EXECUTING
        return agent
    }

    fun defaultUsage() = TokenUsage(10, 20, 30)

    // ===== Req 15.2 & 15.4: 简单补全（无工具调用）→ 返回 Success =====

    test("简单补全 — LLM 无工具调用时返回 AgentResult.Success") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()

        coEvery { llm.complete(any()) } returns CompletionResponse(
            content = "Hello, world!",
            stopReason = StopReason.STOP,
            tokenUsage = defaultUsage(),
            model = "gpt-4",
        )

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Say hello", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Success>()
        result.content shouldBe "Hello, world!"
        result.usage shouldBe defaultUsage()
    }

    // ===== Req 15.3: 工具调用循环 =====

    test("工具调用循环 — LLM 返回工具调用后执行工具并再次调用 LLM") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()

        val toolCall = ToolCall(id = "tc-1", name = "read_file", argumentsJson = """{"path":"test.txt"}""")

        // 第一次 LLM 调用：返回工具调用
        // 第二次 LLM 调用：返回最终结果
        coEvery { llm.complete(any()) } returnsMany listOf(
            CompletionResponse(
                content = "",
                stopReason = StopReason.TOOL_CALL,
                tokenUsage = TokenUsage(10, 5, 15),
                model = "gpt-4",
                toolCalls = listOf(toolCall),
            ),
            CompletionResponse(
                content = "File content is: hello",
                stopReason = StopReason.STOP,
                tokenUsage = TokenUsage(20, 10, 30),
                model = "gpt-4",
            ),
        )

        coEvery { toolExec.execute("read_file", any(), "test-agent") } returns
            ToolResult.Success(output = "hello")

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Read test.txt", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Success>()
        result.content shouldBe "File content is: hello"
        result.usage shouldBe TokenUsage(30, 15, 45)

        coVerify(exactly = 2) { llm.complete(any()) }
        coVerify(exactly = 1) { toolExec.execute("read_file", any(), "test-agent") }
    }

    // ===== Req 15.3: 多个工具调用在同一响应中 =====

    test("多工具调用 — 单次 LLM 响应包含多个工具调用时全部执行") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()

        val tc1 = ToolCall(id = "tc-1", name = "tool_a", argumentsJson = """{"x":1}""")
        val tc2 = ToolCall(id = "tc-2", name = "tool_b", argumentsJson = """{"y":"hello"}""")

        coEvery { llm.complete(any()) } returnsMany listOf(
            CompletionResponse(
                content = "",
                stopReason = StopReason.TOOL_CALL,
                tokenUsage = TokenUsage(5, 5, 10),
                model = "gpt-4",
                toolCalls = listOf(tc1, tc2),
            ),
            CompletionResponse(
                content = "Done with both tools",
                stopReason = StopReason.STOP,
                tokenUsage = TokenUsage(10, 10, 20),
                model = "gpt-4",
            ),
        )

        coEvery { toolExec.execute("tool_a", any(), "test-agent") } returns
            ToolResult.Success(output = "result_a")
        coEvery { toolExec.execute("tool_b", any(), "test-agent") } returns
            ToolResult.Success(output = "result_b")

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Use both tools", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Success>()
        result.content shouldBe "Done with both tools"

        coVerify(exactly = 1) { toolExec.execute("tool_a", any(), "test-agent") }
        coVerify(exactly = 1) { toolExec.execute("tool_b", any(), "test-agent") }
    }

    // ===== Req 15.5: 取消令牌 =====

    test("取消令牌 — 执行前已取消时返回 CANCELLED 错误") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()
        token.cancel()

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Do something", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Error>()
        result.code shouldBe "CANCELLED"
        result.retryable shouldBe false

        coVerify(exactly = 0) { llm.complete(any()) }
    }

    test("取消令牌 — 工具执行期间取消时返回 CANCELLED 错误") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()

        val toolCall = ToolCall(id = "tc-1", name = "slow_tool", argumentsJson = "{}")

        coEvery { llm.complete(any()) } returns CompletionResponse(
            content = "",
            stopReason = StopReason.TOOL_CALL,
            tokenUsage = defaultUsage(),
            model = "gpt-4",
            toolCalls = listOf(toolCall),
        )

        coEvery { toolExec.execute("slow_tool", any(), "test-agent") } coAnswers {
            token.cancel()
            ToolResult.Success(output = "done")
        }

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Run slow tool", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Error>()
        result.code shouldBe "CANCELLED"
        result.retryable shouldBe false
    }

    // ===== Req 15.6: Hook 调用 =====

    test("Hook 调用 — 每次 LLM 调用前后执行 PRE/POST_LLM_CALL Hook") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = spyk(HookManager())
        val token = CancellationToken.create()

        coEvery { llm.complete(any()) } returns CompletionResponse(
            content = "result",
            stopReason = StopReason.STOP,
            tokenUsage = defaultUsage(),
            model = "gpt-4",
        )

        val loop = AgentLoop(llm, toolExec, hookMgr)
        loop.execute(mockAgent(), "Test hooks", testContext, token)

        coVerify(exactly = 1) {
            hookMgr.execute(HookTrigger.PRE_LLM_CALL, match { it.trigger == HookTrigger.PRE_LLM_CALL })
        }
        coVerify(exactly = 1) {
            hookMgr.execute(HookTrigger.POST_LLM_CALL, match { it.trigger == HookTrigger.POST_LLM_CALL })
        }
    }

    // ===== Req 15.7: PRE_LLM_CALL Hook 返回 Abort =====

    test("PRE_LLM_CALL Abort — Hook 返回 Abort 时返回 AgentResult.Error") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = mockk<HookManager>()
        val token = CancellationToken.create()

        coEvery {
            hookMgr.execute(HookTrigger.PRE_LLM_CALL, any())
        } returns HookResult.Abort("Rate limit exceeded")

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Test abort", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Error>()
        result.message shouldBe "Hook aborted: Rate limit exceeded"
        result.code shouldBe "HOOK_ABORT"

        coVerify(exactly = 0) { llm.complete(any()) }
    }

    // ===== 工具执行错误处理 =====

    test("工具执行错误 — ToolResult.Error 作为错误消息反馈给 LLM") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()

        val toolCall = ToolCall(id = "tc-1", name = "failing_tool", argumentsJson = "{}")

        coEvery { llm.complete(any()) } returnsMany listOf(
            CompletionResponse(
                content = "",
                stopReason = StopReason.TOOL_CALL,
                tokenUsage = TokenUsage(5, 5, 10),
                model = "gpt-4",
                toolCalls = listOf(toolCall),
            ),
            CompletionResponse(
                content = "Tool failed, here is my fallback",
                stopReason = StopReason.STOP,
                tokenUsage = TokenUsage(10, 10, 20),
                model = "gpt-4",
            ),
        )

        coEvery { toolExec.execute("failing_tool", any(), "test-agent") } returns
            ToolResult.Error(error = "File not found", code = "NOT_FOUND")

        val loop = AgentLoop(llm, toolExec, hookMgr)
        val result = loop.execute(mockAgent(), "Use failing tool", testContext, token)

        result.shouldBeInstanceOf<AgentResult.Success>()
        result.content shouldBe "Tool failed, here is my fallback"
    }

    // ===== 系统提示词构建 — wisdom 和 memory =====

    test("系统提示词 — 包含 wisdom 和 memory 时正确构建") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = HookManager()
        val token = CancellationToken.create()

        val contextWithWisdom = AgentContext(
            sessionId = "session-2",
            wisdom = listOf("Always be concise", "Use Kotlin idioms"),
            memory = mapOf("project" to "everflow", "lang" to "kotlin"),
        )

        val capturedRequest = slot<CompletionRequest>()
        coEvery { llm.complete(capture(capturedRequest)) } returns CompletionResponse(
            content = "OK",
            stopReason = StopReason.STOP,
            tokenUsage = defaultUsage(),
            model = "gpt-4",
        )

        val loop = AgentLoop(llm, toolExec, hookMgr)
        loop.execute(mockAgent(), "Test prompt", contextWithWisdom, token)

        val systemPrompt = capturedRequest.captured.systemPrompt!!
        systemPrompt.contains("You are a test agent.") shouldBe true
        systemPrompt.contains("Wisdom") shouldBe true
        systemPrompt.contains("Always be concise") shouldBe true
        systemPrompt.contains("Memory") shouldBe true
        systemPrompt.contains("project: everflow") shouldBe true
    }

    // ===== POST_LLM_CALL Hook 接收 response =====

    test("POST_LLM_CALL Hook — 上下文包含 LLM 响应") {
        val llm = mockk<LlmProvider>()
        val toolExec = mockk<ToolExecutor>()
        val hookMgr = spyk(HookManager())
        val token = CancellationToken.create()

        val expectedResponse = CompletionResponse(
            content = "test response",
            stopReason = StopReason.STOP,
            tokenUsage = defaultUsage(),
            model = "gpt-4",
        )

        coEvery { llm.complete(any()) } returns expectedResponse

        val capturedContext = slot<HookContext>()
        coEvery {
            hookMgr.execute(HookTrigger.POST_LLM_CALL, capture(capturedContext))
        } returns HookResult.Continue

        val loop = AgentLoop(llm, toolExec, hookMgr)
        loop.execute(mockAgent(), "Test post hook", testContext, token)

        capturedContext.captured.response shouldBe expectedResponse
        capturedContext.captured.agentId shouldBe "test-agent"
        capturedContext.captured.sessionId shouldBe "session-1"
    }
})
