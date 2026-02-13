package com.everflow.agent.session

import com.everflow.agent.api.Agent
import com.everflow.agent.api.AgentFactory
import com.everflow.agent.executor.AgentExecutor
import com.everflow.agent.model.*
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.model.TokenUsage
import com.everflow.task.cancel.CancellationToken
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.*
import kotlinx.coroutines.*

class DefaultSessionManagerTest : FunSpec({

    val testSpec = AgentSpec(
        name = "test-agent",
        displayName = "Test Agent",
        role = AgentRole.EXECUTOR,
        model = "gpt-4",
        systemPrompt = "You are a test agent.",
    )

    fun mockAgent(): Agent {
        val agent = mockk<Agent>()
        every { agent.spec } returns testSpec
        every { agent.state } returns AgentState.IDLE
        return agent
    }

    fun createManager(
        executor: AgentExecutor = mockk(),
        agent: Agent = mockAgent(),
    ): DefaultSessionManager {
        val factory = mockk<AgentFactory>()
        every { factory.createByName("test-agent") } returns agent
        every { factory.getSpec("test-agent") } returns testSpec
        return DefaultSessionManager(factory, executor)
    }

    // ===== Req 14.5: 会话创建 =====

    test("create — 创建会话并返回 AgentSession") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } returns
            AgentResult.Success(content = "Hello", usage = TokenUsage(10, 20, 30))

        val manager = createManager(executor)
        val session = manager.create("test-agent", "Say hello")

        session.sessionId shouldNotBe null
        session.sessionId.startsWith("session_") shouldBe true

        // 等待异步执行完成
        delay(300)
        val result = manager.await(session.sessionId)
        result.state shouldBe SessionState.COMPLETED
        result.output shouldBe "Hello"
    }

    // ===== Req 14.6: spawn 异步执行 =====

    test("spawn — 异步创建会话并立即返回 sessionId") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(100)
            AgentResult.Success(content = "Done")
        }

        val manager = createManager(executor)
        val sessionId = manager.spawn("test-agent", "Do work")

        sessionId shouldNotBe null
        sessionId.startsWith("session_") shouldBe true

        // 等待异步执行完成
        delay(300)
    }

    test("spawn — 带回调时完成后调用回调") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } returns
            AgentResult.Success(content = "Result")

        val manager = createManager(executor)
        var callbackResult: SessionResult? = null

        manager.spawn("test-agent", "Do work") { result ->
            callbackResult = result
        }

        // 等待异步执行和回调
        delay(500)
        callbackResult shouldNotBe null
        callbackResult!!.state shouldBe SessionState.COMPLETED
    }

    // ===== Req 14.5: get 和 listActive =====

    test("get — 获取已创建的会话") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(500)
            AgentResult.Success(content = "Done")
        }

        val manager = createManager(executor)
        val session = manager.create("test-agent", "Task")
        val retrieved = manager.get(session.sessionId)

        retrieved shouldNotBe null
        retrieved!!.sessionId shouldBe session.sessionId

        delay(600)
    }

    test("get — 不存在的会话返回 null") {
        val manager = createManager()
        manager.get("nonexistent") shouldBe null
    }

    test("listActive — 返回活跃会话") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(1000)
            AgentResult.Success(content = "Done")
        }

        val manager = createManager(executor)
        manager.create("test-agent", "Task 1")

        delay(50)
        val active = manager.listActive()
        active.size shouldBe 1

        delay(1100)
    }

    // ===== Req 14.5: send =====

    test("send — 向不存在的会话发送消息返回 Error") {
        val manager = createManager()
        val result = manager.send("nonexistent", "Hello")

        result.shouldBeInstanceOf<AgentResult.Error>()
        (result as AgentResult.Error).code shouldBe "NOT_FOUND"
    }

    // ===== Req 14.5: await with timeout =====

    test("await — 超时时返回 TIMEOUT 状态") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(5000)
            AgentResult.Success(content = "Done")
        }

        val manager = createManager(executor)
        val session = manager.create("test-agent", "Slow task")

        val result = manager.await(session.sessionId, timeout = 100)
        result.state shouldBe SessionState.TIMEOUT
    }

    test("await — 不存在的会话返回 FAILED") {
        val manager = createManager()
        val result = manager.await("nonexistent")
        result.state shouldBe SessionState.FAILED
    }

    // ===== Req 14.7: close =====

    test("close — 关闭运行中的会话") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(5000)
            AgentResult.Success(content = "Done")
        }

        val manager = createManager(executor)
        val session = manager.create("test-agent", "Long task")

        delay(50)
        manager.close(session.sessionId)
        manager.get(session.sessionId) shouldBe null
    }

    test("closeAll — 关闭所有会话") {
        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(5000)
            AgentResult.Success(content = "Done")
        }

        val manager = createManager(executor)
        manager.create("test-agent", "Task 1")
        manager.create("test-agent", "Task 2")

        delay(50)
        manager.closeAll()
        manager.listActive().size shouldBe 0
    }
})
