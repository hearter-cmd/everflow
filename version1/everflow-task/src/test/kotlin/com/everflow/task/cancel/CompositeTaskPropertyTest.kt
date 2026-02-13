package com.everflow.task.cancel

import com.everflow.task.model.TaskResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

/**
 * CompositeTask 属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 CompositeTask 的取消级联不变量。
 */
class CompositeTaskPropertyTest : FunSpec({

    // ===== 生成器 =====

    val reasonArb: Arb<CancellationReason> = arbitrary {
        when (Arb.int(0..5).bind()) {
            0 -> CancellationReason.UserRequested
            1 -> CancellationReason.Timeout
            2 -> CancellationReason.ParentCancelled
            3 -> CancellationReason.SystemShutdown
            4 -> CancellationReason.ResourceExhausted
            else -> CancellationReason.Custom("custom-${Arb.string(1..10).bind()}")
        }
    }

    val taskIdArb: Arb<String> = arbitrary {
        "task-${Arb.string(1..20).bind()}"
    }

    val childCountArb: Arb<Int> = Arb.int(1..10)

    // ===== Property 4: CompositeTask 取消级联 =====
    // Feature: everflow-phase2-advanced, Property 4: CompositeTask 取消级联
    // **Validates: Requirements 2.3**

    test("Property 4: CompositeTask 取消级联 — 取消父任务后所有子令牌均处于已取消状态") {
        checkAll(100, taskIdArb, childCountArb, reasonArb) { taskId, childCount, reason ->
            val parentToken = CancellationToken.create()

            // Concrete CompositeTask subclass that exposes createChildToken for testing
            val compositeTask = object : CompositeTask(taskId, parentToken) {
                val childTokens = mutableListOf<CancellationToken>()

                fun createChildren(count: Int) {
                    repeat(count) {
                        childTokens.add(createChildToken())
                    }
                }

                override suspend fun doExecute(): TaskResult {
                    return TaskResult.Success(taskId = taskId, duration = 0L, output = "ok")
                }
            }

            // Create the specified number of child tokens
            compositeTask.createChildren(childCount)

            // Verify none are cancelled before parent cancellation
            compositeTask.childTokens.forEach { childToken ->
                childToken.isCancelled() shouldBe false
            }

            // Cancel the parent token
            parentToken.cancel(reason)

            // All child tokens must now be cancelled
            compositeTask.childTokens.forEach { childToken ->
                childToken.isCancelled() shouldBe true
            }
        }
    }
})
