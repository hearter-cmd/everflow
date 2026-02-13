package com.everflow.agent.hook

import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import com.everflow.core.model.ToolCall
import com.everflow.llm.model.CompletionResponse
import com.everflow.llm.model.StopReason
import com.everflow.core.model.TokenUsage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class AgentHooksTest : FunSpec({

    // ===== TodoEnforcerHook =====

    test("TodoEnforcer — 无工具调用且包含未完成 TODO 时返回 Modify") {
        val hook = TodoEnforcerHook()
        val response = CompletionResponse(
            content = "Here is the plan:\n- [ ] Step 1\n- [x] Step 2\n- [ ] Step 3",
            stopReason = StopReason.STOP,
            tokenUsage = TokenUsage(10, 20, 30),
            model = "gpt-4",
        )
        val context = HookContext(
            trigger = HookTrigger.POST_LLM_CALL,
            agentId = "test-agent",
            response = response,
        )

        val result = hook.execute(context)

        result.shouldBeInstanceOf<HookResult.Modify>()
        val reminder = (result as HookResult.Modify).context.metadata["todo_reminder"]
        reminder!!.contains("2") shouldBe true
    }

    test("TodoEnforcer — 无未完成 TODO 时返回 Continue") {
        val hook = TodoEnforcerHook()
        val response = CompletionResponse(
            content = "All done:\n- [x] Step 1\n- [x] Step 2",
            stopReason = StopReason.STOP,
            tokenUsage = TokenUsage(10, 20, 30),
            model = "gpt-4",
        )
        val context = HookContext(
            trigger = HookTrigger.POST_LLM_CALL,
            response = response,
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("TodoEnforcer — 有工具调用时跳过检查") {
        val hook = TodoEnforcerHook()
        val response = CompletionResponse(
            content = "- [ ] TODO item",
            stopReason = StopReason.TOOL_CALL,
            tokenUsage = TokenUsage(10, 20, 30),
            model = "gpt-4",
            toolCalls = listOf(ToolCall(id = "tc-1", name = "tool", argumentsJson = "{}")),
        )
        val context = HookContext(
            trigger = HookTrigger.POST_LLM_CALL,
            response = response,
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("TodoEnforcer — response 非 CompletionResponse 时返回 Continue") {
        val hook = TodoEnforcerHook()
        val context = HookContext(
            trigger = HookTrigger.POST_LLM_CALL,
            response = "not a CompletionResponse",
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("TodoEnforcer — 禁用时返回 Continue") {
        val hook = TodoEnforcerHook(enabled = false)
        val response = CompletionResponse(
            content = "- [ ] uncompleted",
            stopReason = StopReason.STOP,
            tokenUsage = TokenUsage(10, 20, 30),
            model = "gpt-4",
        )
        val context = HookContext(
            trigger = HookTrigger.POST_LLM_CALL,
            response = response,
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    // ===== SafetyHook =====

    test("SafetyHook — 检测 rm -rf / 返回 Abort") {
        val hook = SafetyHook()
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            agentId = "test-agent",
            toolCall = ToolCall(id = "tc-1", name = "bash", argumentsJson = """{"command":"rm -rf /"}"""),
        )

        val result = hook.execute(context)
        result.shouldBeInstanceOf<HookResult.Abort>()
        (result as HookResult.Abort).reason.contains("递归删除根目录") shouldBe true
    }

    test("SafetyHook — 检测 DROP DATABASE 返回 Abort") {
        val hook = SafetyHook()
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            toolCall = ToolCall(id = "tc-1", name = "sql", argumentsJson = """{"query":"DROP DATABASE production"}"""),
        )

        val result = hook.execute(context)
        result.shouldBeInstanceOf<HookResult.Abort>()
    }

    test("SafetyHook — 检测 fork bomb 返回 Abort") {
        val hook = SafetyHook()
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            toolCall = ToolCall(id = "tc-1", name = "bash", argumentsJson = """{"cmd":":(){ :|:& };:"}"""),
        )

        val result = hook.execute(context)
        result.shouldBeInstanceOf<HookResult.Abort>()
    }

    test("SafetyHook — 检测 /etc/shadow 访问返回 Abort") {
        val hook = SafetyHook()
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            toolCall = ToolCall(id = "tc-1", name = "read_file", argumentsJson = """{"path":"/etc/shadow"}"""),
        )

        val result = hook.execute(context)
        result.shouldBeInstanceOf<HookResult.Abort>()
    }

    test("SafetyHook — 检测 ~/.ssh/ 访问返回 Abort") {
        val hook = SafetyHook()
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            toolCall = ToolCall(id = "tc-1", name = "read_file", argumentsJson = """{"path":"~/.ssh/id_rsa"}"""),
        )

        val result = hook.execute(context)
        result.shouldBeInstanceOf<HookResult.Abort>()
    }

    test("SafetyHook — 安全操作返回 Continue") {
        val hook = SafetyHook()
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            toolCall = ToolCall(id = "tc-1", name = "read_file", argumentsJson = """{"path":"src/main.kt"}"""),
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("SafetyHook — 无 toolCall 时返回 Continue") {
        val hook = SafetyHook()
        val context = HookContext(trigger = HookTrigger.PRE_TOOL_USE)

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("SafetyHook — 禁用时返回 Continue") {
        val hook = SafetyHook(enabled = false)
        val context = HookContext(
            trigger = HookTrigger.PRE_TOOL_USE,
            toolCall = ToolCall(id = "tc-1", name = "bash", argumentsJson = """{"command":"rm -rf /"}"""),
        )

        hook.execute(context) shouldBe HookResult.Continue
    }
})
