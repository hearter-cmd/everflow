package com.everflow.task.api

import com.everflow.core.event.EventBus
import com.everflow.task.dependency.DependencyGraph
import com.everflow.task.model.*
import com.everflow.task.queue.PriorityTaskQueue
import com.everflow.task.state.TaskStateMachine
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.mockk.coEvery
import io.mockk.mockk

class DefaultTaskManagerTest : FunSpec({

    // ===== 辅助函数 =====

    fun createEventBus(): EventBus {
        val bus = mockk<EventBus>(relaxed = true)
        coEvery { bus.publish(any()) } returns Unit
        return bus
    }

    fun createManager(
        eventBus: EventBus = createEventBus(),
        taskQueue: TaskQueue = PriorityTaskQueue(),
        dependencyGraph: DependencyGraph = DependencyGraph(),
    ) = DefaultTaskManager(eventBus, taskQueue, dependencyGraph)

    fun definition(
        name: String = "测试任务",
        description: String = "描述",
        priority: TaskPriority = TaskPriority.NORMAL,
        dependencies: Set<String> = emptySet(),
        maxRetries: Int = 0,
    ) = TaskDefinition(
        name = name,
        description = description,
        priority = priority,
        dependencies = dependencies,
        maxRetries = maxRetries,
    )

    // ===== 单元测试 =====

    test("create — 无依赖任务自动入队为 QUEUED 状态") {
        val queue = PriorityTaskQueue()
        val manager = createManager(taskQueue = queue)
        val task = manager.create(definition())

        task.state shouldBe TaskState.QUEUED
        queue.isEmpty() shouldBe false
        queue.peek()!!.id shouldBe task.id
    }

    test("create — 有依赖任务保持 PENDING 状态") {
        val manager = createManager()
        val task = manager.create(definition(dependencies = setOf("dep-1")))

        task.state shouldBe TaskState.PENDING
    }

    test("get — 返回已创建的任务") {
        val manager = createManager()
        val task = manager.create(definition())

        manager.get(task.id).shouldNotBeNull()
        manager.get(task.id)!!.id shouldBe task.id
    }

    test("get — 不存在的任务返回 null") {
        val manager = createManager()
        manager.get("nonexistent").shouldBeNull()
    }

    test("updateState — 合法转换更新状态") {
        val manager = createManager()
        val task = manager.create(definition())
        // task 已经是 QUEUED，转换到 ASSIGNED
        val updated = manager.updateState(task.id, TaskState.ASSIGNED)

        updated.shouldNotBeNull()
        updated.state shouldBe TaskState.ASSIGNED
    }

    test("updateState — 不存在的任务返回 null") {
        val manager = createManager()
        manager.updateState("nonexistent", TaskState.QUEUED).shouldBeNull()
    }

    test("assign — 转换到 ASSIGNED 并设置 assignedAgent") {
        val manager = createManager()
        val task = manager.create(definition())
        val assigned = manager.assign(task.id, "agent-001")

        assigned.shouldNotBeNull()
        assigned.state shouldBe TaskState.ASSIGNED
        assigned.metadata.assignedAgent shouldBe "agent-001"
    }

    test("complete — Success 转换到 COMPLETED") {
        val manager = createManager()
        val task = manager.create(definition())
        // QUEUED → ASSIGNED → RUNNING → COMPLETED
        manager.updateState(task.id, TaskState.ASSIGNED)
        manager.updateState(task.id, TaskState.RUNNING)

        val result = TaskResult.Success(taskId = task.id, duration = 100, output = "done")
        val completed = manager.complete(task.id, result)

        completed.shouldNotBeNull()
        completed.state shouldBe TaskState.COMPLETED
    }

    test("complete — Failure 转换到 FAILED") {
        val manager = createManager()
        val task = manager.create(definition())
        manager.updateState(task.id, TaskState.ASSIGNED)
        manager.updateState(task.id, TaskState.RUNNING)

        val result = TaskResult.Failure(taskId = task.id, duration = 100, error = "boom")
        val failed = manager.complete(task.id, result)

        failed.shouldNotBeNull()
        failed.state shouldBe TaskState.FAILED
    }

    test("complete — Cancelled 转换到 CANCELLED") {
        val manager = createManager()
        val task = manager.create(definition())
        manager.updateState(task.id, TaskState.ASSIGNED)
        manager.updateState(task.id, TaskState.RUNNING)

        val result = TaskResult.Cancelled(taskId = task.id, duration = 100, reason = "user cancelled")
        val cancelled = manager.complete(task.id, result)

        cancelled.shouldNotBeNull()
        cancelled.state shouldBe TaskState.CANCELLED
    }

    test("cancel — 转换到 CANCELLED") {
        val manager = createManager()
        val task = manager.create(definition())
        val cancelled = manager.cancel(task.id, "不再需要")

        cancelled.shouldNotBeNull()
        cancelled.state shouldBe TaskState.CANCELLED
    }

    test("retry — FAILED 任务且 retryCount < maxRetries 成功重试") {
        val manager = createManager()
        val task = manager.create(definition(maxRetries = 3))
        // QUEUED → ASSIGNED → RUNNING → FAILED
        manager.updateState(task.id, TaskState.ASSIGNED)
        manager.updateState(task.id, TaskState.RUNNING)
        manager.complete(task.id, TaskResult.Failure(taskId = task.id, duration = 100, error = "err"))

        val retried = manager.retry(task.id)

        retried.shouldNotBeNull()
        retried.state shouldBe TaskState.QUEUED
        retried.metadata.retryCount shouldBe 1
    }

    test("retry — retryCount 已达 maxRetries 抛异常") {
        val manager = createManager()
        val task = manager.create(definition(maxRetries = 1))
        // QUEUED → ASSIGNED → RUNNING → FAILED
        manager.updateState(task.id, TaskState.ASSIGNED)
        manager.updateState(task.id, TaskState.RUNNING)
        manager.complete(task.id, TaskResult.Failure(taskId = task.id, duration = 100, error = "err"))

        // 第一次重试成功
        manager.retry(task.id)
        // QUEUED → ASSIGNED → RUNNING → FAILED
        manager.updateState(task.id, TaskState.ASSIGNED)
        manager.updateState(task.id, TaskState.RUNNING)
        manager.complete(task.id, TaskResult.Failure(taskId = task.id, duration = 100, error = "err again"))

        // 第二次重试应失败
        shouldThrow<IllegalStateException> {
            manager.retry(task.id)
        }
    }

    test("retry — 非可重试状态抛异常") {
        val manager = createManager()
        val task = manager.create(definition(maxRetries = 3))
        // task 在 QUEUED 状态，不可重试

        shouldThrow<IllegalStateException> {
            manager.retry(task.id)
        }
    }

    test("query — 按状态过滤") {
        val manager = createManager()
        val t1 = manager.create(definition(name = "任务1"))
        val t2 = manager.create(definition(name = "任务2", dependencies = setOf("dep-x")))

        val queued = manager.query(TaskFilter(states = setOf(TaskState.QUEUED)))
        queued.size shouldBe 1
        queued[0].id shouldBe t1.id

        val pending = manager.query(TaskFilter(states = setOf(TaskState.PENDING)))
        pending.size shouldBe 1
        pending[0].id shouldBe t2.id
    }

    test("query — 按优先级过滤") {
        val manager = createManager()
        manager.create(definition(name = "低优先级", priority = TaskPriority.LOW))
        manager.create(definition(name = "高优先级", priority = TaskPriority.HIGH))

        val high = manager.query(TaskFilter(priorities = setOf(TaskPriority.HIGH)))
        high.size shouldBe 1
        high[0].priority shouldBe TaskPriority.HIGH
    }

    test("query — 空过滤器返回所有任务") {
        val manager = createManager()
        manager.create(definition(name = "任务1"))
        manager.create(definition(name = "任务2"))

        val all = manager.query(TaskFilter())
        all.size shouldBe 2
    }

    // ===== Property 20: TaskManager 创建无依赖任务自动入队 =====
    // **Validates: Requirements 6.2**

    test("Property 20: TaskManager 创建无依赖任务自动入队") {
        val definitionArb = arbitrary {
            val name = "task-${Arb.int(1..10000).bind()}"
            val priority = Arb.enum<TaskPriority>().bind()
            TaskDefinition(
                name = name,
                description = "自动生成的任务",
                priority = priority,
                dependencies = emptySet(),
            )
        }

        checkAll(100, definitionArb) { def ->
            val queue = PriorityTaskQueue()
            val manager = createManager(taskQueue = queue)
            val task = manager.create(def)

            // 无依赖任务应自动入队为 QUEUED 状态
            task.state shouldBe TaskState.QUEUED
            manager.get(task.id).shouldNotBeNull()
            manager.get(task.id)!!.state shouldBe TaskState.QUEUED

            // 队列中应有该任务
            queue.isEmpty() shouldBe false
        }
    }

    // ===== Property 21: TaskManager 完成任务触发依赖检查 =====
    // **Validates: Requirements 6.5**

    test("Property 21: TaskManager 完成任务触发依赖检查") {
        val depCountArb = Arb.int(1..5)

        checkAll(100, depCountArb) { depCount ->
            val queue = PriorityTaskQueue()
            val graph = DependencyGraph()
            val manager = createManager(taskQueue = queue, dependencyGraph = graph)

            // 创建 depCount 个前驱任务（无依赖，自动入队）
            val predecessors = (1..depCount).map { i ->
                manager.create(definition(name = "前驱-$i"))
            }

            // 创建依赖所有前驱的后继任务
            val depIds = predecessors.map { it.id }.toSet()
            val dependent = manager.create(definition(name = "后继任务", dependencies = depIds))

            // 后继任务应为 PENDING
            dependent.state shouldBe TaskState.PENDING

            // 清空队列中的前驱任务
            repeat(depCount) { queue.dequeue() }

            // 逐个完成前驱任务
            for ((index, pred) in predecessors.withIndex()) {
                manager.updateState(pred.id, TaskState.ASSIGNED)
                manager.updateState(pred.id, TaskState.RUNNING)
                manager.complete(
                    pred.id,
                    TaskResult.Success(taskId = pred.id, duration = 100, output = "done"),
                )

                val dependentNow = manager.get(dependent.id)!!
                if (index < depCount - 1) {
                    // 还有未完成的依赖，后继应保持 PENDING
                    dependentNow.state shouldBe TaskState.PENDING
                } else {
                    // 所有依赖完成，后继应被入队为 QUEUED
                    dependentNow.state shouldBe TaskState.QUEUED
                }
            }
        }
    }
})
