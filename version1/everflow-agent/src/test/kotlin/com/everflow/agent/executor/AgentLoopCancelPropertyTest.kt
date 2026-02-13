package com.everflow.agent.executor

import com.everflow.agent.api.Agent
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.hook.HookManager
import com.everflow.core.model.TokenUsage
import com.everflow.llm.api.LlmProvider
import com.everflow.llm.model.CompletionResponse
import com.everflow.llm.model.StopReason
import com.everflow.task.cancel.CancellationReason
import com.everflow.task.cancel.CancellationToken
import com.everflow.tools.api.ToolExecutor
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.mockk.*

// Feature: everflow-phase2-advanced, Property 14: AgentLoop 取消检查点

/**
 * AgentLoop 取消检查属性测试
 *
 * **Validates: Requirements 10.1, 10.2**
 */
class AgentLoopCancelPropertyTest : FunSpec({

    // 取消原因生成器（排除 ParentCancelled，因为它是级联取消专用）
    val cancellationReasonArb: Arb<CancellationReason> = Arb.element(
        CancellationReason.UserRequested,
        CancellationReason.Timeout,
        CancellationReason.SystemShutdown,
        CancellationReason.ResourceExhausted,
    )

    fun createAgent(name: String = "test-agent"): Agent {
        val spec = AgentSpec(
            name = name,
            displayName = "Test Agent",
            role = AgentRole.EXECUTOR,
            model = "gpt-4",
            systemPrompt = "You are a test agent.",
        )
        val agent = mockk<Agent>()
        every { agent.spec } returns spec
        every { agent.state } returns AgentState.EXECUTING
        return agent
    }

    test("Property 14: AgentLoop 取消检查点 — 对任意已取消的 CancellationToken，AgentLoop 在下一次 LLM 调用前应中断执行并返回 CANCELLED 错误") {
        // Feature: everflow-phase2-advanced, Property 14: AgentLoop 取消检查点
        checkAll(100, Arb.string(3..20), cancellationReasonArb) { taskText, reason ->
            val llmProvider = mockk<LlmProvider>()
            val toolExecutor = mockk<ToolExecutor>()
            val hookManager = HookManager()

            // 预取消 token
            val token = CancellationToken.create()
            token.cancel(reason)

            val loop = AgentLoop(llmProvider, toolExecutor, hookManager)
            val result = loop.execute(createAgent(), taskText, AgentContext(sessionId = "s-1"), token)

            // 验证：返回 AgentResult.Error，code 为 CANCELLED
            result.shouldBeInstanceOf<AgentResult.Error>()
            result.code shouldBe "CANCELLED"
            result.retryable shouldBe false

            // 验证：LLM 未被调用（取消检查在 LLM 调用前）
            coVerify(exactly = 0) { llmProvider.complete(any()) }

            // 验证：工具执行器未被调用
            coVerify(exactly = 0) { toolExecutor.execute(any(), any(), any()) }
        }
    }
})
