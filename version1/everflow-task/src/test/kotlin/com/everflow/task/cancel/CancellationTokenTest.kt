package com.everflow.task.cancel

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

class CancellationTokenTest : FunSpec({

    // ===== 单元测试 =====

    test("create — 创建根令牌，初始未取消") {
        val token = CancellationToken.create()
        token.isCancelled() shouldBe false
        token.cancellationReason() shouldBe null
    }

    test("cancel — 取消根令牌") {
        val token = CancellationToken.create()
        token.cancel(CancellationReason.UserRequested)
        token.isCancelled() shouldBe true
        token.cancellationReason() shouldBe CancellationReason.UserRequested
    }

    test("cancel — 幂等，重复取消无效") {
        val token = CancellationToken.create()
        token.cancel(CancellationReason.UserRequested)
        token.cancel(CancellationReason.Timeout)
        token.cancellationReason() shouldBe CancellationReason.UserRequested
    }

    test("createChild — 创建子令牌，初始未取消") {
        val parent = CancellationToken.create()
        val child = parent.createChild()
        child.isCancelled() shouldBe false
    }

    test("cancel — 父取消后子报告已取消") {
        val parent = CancellationToken.create()
        val child = parent.createChild()
        parent.cancel(CancellationReason.Timeout)
        child.isCancelled() shouldBe true
        child.cancellationReason() shouldBe CancellationReason.ParentCancelled
    }

    test("cancel — 子取消不影响父") {
        val parent = CancellationToken.create()
        val child = parent.createChild()
        child.cancel(CancellationReason.UserRequested)
        parent.isCancelled() shouldBe false
    }

    test("cancel — 子取消不影响兄弟") {
        val parent = CancellationToken.create()
        val child1 = parent.createChild()
        val child2 = parent.createChild()
        child1.cancel(CancellationReason.UserRequested)
        child2.isCancelled() shouldBe false
    }

    test("createChild — 父已取消时创建子令牌，子立即取消") {
        val parent = CancellationToken.create()
        parent.cancel(CancellationReason.SystemShutdown)
        val child = parent.createChild()
        child.isCancelled() shouldBe true
        child.cancellationReason() shouldBe CancellationReason.ParentCancelled
    }

    test("addListener — 未取消时添加监听器，取消后触发") {
        val token = CancellationToken.create()
        var receivedReason: CancellationReason? = null
        token.addListener { receivedReason = it }

        receivedReason shouldBe null
        token.cancel(CancellationReason.Timeout)
        receivedReason shouldBe CancellationReason.Timeout
    }

    test("addListener — 已取消时添加监听器，立即触发") {
        val token = CancellationToken.create()
        token.cancel(CancellationReason.ResourceExhausted)

        var receivedReason: CancellationReason? = null
        token.addListener { receivedReason = it }
        receivedReason shouldBe CancellationReason.ResourceExhausted
    }

    test("removeListener — 移除后不再触发") {
        val token = CancellationToken.create()
        var callCount = 0
        val listener: (CancellationReason) -> Unit = { callCount++ }
        token.addListener(listener)
        token.removeListener(listener)
        token.cancel()
        callCount shouldBe 0
    }

    test("throwIfCancelled — 未取消时不抛异常") {
        val token = CancellationToken.create()
        token.throwIfCancelled() // 不应抛异常
    }

    test("throwIfCancelled — 已取消时抛 TaskCancelledException") {
        val token = CancellationToken.create()
        token.cancel(CancellationReason.Timeout)

        val ex = shouldThrow<TaskCancelledException> {
            token.throwIfCancelled()
        }
        ex.reason shouldBe CancellationReason.Timeout
    }

    test("throwIfCancelled — 父取消后子抛 TaskCancelledException") {
        val parent = CancellationToken.create()
        val child = parent.createChild()
        parent.cancel(CancellationReason.SystemShutdown)

        val ex = shouldThrow<TaskCancelledException> {
            child.throwIfCancelled()
        }
        ex.reason shouldBe CancellationReason.ParentCancelled
    }

    test("cancellationReason — 各种取消原因") {
        val reasons = listOf(
            CancellationReason.UserRequested,
            CancellationReason.Timeout,
            CancellationReason.SystemShutdown,
            CancellationReason.ResourceExhausted,
            CancellationReason.Error("test error"),
            CancellationReason.Custom("custom reason"),
        )
        for (reason in reasons) {
            val token = CancellationToken.create()
            token.cancel(reason)
            token.cancellationReason() shouldBe reason
        }
    }

    test("cancel — 多层级联传播") {
        val root = CancellationToken.create()
        val child = root.createChild()
        val grandchild = child.createChild()

        root.cancel(CancellationReason.UserRequested)

        child.isCancelled() shouldBe true
        grandchild.isCancelled() shouldBe true
        child.cancellationReason() shouldBe CancellationReason.ParentCancelled
        grandchild.cancellationReason() shouldBe CancellationReason.ParentCancelled
    }

    // ===== Property 13: CancellationToken 父子传播 =====
    // **Validates: Requirements 9.3, 9.4**

    test("Property 13: CancellationToken 父子传播 — 取消根令牌导致所有子令牌已取消") {
        val childCountArb = Arb.int(1..20)

        checkAll(100, childCountArb) { n ->
            val root = CancellationToken.create()
            val children = (1..n).map { root.createChild() }

            root.cancel(CancellationReason.UserRequested)

            children.forEach { child ->
                child.isCancelled() shouldBe true
                child.cancellationReason() shouldBe CancellationReason.ParentCancelled
            }
        }
    }

    test("Property 13: CancellationToken 父子传播 — 取消子令牌不影响父和兄弟") {
        val childCountArb = arbitrary {
            val n = Arb.int(2..20).bind()
            val cancelIdx = Arb.int(0 until n).bind()
            n to cancelIdx
        }

        checkAll(100, childCountArb) { (n, cancelIdx) ->
            val root = CancellationToken.create()
            val children = (0 until n).map { root.createChild() }

            children[cancelIdx].cancel(CancellationReason.UserRequested)

            // 父不受影响
            root.isCancelled() shouldBe false

            // 兄弟不受影响
            children.forEachIndexed { idx, child ->
                if (idx != cancelIdx) {
                    child.isCancelled() shouldBe false
                }
            }

            // 被取消的子令牌确实已取消
            children[cancelIdx].isCancelled() shouldBe true
        }
    }

    // ===== Property 14: CancellationToken 监听器回调 =====
    // **Validates: Requirements 9.8, 9.9**

    test("Property 14: CancellationToken 监听器回调 — 已取消令牌添加监听器立即触发") {
        val reasonArb = arbitrary {
            val idx = Arb.int(0..4).bind()
            when (idx) {
                0 -> CancellationReason.UserRequested
                1 -> CancellationReason.Timeout
                2 -> CancellationReason.SystemShutdown
                3 -> CancellationReason.ResourceExhausted
                else -> CancellationReason.Custom("reason-$idx")
            }
        }

        checkAll(100, reasonArb) { reason ->
            val token = CancellationToken.create()
            token.cancel(reason)

            var receivedReason: CancellationReason? = null
            token.addListener { receivedReason = it }
            receivedReason shouldBe reason
        }
    }

    test("Property 14: CancellationToken 监听器回调 — 未取消令牌添加监听器后取消，触发恰好一次") {
        val listenerCountArb = Arb.int(1..10)

        checkAll(100, listenerCountArb) { listenerCount ->
            val token = CancellationToken.create()
            val callCounts = IntArray(listenerCount)

            for (i in 0 until listenerCount) {
                token.addListener { callCounts[i]++ }
            }

            token.cancel(CancellationReason.Timeout)

            // 每个监听器恰好被调用一次
            callCounts.forEach { count ->
                count shouldBe 1
            }
        }
    }
})
