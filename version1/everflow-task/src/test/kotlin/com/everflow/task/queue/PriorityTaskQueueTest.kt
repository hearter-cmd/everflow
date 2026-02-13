package com.everflow.task.queue

import com.everflow.task.model.Task
import com.everflow.task.model.TaskPriority
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import java.time.Instant

class PriorityTaskQueueTest : FunSpec({

    // ===== 辅助函数 =====

    fun createTask(
        id: String = "task_001",
        priority: TaskPriority = TaskPriority.NORMAL,
        createdAt: Instant = Instant.now(),
    ) = Task(
        id = id,
        name = "任务-$id",
        description = "描述",
        priority = priority,
        createdAt = createdAt,
    )

    // ===== 单元测试 =====

    test("enqueue 和 dequeue — 单个任务") {
        val queue = PriorityTaskQueue()
        val task = createTask()
        queue.enqueue(task)
        queue.size() shouldBe 1
        queue.dequeue() shouldBe task
        queue.size() shouldBe 0
    }

    test("dequeue — 按优先级降序出队") {
        val queue = PriorityTaskQueue()
        val low = createTask(id = "low", priority = TaskPriority.LOW)
        val critical = createTask(id = "critical", priority = TaskPriority.CRITICAL)
        val normal = createTask(id = "normal", priority = TaskPriority.NORMAL)

        queue.enqueue(low)
        queue.enqueue(critical)
        queue.enqueue(normal)

        queue.dequeue()!!.id shouldBe "critical"
        queue.dequeue()!!.id shouldBe "normal"
        queue.dequeue()!!.id shouldBe "low"
    }

    test("dequeue — 同优先级按 createdAt 升序出队") {
        val queue = PriorityTaskQueue()
        val base = Instant.parse("2024-01-01T00:00:00Z")
        val older = createTask(id = "older", priority = TaskPriority.HIGH, createdAt = base)
        val newer = createTask(id = "newer", priority = TaskPriority.HIGH, createdAt = base.plusSeconds(10))

        queue.enqueue(newer)
        queue.enqueue(older)

        queue.dequeue()!!.id shouldBe "older"
        queue.dequeue()!!.id shouldBe "newer"
    }

    test("peek — 返回最高优先级任务但不移除") {
        val queue = PriorityTaskQueue()
        val task = createTask(id = "peek-test", priority = TaskPriority.CRITICAL)
        queue.enqueue(task)

        queue.peek()!!.id shouldBe "peek-test"
        queue.size() shouldBe 1
    }

    test("size 和 isEmpty — 正确反映队列状态") {
        val queue = PriorityTaskQueue()
        queue.isEmpty() shouldBe true
        queue.size() shouldBe 0

        queue.enqueue(createTask())
        queue.isEmpty() shouldBe false
        queue.size() shouldBe 1

        queue.dequeue()
        queue.isEmpty() shouldBe true
        queue.size() shouldBe 0
    }

    test("空队列 — dequeue 和 peek 返回 null") {
        val queue = PriorityTaskQueue()
        queue.dequeue().shouldBeNull()
        queue.peek().shouldBeNull()
    }


    // ===== Property 8: PriorityTaskQueue 优先级排序 =====
    // **Validates: Requirements 7.2, 7.3**

    test("Property 8: PriorityTaskQueue 优先级排序 — 不同优先级按降序出队") {
        val taskListArb = arbitrary {
            val baseTime = Instant.parse("2024-01-01T00:00:00Z")
            val count = Arb.int(2..20).bind()
            (1..count).map { i ->
                Task(
                    id = "task_$i",
                    name = "任务-$i",
                    description = "描述",
                    priority = Arb.enum<TaskPriority>().bind(),
                    createdAt = baseTime.plusMillis(i.toLong()),
                )
            }
        }

        checkAll(100, taskListArb) { tasks ->
            val queue = PriorityTaskQueue()
            tasks.forEach { queue.enqueue(it) }

            val dequeued = mutableListOf<Task>()
            while (true) {
                val t = queue.dequeue() ?: break
                dequeued.add(t)
            }

            // 验证出队顺序：优先级降序，同优先级按 createdAt 升序
            for (i in 0 until dequeued.size - 1) {
                val current = dequeued[i]
                val next = dequeued[i + 1]
                if (current.priority.level == next.priority.level) {
                    // 同优先级：createdAt 升序
                    (current.createdAt <= next.createdAt) shouldBe true
                } else {
                    // 不同优先级：level 降序
                    (current.priority.level > next.priority.level) shouldBe true
                }
            }

            // 验证数量一致
            dequeued.size shouldBe tasks.size
        }
    }

    test("Property 8: PriorityTaskQueue 优先级排序 — 同优先级按 createdAt 升序出队") {
        val samePriorityTasksArb = arbitrary {
            val priority = Arb.enum<TaskPriority>().bind()
            val baseTime = Instant.parse("2024-01-01T00:00:00Z")
            val count = Arb.int(2..15).bind()
            (1..count).map { i ->
                Task(
                    id = "task_$i",
                    name = "任务-$i",
                    description = "描述",
                    priority = priority,
                    createdAt = baseTime.plusSeconds(i.toLong() * 10),
                )
            }
        }

        checkAll(100, samePriorityTasksArb) { tasks ->
            val queue = PriorityTaskQueue()
            // 打乱顺序入队
            tasks.shuffled().forEach { queue.enqueue(it) }

            val dequeued = mutableListOf<Task>()
            while (true) {
                val t = queue.dequeue() ?: break
                dequeued.add(t)
            }

            // 同优先级应按 createdAt 升序
            for (i in 0 until dequeued.size - 1) {
                (dequeued[i].createdAt <= dequeued[i + 1].createdAt) shouldBe true
            }
        }
    }

    // ===== Property 9: PriorityTaskQueue 空队列返回 null =====
    // **Validates: Requirements 7.4**

    test("Property 9: PriorityTaskQueue 空队列返回 null") {
        val enqueueDequeueCountArb = Arb.int(0..20)

        checkAll(100, enqueueDequeueCountArb) { count ->
            val queue = PriorityTaskQueue()
            val baseTime = Instant.parse("2024-01-01T00:00:00Z")

            // 入队 count 个任务
            repeat(count) { i ->
                queue.enqueue(
                    Task(
                        id = "task_$i",
                        name = "任务-$i",
                        description = "描述",
                        priority = TaskPriority.NORMAL,
                        createdAt = baseTime.plusMillis(i.toLong()),
                    ),
                )
            }

            // 全部出队
            repeat(count) { queue.dequeue() }

            // 空队列：dequeue 和 peek 返回 null
            queue.dequeue().shouldBeNull()
            queue.peek().shouldBeNull()
            queue.isEmpty() shouldBe true
            queue.size() shouldBe 0
        }
    }
})
