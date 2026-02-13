package com.everflow.task.api

import com.everflow.core.event.InMemoryEventBus
import com.everflow.task.dependency.DependencyGraph
import com.everflow.task.model.*
import com.everflow.task.queue.PriorityTaskQueue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

/**
 * TaskManager 取消增强属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 cancelTasks 和 cancelAgentTasks 的完整性。
 */
class TaskManagerCancelPropertyTest : FunSpec({

    // ===== 辅助函数 =====

    fun createManager(): DefaultTaskManager {
        val eventBus = InMemoryEventBus()
        return DefaultTaskManager(
            eventBus = eventBus,
            taskQueue = PriorityTaskQueue(),
            dependencyGraph = DependencyGraph(),
        )
    }

    fun definition(name: String = "测试任务") = TaskDefinition(
        name = name,
        description = "属性测试任务",
        priority = TaskPriority.NORMAL,
        dependencies = emptySet(),
    )

    // ===== Property 11: 批量取消完整性 =====
    // **Validates: Requirements 7.3**

    test("Property 11: 批量取消完整性 — 对任意任务 ID 列表，cancelTasks 执行后，列表中所有存在的任务均应处于已取消状态") {
        checkAll(100, Arb.int(1..5)) { taskCount ->
            val manager = createManager()

            // 创建 N 个任务（无依赖，自动入队为 QUEUED）
            val tasks = (1..taskCount).map { i ->
                manager.create(definition(name = "批量取消任务-$i"))
            }
            val taskIds = tasks.map { it.id }

            // 批量取消
            val cancelledTasks = manager.cancelTasks(taskIds, "批量取消测试")

            // 验证：返回的取消任务数量应等于创建的任务数量
            cancelledTasks.size shouldBe taskCount

            // 验证：所有任务均应处于 CANCELLED 状态
            for (taskId in taskIds) {
                val task = manager.get(taskId)!!
                task.state shouldBe TaskState.CANCELLED
            }
        }
    }

    // ===== Property 12: 按 Agent 取消完整性 =====
    // **Validates: Requirements 7.4**

    test("Property 12: 按 Agent 取消完整性 — 对任意 agentId，cancelAgentTasks 执行后，该 Agent 关联的所有任务均应处于已取消状态") {
        checkAll(100, Arb.int(1..3), Arb.int(1..3), Arb.string(6..10)) { agentACount, agentBCount, agentSuffix ->
            val manager = createManager()
            val targetAgentId = "agent-target-$agentSuffix"
            val otherAgentId = "agent-other-$agentSuffix"

            // 创建并分配给目标 Agent 的任务
            val targetTasks = (1..agentACount).map { i ->
                val task = manager.create(definition(name = "目标Agent任务-$i"))
                manager.assign(task.id, targetAgentId)!!
            }

            // 创建并分配给其他 Agent 的任务
            val otherTasks = (1..agentBCount).map { i ->
                val task = manager.create(definition(name = "其他Agent任务-$i"))
                manager.assign(task.id, otherAgentId)!!
            }

            // 按 Agent 取消
            val cancelledTasks = manager.cancelAgentTasks(targetAgentId, "按Agent取消测试")

            // 验证：返回的取消任务数量应等于目标 Agent 的任务数量
            cancelledTasks.size shouldBe agentACount

            // 验证：目标 Agent 的所有任务均应处于 CANCELLED 状态
            for (task in targetTasks) {
                val current = manager.get(task.id)!!
                current.state shouldBe TaskState.CANCELLED
            }

            // 验证：其他 Agent 的任务不受影响，仍为 ASSIGNED 状态
            for (task in otherTasks) {
                val current = manager.get(task.id)!!
                current.state shouldBe TaskState.ASSIGNED
            }
        }
    }
})
