package com.everflow.agent.delegate

import com.everflow.agent.api.AgentFactory
import com.everflow.agent.api.AgentSession
import com.everflow.agent.api.SessionManager
import com.everflow.agent.model.*
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.core.model.TokenUsage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.mockk.*

class DelegationServiceTest : FunSpec({

    val coordinatorSpec = AgentSpec(
        name = "coordinator",
        displayName = "Coordinator",
        role = AgentRole.COORDINATOR,
        model = "gpt-4",
        systemPrompt = "You coordinate.",
        delegateTargets = setOf("developer", "tester"),
    )

    fun createMocks(): Triple<AgentFactory, SessionManager, DefaultDelegationService> {
        val factory = mockk<AgentFactory>()
        val sessionMgr = mockk<SessionManager>()
        return Triple(factory, sessionMgr, DefaultDelegationService(factory, sessionMgr))
    }

    // ===== Req 16.4: 委托权限校验 =====

    test("委托权限 — fromAgent 的 delegateTargets 不包含目标时返回 FAILED") {
        val (factory, _, service) = createMocks()
        every { factory.getSpec("coordinator") } returns coordinatorSpec

        val task = DelegateTask(targetAgent = "unknown-agent", prompt = "Do something")
        val result = service.delegate("coordinator", task)

        result.status shouldBe DelegateStatus.FAILED
        result.error!!.contains("not allowed") shouldBe true
    }

    test("委托权限 — fromAgent 不存在时返回 FAILED") {
        val (factory, _, service) = createMocks()
        every { factory.getSpec("nonexistent") } returns null

        val task = DelegateTask(targetAgent = "developer", prompt = "Do something")
        val result = service.delegate("nonexistent", task)

        result.status shouldBe DelegateStatus.FAILED
    }

    // ===== Req 16.3: 成功委托 =====

    test("成功委托 — 创建会话并等待结果") {
        val (factory, sessionMgr, service) = createMocks()
        every { factory.getSpec("coordinator") } returns coordinatorSpec

        val mockSession = mockk<AgentSession>()
        every { mockSession.sessionId } returns "session-123"
        coEvery { mockSession.await() } returns SessionResult(
            sessionId = "session-123",
            state = SessionState.COMPLETED,
            output = "Task done",
            learnings = listOf("learned something"),
        )
        coEvery { sessionMgr.create(any(), any(), any(), any()) } returns mockSession

        val task = DelegateTask(targetAgent = "developer", prompt = "Write code")
        val result = service.delegate("coordinator", task)

        result.status shouldBe DelegateStatus.COMPLETED
        result.output shouldBe "Task done"
        result.sessionId shouldBe "session-123"
        result.learnings shouldBe listOf("learned something")
    }

    // ===== Req 16.5: 批量并行委托 =====

    test("批量委托 — 并行执行所有委托任务") {
        val (factory, sessionMgr, service) = createMocks()
        every { factory.getSpec("coordinator") } returns coordinatorSpec

        val session1 = mockk<AgentSession>()
        every { session1.sessionId } returns "s1"
        coEvery { session1.await() } returns SessionResult(
            sessionId = "s1", state = SessionState.COMPLETED, output = "result-1",
        )

        val session2 = mockk<AgentSession>()
        every { session2.sessionId } returns "s2"
        coEvery { session2.await() } returns SessionResult(
            sessionId = "s2", state = SessionState.COMPLETED, output = "result-2",
        )

        coEvery { sessionMgr.create(eq("developer"), any(), any(), any()) } returns session1
        coEvery { sessionMgr.create(eq("tester"), any(), any(), any()) } returns session2

        val tasks = listOf(
            DelegateTask(targetAgent = "developer", prompt = "Write code"),
            DelegateTask(targetAgent = "tester", prompt = "Write tests"),
        )

        val results = service.delegateAll("coordinator", tasks)

        results.size shouldBe 2
        results.all { it.status == DelegateStatus.COMPLETED } shouldBe true
    }

    // ===== 超时委托 =====

    test("超时委托 — 使用 timeout 参数调用 await") {
        val (factory, sessionMgr, service) = createMocks()
        every { factory.getSpec("coordinator") } returns coordinatorSpec

        val mockSession = mockk<AgentSession>()
        every { mockSession.sessionId } returns "session-t"
        coEvery { sessionMgr.create(any(), any(), any(), any()) } returns mockSession
        coEvery { sessionMgr.await("session-t", 5000L) } returns SessionResult(
            sessionId = "session-t",
            state = SessionState.TIMEOUT,
            error = "Timed out",
        )

        val task = DelegateTask(targetAgent = "developer", prompt = "Slow task", timeout = 5000L)
        val result = service.delegate("coordinator", task)

        result.status shouldBe DelegateStatus.TIMEOUT
        coVerify { sessionMgr.await("session-t", 5000L) }
    }

    // ===== 异常处理 =====

    test("异常处理 — 会话创建异常时返回 FAILED") {
        val (factory, sessionMgr, service) = createMocks()
        every { factory.getSpec("coordinator") } returns coordinatorSpec
        coEvery { sessionMgr.create(any(), any(), any(), any()) } throws RuntimeException("Connection failed")

        val task = DelegateTask(targetAgent = "developer", prompt = "Do something")
        val result = service.delegate("coordinator", task)

        result.status shouldBe DelegateStatus.FAILED
        result.error shouldBe "Connection failed"
    }
})
