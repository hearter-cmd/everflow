package com.everflow.agent.event

import com.everflow.agent.api.Agent
import com.everflow.agent.api.AgentFactory
import com.everflow.agent.executor.AgentExecutor
import com.everflow.agent.model.*
import com.everflow.agent.session.DefaultSessionManager
import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.agent.spec.AgentState
import com.everflow.core.event.Event
import com.everflow.core.event.InMemoryEventBus
import com.everflow.core.model.Metadata
import com.everflow.core.model.TokenUsage
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.*
import kotlinx.coroutines.*
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 会话事件单元测试
 *
 * 验证会话事件数据类的字段正确性、默认值和 data class 行为，
 * 以及 DefaultSessionManager 在会话生命周期各阶段正确发布事件。
 * Validates: Requirements 16.1, 16.2, 16.3, 16.4
 */
class SessionEventsTest : FunSpec({

    // ===== 数据类字段测试 =====

    // Req 16.1: SessionCreatedEvent 字段
    test("SessionCreatedEvent 包含正确的 sessionId 和 agentName") {
        val event = SessionCreatedEvent(sessionId = "session_abc123", agentName = "my-agent")
        event.sessionId shouldBe "session_abc123"
        event.agentName shouldBe "my-agent"
    }

    // Req 16.2: SessionStartedEvent 字段
    test("SessionStartedEvent 包含正确的 sessionId") {
        val event = SessionStartedEvent(sessionId = "session_xyz789")
        event.sessionId shouldBe "session_xyz789"
    }

    // Req 16.3: SessionCompletedEvent 字段
    test("SessionCompletedEvent 包含正确的 sessionId 和 result") {
        val event = SessionCompletedEvent(sessionId = "session_done", result = "Task completed successfully")
        event.sessionId shouldBe "session_done"
        event.result shouldBe "Task completed successfully"
    }

    // Req 16.4: SessionFailedEvent 字段
    test("SessionFailedEvent 包含正确的 sessionId 和 error") {
        val event = SessionFailedEvent(sessionId = "session_err", error = "Connection timeout")
        event.sessionId shouldBe "session_err"
        event.error shouldBe "Connection timeout"
    }

    // ===== 默认值测试 =====

    test("SessionCreatedEvent 默认值正确设置") {
        val before = Instant.now()
        val event = SessionCreatedEvent(sessionId = "s1", agentName = "agent1")
        val after = Instant.now()

        event.source shouldBe "session"
        event.eventId shouldStartWith "evt_"
        event.metadata shouldBe Metadata.EMPTY
        event.timestamp shouldNotBe null
        (event.timestamp >= before && event.timestamp <= after) shouldBe true
        event.eventType shouldBe "SessionCreatedEvent"
    }

    test("SessionStartedEvent 默认值正确设置") {
        val event = SessionStartedEvent(sessionId = "s2")
        event.source shouldBe "session"
        event.eventId shouldStartWith "evt_"
        event.metadata shouldBe Metadata.EMPTY
        event.eventType shouldBe "SessionStartedEvent"
    }

    test("SessionCompletedEvent 默认值正确设置") {
        val event = SessionCompletedEvent(sessionId = "s3", result = "ok")
        event.source shouldBe "session"
        event.eventId shouldStartWith "evt_"
        event.metadata shouldBe Metadata.EMPTY
        event.eventType shouldBe "SessionCompletedEvent"
    }

    test("SessionFailedEvent 默认值正确设置") {
        val event = SessionFailedEvent(sessionId = "s4", error = "fail")
        event.source shouldBe "session"
        event.eventId shouldStartWith "evt_"
        event.metadata shouldBe Metadata.EMPTY
        event.eventType shouldBe "SessionFailedEvent"
    }

    // ===== data class 行为测试 =====

    test("SessionCreatedEvent data class equality 和 copy 正确") {
        val ts = Instant.now()
        val event1 = SessionCreatedEvent(
            sessionId = "s1", agentName = "a1",
            eventId = "evt_fixed", timestamp = ts,
        )
        val event2 = SessionCreatedEvent(
            sessionId = "s1", agentName = "a1",
            eventId = "evt_fixed", timestamp = ts,
        )
        event1 shouldBe event2

        val copied = event1.copy(agentName = "a2")
        copied.agentName shouldBe "a2"
        copied.sessionId shouldBe "s1"
        copied.eventId shouldBe "evt_fixed"
    }

    test("SessionCompletedEvent copy 保留其他字段") {
        val ts = Instant.now()
        val event = SessionCompletedEvent(
            sessionId = "s1", result = "done",
            eventId = "evt_fixed", timestamp = ts,
        )
        val copied = event.copy(result = "updated")
        copied.result shouldBe "updated"
        copied.sessionId shouldBe "s1"
        copied.eventId shouldBe "evt_fixed"
        copied.timestamp shouldBe ts
    }

    test("不同 eventId 的事件不相等") {
        val ts = Instant.now()
        val event1 = SessionStartedEvent(sessionId = "s1", eventId = "evt_1", timestamp = ts)
        val event2 = SessionStartedEvent(sessionId = "s1", eventId = "evt_2", timestamp = ts)
        (event1 == event2) shouldBe false
    }

    test("SessionFailedEvent toString 包含关键字段") {
        val event = SessionFailedEvent(sessionId = "s1", error = "timeout")
        val str = event.toString()
        str.contains("s1") shouldBe true
        str.contains("timeout") shouldBe true
    }

    // ===== 集成测试: DefaultSessionManager 事件发布 =====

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

    fun createManagerWithEventBus(
        executor: AgentExecutor,
        eventBus: InMemoryEventBus,
        agent: Agent = mockAgent(),
    ): DefaultSessionManager {
        val factory = mockk<AgentFactory>()
        every { factory.createByName("test-agent") } returns agent
        every { factory.getSpec("test-agent") } returns testSpec
        return DefaultSessionManager(
            agentFactory = factory,
            executor = executor,
            eventBus = eventBus,
        )
    }

    // ===== Req 16.1: SessionCreatedEvent =====

    test("会话创建时发布 SessionCreatedEvent") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(200)
            AgentResult.Success(content = "OK")
        }

        val manager = createManagerWithEventBus(executor, eventBus)
        manager.create("test-agent", "Hello")

        // SessionCreatedEvent 在 create 返回前同步发布
        delay(50)
        val createdEvents = events.filterIsInstance<SessionCreatedEvent>()
        createdEvents shouldHaveSize 1
        createdEvents[0].agentName shouldBe "test-agent"
        createdEvents[0].sessionId.isNotBlank() shouldBe true

        delay(300)
    }

    // ===== Req 16.2: SessionStartedEvent =====

    test("会话开始执行时发布 SessionStartedEvent") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } coAnswers {
            delay(200)
            AgentResult.Success(content = "Done")
        }

        val manager = createManagerWithEventBus(executor, eventBus)
        manager.create("test-agent", "Task")

        delay(100)
        val startedEvents = events.filterIsInstance<SessionStartedEvent>()
        startedEvents shouldHaveSize 1
        startedEvents[0].sessionId.isNotBlank() shouldBe true

        delay(300)
    }

    // ===== Req 16.3: SessionCompletedEvent =====

    test("会话成功完成时发布 SessionCompletedEvent") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } returns
            AgentResult.Success(content = "Result text", usage = TokenUsage(10, 20, 30))

        val manager = createManagerWithEventBus(executor, eventBus)
        manager.create("test-agent", "Complete this")

        delay(500)
        val completedEvents = events.filterIsInstance<SessionCompletedEvent>()
        completedEvents shouldHaveSize 1
        completedEvents[0].result shouldBe "Result text"
        completedEvents[0].sessionId.isNotBlank() shouldBe true
    }

    // ===== Req 16.4: SessionFailedEvent =====

    test("会话执行失败时发布 SessionFailedEvent") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } throws
            RuntimeException("Something went wrong")

        val manager = createManagerWithEventBus(executor, eventBus)
        manager.create("test-agent", "Fail task")

        delay(500)
        val failedEvents = events.filterIsInstance<SessionFailedEvent>()
        failedEvents shouldHaveSize 1
        failedEvents[0].error shouldBe "Something went wrong"
        failedEvents[0].sessionId.isNotBlank() shouldBe true
    }

    // ===== 事件字段正确性 =====

    test("事件包含正确的 sessionId 和其他字段") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } returns
            AgentResult.Success(content = "OK")

        val manager = createManagerWithEventBus(executor, eventBus)
        val session = manager.create("test-agent", "Check fields")
        val sessionId = session.sessionId

        delay(500)

        // 所有事件的 sessionId 应一致
        val createdEvent = events.filterIsInstance<SessionCreatedEvent>().first()
        val startedEvent = events.filterIsInstance<SessionStartedEvent>().first()
        val completedEvent = events.filterIsInstance<SessionCompletedEvent>().first()

        createdEvent.sessionId shouldBe sessionId
        createdEvent.agentName shouldBe "test-agent"
        createdEvent.source shouldBe "session"

        startedEvent.sessionId shouldBe sessionId
        startedEvent.source shouldBe "session"

        completedEvent.sessionId shouldBe sessionId
        completedEvent.result shouldBe "OK"
        completedEvent.source shouldBe "session"
    }

    // ===== 事件发布顺序 =====

    test("成功场景事件按 Created → Started → Completed 顺序发布") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } returns
            AgentResult.Success(content = "Done")

        val manager = createManagerWithEventBus(executor, eventBus)
        manager.create("test-agent", "Order test")

        delay(500)

        val sessionEvents = events.filter {
            it is SessionCreatedEvent || it is SessionStartedEvent || it is SessionCompletedEvent
        }
        sessionEvents shouldHaveSize 3
        sessionEvents[0].shouldBeInstanceOf<SessionCreatedEvent>()
        sessionEvents[1].shouldBeInstanceOf<SessionStartedEvent>()
        sessionEvents[2].shouldBeInstanceOf<SessionCompletedEvent>()
    }

    test("失败场景事件按 Created → Started → Failed 顺序发布") {
        val eventBus = InMemoryEventBus()
        val events = CopyOnWriteArrayList<Event>()
        eventBus.subscribeAll { events.add(it) }

        val executor = mockk<AgentExecutor>()
        coEvery { executor.execute(any(), any(), any(), any()) } throws
            RuntimeException("Boom")

        val manager = createManagerWithEventBus(executor, eventBus)
        manager.create("test-agent", "Fail order test")

        delay(500)

        val sessionEvents = events.filter {
            it is SessionCreatedEvent || it is SessionStartedEvent || it is SessionFailedEvent
        }
        sessionEvents shouldHaveSize 3
        sessionEvents[0].shouldBeInstanceOf<SessionCreatedEvent>()
        sessionEvents[1].shouldBeInstanceOf<SessionStartedEvent>()
        sessionEvents[2].shouldBeInstanceOf<SessionFailedEvent>()
    }
})
