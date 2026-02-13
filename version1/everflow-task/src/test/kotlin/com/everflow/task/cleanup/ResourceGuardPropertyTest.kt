package com.everflow.task.cleanup

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * ResourceGuard 属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 ResourceGuard 的自动清理不变量。
 */
class ResourceGuardPropertyTest : FunSpec({

    // ===== Property 10: ResourceGuard 自动清理 =====
    // Feature: everflow-phase2-advanced, Property 10: ResourceGuard 自动清理
    // **Validates: Requirements 6.1, 6.4**

    test("Property 10: ResourceGuard 自动清理 — 对于任意数量的 Closeable 资源和关联的 ResourceGuard，当 CleanupManager 执行清理时，所有资源的 close 方法必定被调用") {
        checkAll(100, Arb.int(1..5)) { resourceCount ->
            val cleanupManager = CleanupManager()
            val taskId = "task-resource-guard-test"

            // 创建可追踪 close 调用的资源
            val resources = (1..resourceCount).map { TrackableResource() }

            // 为每个资源创建 ResourceGuard，自动注册到 CleanupManager
            resources.forEach { resource ->
                ResourceGuard(resource, taskId, cleanupManager)
            }

            // 验证清理前资源未被关闭
            resources.forEach { it.isClosed() shouldBe false }

            // 执行清理
            cleanupManager.cleanup(taskId)

            // 验证：所有资源的 close 方法都被调用
            resources.forEach { resource ->
                resource.isClosed() shouldBe true
            }
        }
    }
})

/**
 * 可追踪关闭状态的简单 Closeable 实现（非 mock）
 */
private class TrackableResource : Closeable {
    private val closed = AtomicBoolean(false)

    fun isClosed(): Boolean = closed.get()

    override fun close() {
        closed.set(true)
    }
}
