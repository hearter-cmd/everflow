package com.everflow.core.event

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class EventBusTest : FunSpec({

    lateinit var eventBus: InMemoryEventBus

    beforeEach {
        eventBus = InMemoryEventBus()
    }

    test("publish 应通知类型化订阅者") {
        var received: AgentStartedEvent? = null

        eventBus.subscribe(AgentStartedEvent::class, EventHandler { received = it })

        val event = AgentStartedEvent(agentId = "agent_1", agentName = "Developer")
        eventBus.publish(event)

        received shouldBe event
    }

    test("publish 应通知全局订阅者") {
        var received: Event? = null

        eventBus.subscribeAll(EventHandler { received = it })

        val event = TaskCreatedEvent(taskId = "task_1", taskType = "coding")
        eventBus.publish(event)

        received shouldBe event
    }

    test("subscribe 应只接收匹配类型的事件") {
        var agentCount = 0
        var taskCount = 0

        eventBus.subscribe(AgentStartedEvent::class, EventHandler { agentCount++ })
        eventBus.subscribe(TaskCreatedEvent::class, EventHandler { taskCount++ })

        eventBus.publish(AgentStartedEvent(agentId = "a1", agentName = "Dev"))
        eventBus.publish(TaskCreatedEvent(taskId = "t1", taskType = "code"))
        eventBus.publish(AgentStartedEvent(agentId = "a2", agentName = "Test"))

        agentCount shouldBe 2
        taskCount shouldBe 1
    }

    test("unsubscribe 应移除订阅者") {
        var count = 0
        val handler = EventHandler<AgentStartedEvent> { count++ }

        eventBus.subscribe(AgentStartedEvent::class, handler)
        eventBus.publish(AgentStartedEvent(agentId = "a1", agentName = "Dev"))
        count shouldBe 1

        eventBus.unsubscribe(AgentStartedEvent::class, handler)
        eventBus.publish(AgentStartedEvent(agentId = "a2", agentName = "Test"))
        count shouldBe 1
    }

    test("asFlow 应返回指定类型的事件流") {
        val deferred = async {
            withTimeout(1000) {
                eventBus.asFlow(AgentStartedEvent::class).first()
            }
        }

        // 发布事件
        launch {
            eventBus.publish(AgentStartedEvent(agentId = "a1", agentName = "Dev"))
        }

        val event = deferred.await()
        event.agentId shouldBe "a1"
    }

    test("subscriberCount 应返回正确的订阅者数量") {
        eventBus.subscriberCount() shouldBe 0

        eventBus.subscribe(AgentStartedEvent::class, EventHandler { })
        eventBus.subscriberCount() shouldBe 1

        eventBus.subscribeAll(EventHandler { })
        eventBus.subscriberCount() shouldBe 2
    }

    test("handler 异常不应中断其他 handler") {
        var secondHandlerCalled = false

        eventBus.subscribe(AgentStartedEvent::class, EventHandler { throw RuntimeException("boom") })
        eventBus.subscribe(AgentStartedEvent::class, EventHandler { secondHandlerCalled = true })

        eventBus.publish(AgentStartedEvent(agentId = "a1", agentName = "Dev"))

        secondHandlerCalled shouldBe true
    }

    test("多个全局 handler 应全部被调用") {
        var count = 0

        eventBus.subscribeAll(EventHandler { count++ })
        eventBus.subscribeAll(EventHandler { count++ })
        eventBus.subscribeAll(EventHandler { count++ })

        eventBus.publish(GenericEvent(eventType = "test.event"))

        count shouldBe 3
    }

    test("clear 应移除所有订阅者") {
        eventBus.subscribe(AgentStartedEvent::class, EventHandler { })
        eventBus.subscribeAll(EventHandler { })

        eventBus.clear()
        eventBus.subscriberCount() shouldBe 0
    }

    test("inline subscribe 扩展函数应正确工作") {
        var received = false

        eventBus.subscribe<TaskCompletedEvent>(EventHandler { received = true })

        eventBus.publish(TaskCompletedEvent(taskId = "t1", success = true, durationMs = 1000))

        received shouldBe true
    }
})
