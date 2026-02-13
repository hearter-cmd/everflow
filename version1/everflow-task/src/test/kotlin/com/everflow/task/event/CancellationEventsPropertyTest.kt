package com.everflow.task.event

import com.everflow.core.event.Event
import com.everflow.core.event.EventHandler
import com.everflow.core.event.InMemoryEventBus
import com.everflow.task.api.DefaultTaskManager
import com.everflow.task.dependency.DependencyGraph
import com.everflow.task.hierarchy.TaskHierarchy
import com.everflow.task.cleanup.CleanupManager
import com.everflow.task.model.TaskDefinition
import com.everflow.task.model.TaskPriority
import com.everflow.task.queue.PriorityTaskQueue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveAtLeastSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

// Feature: everflow-phase2-advanced, Property 13: 取消事件发布一致性

/**
 * 取消事件属性测试
 *
 * **Validates: Requirements 9.1, 9.2**
 */
class CancellationEventsPropertyTest : FunSpec({

    test("Property 13: 取消事件发布一致性 — 对任意成功的取消操作，EventBus 应发布 CancellationRequestedEvent 和 TaskCancelledEvent，且两个事件的 taskId 一致") {
        // Feature: everflow-phase2-advanced, Property 13: 取消事件发布一致性
        checkAll(100, Arb.string(3..10), Arb.boolean()) { reasonSuffix, useGraceful ->
            val eventBus = InMemoryEventBus()
            val publishedEvents = mutableListOf<Event>()

            // 收集所有发布的事件
            eventBus.subscribeAll(EventHandler { event ->
                synchronized(publishedEvents) {
                    publishedEvents.add(event)
                }
            })

            val manager = DefaultTaskManager(
                eventBus = eventBus,
                taskQueue = PriorityTaskQueue(),
                dependencyGraph = DependencyGraph(),
                hierarchy = TaskHierarchy(),
                cleanupManager = CleanupManager(),
            )

            val definition = TaskDefinition(
                name = "取消事件测试任务",
                description = "属性测试",
                priority = TaskPriority.NORMAL,
                dependencies = emptySet(),
            )

            val task = manager.create(definition)
            val reason = "取消原因-$reasonSuffix"

            // 随机选择优雅取消或强制取消
            if (useGraceful) {
                manager.gracefulCancel(task.id, reason)
            } else {
                manager.forceCancel(task.id, reason)
            }

            // 验证：应存在至少一个 CancellationRequestedEvent
            val requestedEvents = publishedEvents.filterIsInstance<CancellationRequestedEvent>()
                .filter { it.taskId == task.id }
            requestedEvents shouldHaveAtLeastSize 1

            // 验证：应存在至少一个 TaskCancelledEvent
            val cancelledEvents = publishedEvents.filterIsInstance<TaskCancelledEvent>()
                .filter { it.taskId == task.id }
            cancelledEvents shouldHaveAtLeastSize 1

            // 验证：CancellationRequestedEvent 和 TaskCancelledEvent 的 taskId 一致
            val requestedEvent = requestedEvents.first()
            val cancelledEvent = cancelledEvents.first()
            requestedEvent.taskId shouldBe cancelledEvent.taskId
            requestedEvent.taskId shouldBe task.id

            // 验证：事件的 reason 不为空
            requestedEvent.reason shouldNotBe null
            cancelledEvent.reason shouldNotBe null

            // 验证：CancellationRequestedEvent 应在 TaskCancelledEvent 之前发布
            val requestedIndex = publishedEvents.indexOf(requestedEvent)
            val cancelledIndex = publishedEvents.indexOf(cancelledEvent)
            (requestedIndex < cancelledIndex) shouldBe true
        }
    }
})
