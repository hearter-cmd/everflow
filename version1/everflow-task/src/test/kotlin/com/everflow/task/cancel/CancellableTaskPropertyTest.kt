package com.everflow.task.cancel

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import com.everflow.task.model.TaskResult
import io.kotest.assertions.throwables.shouldNotThrow
import io.kotest.assertions.throwables.shouldThrow
import kotlinx.coroutines.delay

/** 执行结果场景 */
private enum class ExecutionScenario { SUCCESS, CANCELLED, EXCEPTION }

/**
 * CancellableTask 属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 CancellableTask 的核心不变量。
 */
class CancellableTaskPropertyTest : FunSpec({

    // ===== 生成器 =====

    /** 生成随机 CancellationReason */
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

    /** 生成随机 taskId */
    val taskIdArb: Arb<String> = arbitrary {
        "task-${Arb.string(1..20).bind()}"
    }

    val scenarioArb: Arb<ExecutionScenario> = arbitrary {
        ExecutionScenario.entries[Arb.int(0..2).bind()]
    }

    // ===== Property 1: CancellableTask cleanup 不变量 =====
    // Feature: everflow-phase2-advanced, Property 1: CancellableTask cleanup 不变量
    // **Validates: Requirements 1.3**

    test("Property 1: CancellableTask cleanup 不变量 — execute 完成后 cleanup 必定被调用") {
        checkAll(100, taskIdArb, scenarioArb, reasonArb) { taskId, scenario, reason ->
            val token = CancellationToken.create()
            var cleanupCalled = false

            val task = object : CancellableTask(taskId, token) {
                override suspend fun doExecute(): TaskResult {
                    return when (scenario) {
                        ExecutionScenario.SUCCESS -> TaskResult.Success(
                            taskId = taskId,
                            duration = 0L,
                            output = "ok",
                        )
                        ExecutionScenario.CANCELLED -> throw TaskCancelledException(
                            taskId = taskId,
                            reason = reason,
                        )
                        ExecutionScenario.EXCEPTION -> throw RuntimeException("boom")
                    }
                }

                override suspend fun cleanup() {
                    cleanupCalled = true
                }
            }

            try {
                task.execute()
            } catch (_: RuntimeException) {
                // EXCEPTION scenario propagates through execute
            }

            cleanupCalled shouldBe true
        }
    }

    // ===== Property 2: CancellableTask 取消回调触发 =====
    // Feature: everflow-phase2-advanced, Property 2: CancellableTask 取消回调触发
    // **Validates: Requirements 1.2**

    test("Property 2: CancellableTask 取消回调触发 — 取消导致 TaskCancelledException 时 onCancelled 被调用且传入正确 reason") {
        checkAll(100, taskIdArb, reasonArb) { taskId, reason ->
            val token = CancellationToken.create()
            var onCancelledReason: CancellationReason? = null

            val task = object : CancellableTask(taskId, token) {
                override suspend fun doExecute(): TaskResult {
                    // Simulate cancellation during execution:
                    // The token gets cancelled, and doExecute throws TaskCancelledException
                    throw TaskCancelledException(taskId = taskId, reason = reason)
                }

                override fun onCancelled(reason: CancellationReason) {
                    onCancelledReason = reason
                }
            }

            val result = task.execute()

            // onCancelled must have been called with the correct reason
            onCancelledReason shouldBe reason

            // Result should be Cancelled
            result shouldBe TaskResult.Cancelled(
                taskId = taskId,
                duration = 0L,
                reason = reason.toString(),
            )
        }
    }

    // ===== Property 3: checkCancellation 与 token 状态一致 =====
    // Feature: everflow-phase2-advanced, Property 3: checkCancellation 与 token 状态一致
    // **Validates: Requirements 1.4**

    test("Property 3: checkCancellation 与 token 状态一致 — checkCancellation 抛出异常当且仅当 token 已取消") {
        checkAll(100, taskIdArb, reasonArb, Arb.int(0..1)) { taskId, reason, cancelFlag ->
            val token = CancellationToken.create()
            val shouldCancel = cancelFlag == 1

            // We need to access checkCancellation which is protected.
            // Create a concrete subclass that exposes it.
            var checkResult: Boolean? = null // true = threw, false = did not throw

            val task = object : CancellableTask(taskId, token) {
                override suspend fun doExecute(): TaskResult {
                    // Check cancellation and record whether it threw
                    try {
                        checkCancellation()
                        checkResult = false
                    } catch (e: TaskCancelledException) {
                        checkResult = true
                    }
                    return TaskResult.Success(taskId = taskId, duration = 0L, output = "ok")
                }
            }

            if (shouldCancel) {
                token.cancel(reason)
            }

            try {
                task.execute()
            } catch (_: TaskCancelledException) {
                // If token was already cancelled, addListener triggers immediately
                // which calls onCancellationRequested, but execute still runs doExecute
            }

            // checkCancellation throws iff token is cancelled
            checkResult shouldBe shouldCancel
        }
    }
})
