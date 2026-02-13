package com.everflow.task.cleanup

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import java.util.concurrent.CopyOnWriteArrayList

/**
 * CleanupManager 属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 CleanupManager 的逆序执行不变量。
 */
class CleanupManagerPropertyTest : FunSpec({

    // ===== Property 9: CleanupManager 逆序执行 =====
    // Feature: everflow-phase2-advanced, Property 9: CleanupManager 逆序执行
    // **Validates: Requirements 5.1, 5.2**

    test("Property 9: CleanupManager 逆序执行 — 按顺序注册的 N 个清理回调，cleanup 执行时回调的调用顺序应与注册顺序完全相反") {
        checkAll(100, Arb.list(Arb.int(0..10000), range = 1..20)) { identifiers ->
            val manager = CleanupManager()
            val taskId = "task-cleanup-test"
            val executionOrder = CopyOnWriteArrayList<Int>()

            // 按顺序注册回调，每个回调记录自己的标识符
            for (id in identifiers) {
                manager.registerCleanup(taskId) {
                    executionOrder.add(id)
                }
            }

            // 执行清理
            manager.cleanup(taskId)

            // 验证：执行顺序应与注册顺序完全相反
            executionOrder shouldBe identifiers.reversed()
        }
    }
})
