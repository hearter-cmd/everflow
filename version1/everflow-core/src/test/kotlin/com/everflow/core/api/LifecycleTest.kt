package com.everflow.core.api

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.enum
import io.kotest.property.checkAll

class LifecycleTest : FunSpec({

    // ===== Requirement 2.4, 2.5, 2.6: LifecycleState isTerminal / isActive 属性 =====

    test("LifecycleState.STOPPED — isTerminal 为 true，isActive 为 false") {
        LifecycleState.STOPPED.isTerminal shouldBe true
        LifecycleState.STOPPED.isActive shouldBe false
    }

    test("LifecycleState.FAILED — isTerminal 为 true，isActive 为 false") {
        LifecycleState.FAILED.isTerminal shouldBe true
        LifecycleState.FAILED.isActive shouldBe false
    }

    test("LifecycleState.RUNNING — isActive 为 true，isTerminal 为 false") {
        LifecycleState.RUNNING.isActive shouldBe true
        LifecycleState.RUNNING.isTerminal shouldBe false
    }

    test("LifecycleState.CREATED — isTerminal 为 false，isActive 为 false") {
        LifecycleState.CREATED.isTerminal shouldBe false
        LifecycleState.CREATED.isActive shouldBe false
    }

    test("LifecycleState.STARTING — isTerminal 为 false，isActive 为 true") {
        LifecycleState.STARTING.isTerminal shouldBe false
        LifecycleState.STARTING.isActive shouldBe true
    }

    test("LifecycleState.STOPPING — isTerminal 为 false，isActive 为 false") {
        LifecycleState.STOPPING.isTerminal shouldBe false
        LifecycleState.STOPPING.isActive shouldBe false
    }

    // ===== Requirement 2.1: 合法转换返回 true =====

    test("LifecycleTransitions.isValid — CREATED → STARTING 合法") {
        LifecycleTransitions.isValid(LifecycleState.CREATED, LifecycleState.STARTING) shouldBe true
    }

    test("LifecycleTransitions.isValid — CREATED → FAILED 合法") {
        LifecycleTransitions.isValid(LifecycleState.CREATED, LifecycleState.FAILED) shouldBe true
    }

    test("LifecycleTransitions.isValid — STARTING → RUNNING 合法") {
        LifecycleTransitions.isValid(LifecycleState.STARTING, LifecycleState.RUNNING) shouldBe true
    }

    test("LifecycleTransitions.isValid — STARTING → FAILED 合法") {
        LifecycleTransitions.isValid(LifecycleState.STARTING, LifecycleState.FAILED) shouldBe true
    }

    test("LifecycleTransitions.isValid — RUNNING → STOPPING 合法") {
        LifecycleTransitions.isValid(LifecycleState.RUNNING, LifecycleState.STOPPING) shouldBe true
    }

    test("LifecycleTransitions.isValid — RUNNING → FAILED 合法") {
        LifecycleTransitions.isValid(LifecycleState.RUNNING, LifecycleState.FAILED) shouldBe true
    }

    test("LifecycleTransitions.isValid — STOPPING → STOPPED 合法") {
        LifecycleTransitions.isValid(LifecycleState.STOPPING, LifecycleState.STOPPED) shouldBe true
    }

    test("LifecycleTransitions.isValid — STOPPING → FAILED 合法") {
        LifecycleTransitions.isValid(LifecycleState.STOPPING, LifecycleState.FAILED) shouldBe true
    }

    test("LifecycleTransitions.isValid — FAILED → STARTING 合法") {
        LifecycleTransitions.isValid(LifecycleState.FAILED, LifecycleState.STARTING) shouldBe true
    }

    // ===== Requirement 2.2: 非法转换返回 false =====

    test("LifecycleTransitions.isValid — CREATED → RUNNING 非法") {
        LifecycleTransitions.isValid(LifecycleState.CREATED, LifecycleState.RUNNING) shouldBe false
    }

    test("LifecycleTransitions.isValid — CREATED → STOPPING 非法") {
        LifecycleTransitions.isValid(LifecycleState.CREATED, LifecycleState.STOPPING) shouldBe false
    }

    test("LifecycleTransitions.isValid — CREATED → STOPPED 非法") {
        LifecycleTransitions.isValid(LifecycleState.CREATED, LifecycleState.STOPPED) shouldBe false
    }

    test("LifecycleTransitions.isValid — CREATED → CREATED 自转换非法") {
        LifecycleTransitions.isValid(LifecycleState.CREATED, LifecycleState.CREATED) shouldBe false
    }

    test("LifecycleTransitions.isValid — RUNNING → STARTING 非法") {
        LifecycleTransitions.isValid(LifecycleState.RUNNING, LifecycleState.STARTING) shouldBe false
    }

    test("LifecycleTransitions.isValid — RUNNING → CREATED 非法") {
        LifecycleTransitions.isValid(LifecycleState.RUNNING, LifecycleState.CREATED) shouldBe false
    }

    test("LifecycleTransitions.isValid — STOPPED → 任何状态均非法") {
        LifecycleState.entries.forEach { target ->
            LifecycleTransitions.isValid(LifecycleState.STOPPED, target) shouldBe false
        }
    }

    test("LifecycleTransitions.isValid — FAILED → RUNNING 非法") {
        LifecycleTransitions.isValid(LifecycleState.FAILED, LifecycleState.RUNNING) shouldBe false
    }

    test("LifecycleTransitions.isValid — FAILED → STOPPED 非法") {
        LifecycleTransitions.isValid(LifecycleState.FAILED, LifecycleState.STOPPED) shouldBe false
    }

    // ===== Requirement 2.3: allowedTargets 返回正确的目标状态集 =====

    test("allowedTargets — CREATED 允许 STARTING 和 FAILED") {
        LifecycleTransitions.allowedTargets(LifecycleState.CREATED)
            .shouldContainExactlyInAnyOrder(LifecycleState.STARTING, LifecycleState.FAILED)
    }

    test("allowedTargets — STARTING 允许 RUNNING 和 FAILED") {
        LifecycleTransitions.allowedTargets(LifecycleState.STARTING)
            .shouldContainExactlyInAnyOrder(LifecycleState.RUNNING, LifecycleState.FAILED)
    }

    test("allowedTargets — RUNNING 允许 STOPPING 和 FAILED") {
        LifecycleTransitions.allowedTargets(LifecycleState.RUNNING)
            .shouldContainExactlyInAnyOrder(LifecycleState.STOPPING, LifecycleState.FAILED)
    }

    test("allowedTargets — STOPPING 允许 STOPPED 和 FAILED") {
        LifecycleTransitions.allowedTargets(LifecycleState.STOPPING)
            .shouldContainExactlyInAnyOrder(LifecycleState.STOPPED, LifecycleState.FAILED)
    }

    test("allowedTargets — STOPPED 无允许目标") {
        LifecycleTransitions.allowedTargets(LifecycleState.STOPPED) shouldBe emptySet()
    }

    test("allowedTargets — FAILED 允许 STARTING") {
        LifecycleTransitions.allowedTargets(LifecycleState.FAILED)
            .shouldContainExactlyInAnyOrder(LifecycleState.STARTING)
    }

    // ===== Property 5: LifecycleTransitions 一致性 =====
    // Feature: everflow-phase0-completion, Property 5: LifecycleTransitions 一致性
    // **Validates: Requirements 2.1, 2.2, 2.3**
    test("属性测试 — LifecycleTransitions 一致性: isValid(from, to) 当且仅当 to ∈ allowedTargets(from)") {
        checkAll(
            PropTestConfig(iterations = 200),
            Arb.enum<LifecycleState>(),
            Arb.enum<LifecycleState>(),
        ) { from, to ->
            val isValid = LifecycleTransitions.isValid(from, to)
            val inAllowedTargets = to in LifecycleTransitions.allowedTargets(from)
            isValid shouldBe inAllowedTargets
        }
    }
})


// ===== AbstractLifecycle 测试用子类 =====

private class TestLifecycle(
    private val onStart: suspend () -> Unit = {},
    private val onStop: suspend () -> Unit = {},
) : AbstractLifecycle() {

    val stateHistory = mutableListOf<LifecycleState>()

    override suspend fun doStart() {
        stateHistory.add(state)
        onStart()
    }

    override suspend fun doStop() {
        stateHistory.add(state)
        onStop()
    }
}

// ===== Requirement 2.7, 2.8, 2.9, 2.10, 2.11: AbstractLifecycle 单元测试 =====

class AbstractLifecycleTest : FunSpec({

    test("start() 正常流转 — CREATED → STARTING → RUNNING") {
        val lifecycle = TestLifecycle()
        lifecycle.state shouldBe LifecycleState.CREATED

        lifecycle.start()

        lifecycle.state shouldBe LifecycleState.RUNNING
        // doStart 执行时应处于 STARTING 状态
        lifecycle.stateHistory shouldBe listOf(LifecycleState.STARTING)
    }

    test("start() 失败 — doStart 抛异常时转入 FAILED") {
        val lifecycle = TestLifecycle(onStart = { throw RuntimeException("启动失败") })

        val ex = shouldThrow<RuntimeException> {
            lifecycle.start()
        }
        ex.message shouldBe "启动失败"
        lifecycle.state shouldBe LifecycleState.FAILED
    }

    test("stop() 正常流转 — RUNNING → STOPPING → STOPPED") {
        val lifecycle = TestLifecycle()
        lifecycle.start()
        lifecycle.state shouldBe LifecycleState.RUNNING

        lifecycle.stop()

        lifecycle.state shouldBe LifecycleState.STOPPED
        // doStop 执行时应处于 STOPPING 状态
        lifecycle.stateHistory shouldBe listOf(LifecycleState.STARTING, LifecycleState.STOPPING)
    }

    test("stop() 在终态 STOPPED 时直接返回") {
        val lifecycle = TestLifecycle()
        lifecycle.start()
        lifecycle.stop()
        lifecycle.state shouldBe LifecycleState.STOPPED

        // 再次调用 stop 不应改变状态
        lifecycle.stop()
        lifecycle.state shouldBe LifecycleState.STOPPED
    }

    test("stop() 在终态 FAILED 时直接返回") {
        val lifecycle = TestLifecycle(onStart = { throw RuntimeException("fail") })
        shouldThrow<RuntimeException> { lifecycle.start() }
        lifecycle.state shouldBe LifecycleState.FAILED

        // 在 FAILED 状态调用 stop 不应改变状态
        lifecycle.stop()
        lifecycle.state shouldBe LifecycleState.FAILED
    }

    test("非法状态转换 — 从 CREATED 直接 stop 抛出 IllegalArgumentException") {
        val lifecycle = TestLifecycle()
        lifecycle.state shouldBe LifecycleState.CREATED

        val ex = shouldThrow<IllegalArgumentException> {
            lifecycle.stop()
        }
        ex.message shouldContain "Invalid lifecycle transition"
        ex.message shouldContain "CREATED"
        ex.message shouldContain "STOPPING"
    }

    test("非法状态转换 — 重复 start 抛出 IllegalArgumentException") {
        val lifecycle = TestLifecycle()
        lifecycle.start()
        lifecycle.state shouldBe LifecycleState.RUNNING

        val ex = shouldThrow<IllegalArgumentException> {
            lifecycle.start()
        }
        ex.message shouldContain "Invalid lifecycle transition"
        ex.message shouldContain "RUNNING"
        ex.message shouldContain "STARTING"
    }

    test("stop() 失败 — doStop 抛异常时转入 FAILED") {
        val lifecycle = TestLifecycle(onStop = { throw RuntimeException("停止失败") })
        lifecycle.start()

        val ex = shouldThrow<RuntimeException> {
            lifecycle.stop()
        }
        ex.message shouldBe "停止失败"
        lifecycle.state shouldBe LifecycleState.FAILED
    }

    test("isRunning() — 仅在 RUNNING 状态返回 true") {
        val lifecycle = TestLifecycle()
        lifecycle.isRunning() shouldBe false

        lifecycle.start()
        lifecycle.isRunning() shouldBe true

        lifecycle.stop()
        lifecycle.isRunning() shouldBe false
    }
})
