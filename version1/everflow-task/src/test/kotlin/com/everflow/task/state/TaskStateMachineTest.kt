package com.everflow.task.state

import com.everflow.task.model.Task
import com.everflow.task.model.TaskPriority
import com.everflow.task.model.TaskState
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

class TaskStateMachineTest : FunSpec({

    // ===== 合法转换表（用于属性测试验证） =====

    val legalTransitions: Map<TaskState, Set<TaskState>> = mapOf(
        TaskState.PENDING to setOf(TaskState.QUEUED, TaskState.CANCELLED),
        TaskState.QUEUED to setOf(TaskState.ASSIGNED, TaskState.CANCELLED),
        TaskState.ASSIGNED to setOf(TaskState.RUNNING, TaskState.QUEUED, TaskState.CANCELLED),
        TaskState.RUNNING to setOf(TaskState.COMPLETED, TaskState.FAILED, TaskState.PAUSED, TaskState.TIMED_OUT, TaskState.CANCELLED),
        TaskState.PAUSED to setOf(TaskState.RUNNING, TaskState.CANCELLED),
        TaskState.FAILED to setOf(TaskState.QUEUED),
        TaskState.TIMED_OUT to setOf(TaskState.QUEUED),
        TaskState.COMPLETED to emptySet(),
        TaskState.CANCELLED to emptySet(),
        TaskState.WAITING_DEPENDENCY to emptySet(),
    )

    /** 生成指定状态的 Task */
    fun taskInState(state: TaskState): Task = Task(
        id = "task_test",
        name = "测试任务",
        description = "测试描述",
        state = state,
    )

    // ===== 单元测试 =====

    test("canTransition — PENDING → QUEUED 合法") {
        TaskStateMachine.canTransition(TaskState.PENDING, TaskState.QUEUED) shouldBe true
    }

    test("canTransition — PENDING → RUNNING 非法") {
        TaskStateMachine.canTransition(TaskState.PENDING, TaskState.RUNNING) shouldBe false
    }

    test("canTransition — RUNNING → COMPLETED 合法") {
        TaskStateMachine.canTransition(TaskState.RUNNING, TaskState.COMPLETED) shouldBe true
    }

    test("canTransition — COMPLETED → RUNNING 非法（终态）") {
        TaskStateMachine.canTransition(TaskState.COMPLETED, TaskState.RUNNING) shouldBe false
    }

    test("canTransition — CANCELLED → QUEUED 非法（终态）") {
        TaskStateMachine.canTransition(TaskState.CANCELLED, TaskState.QUEUED) shouldBe false
    }

    test("canTransition — FAILED → QUEUED 合法（重试）") {
        TaskStateMachine.canTransition(TaskState.FAILED, TaskState.QUEUED) shouldBe true
    }

    test("transition — ASSIGNED → RUNNING 设置 startedAt") {
        val task = taskInState(TaskState.ASSIGNED)
        val result = TaskStateMachine.transition(task, TaskState.RUNNING)
        result.state shouldBe TaskState.RUNNING
        result.startedAt.shouldNotBeNull()
    }

    test("transition — RUNNING → COMPLETED 设置 completedAt") {
        val task = taskInState(TaskState.RUNNING)
        val result = TaskStateMachine.transition(task, TaskState.COMPLETED)
        result.state shouldBe TaskState.COMPLETED
        result.completedAt.shouldNotBeNull()
    }

    test("transition — 非法转换抛 IllegalStateException") {
        val task = taskInState(TaskState.PENDING)
        shouldThrow<IllegalStateException> {
            TaskStateMachine.transition(task, TaskState.RUNNING)
        }
    }

    test("getNextStates — RUNNING 返回 5 个目标状态") {
        val next = TaskStateMachine.getNextStates(TaskState.RUNNING)
        next shouldBe setOf(
            TaskState.COMPLETED, TaskState.FAILED, TaskState.PAUSED,
            TaskState.TIMED_OUT, TaskState.CANCELLED,
        )
    }

    test("getNextStates — COMPLETED 返回空集") {
        TaskStateMachine.getNextStates(TaskState.COMPLETED).shouldBeEmpty()
    }

    test("isTerminal — COMPLETED 和 CANCELLED 是终态") {
        TaskStateMachine.isTerminal(TaskState.COMPLETED) shouldBe true
        TaskStateMachine.isTerminal(TaskState.CANCELLED) shouldBe true
    }

    test("isTerminal — 非终态返回 false") {
        TaskStateMachine.isTerminal(TaskState.RUNNING) shouldBe false
        TaskStateMachine.isTerminal(TaskState.PENDING) shouldBe false
        TaskStateMachine.isTerminal(TaskState.FAILED) shouldBe false
    }

    test("canRetry — FAILED 和 TIMED_OUT 可重试") {
        TaskStateMachine.canRetry(TaskState.FAILED) shouldBe true
        TaskStateMachine.canRetry(TaskState.TIMED_OUT) shouldBe true
    }

    test("canRetry — 其他状态不可重试") {
        TaskStateMachine.canRetry(TaskState.RUNNING) shouldBe false
        TaskStateMachine.canRetry(TaskState.COMPLETED) shouldBe false
        TaskStateMachine.canRetry(TaskState.PENDING) shouldBe false
    }

    // ===== Property 1: TaskState 合法转换完整性 =====
    // **Validates: Requirements 5.1, 5.2, 5.3**

    test("Property 1: TaskState 合法转换完整性") {
        checkAll(100, Arb.enum<TaskState>(), Arb.enum<TaskState>()) { from, to ->
            val expected = legalTransitions[from]?.contains(to) ?: false
            TaskStateMachine.canTransition(from, to) shouldBe expected
        }
    }

    // ===== Property 2: TaskStateMachine 终态不可转换 =====
    // **Validates: Requirements 5.8, 5.10**

    test("Property 2: TaskStateMachine 终态不可转换") {
        val terminalStates = setOf(TaskState.COMPLETED, TaskState.CANCELLED)
        // WAITING_DEPENDENCY also has empty transitions but is not terminal
        val statesWithEmptyTransitions = setOf(TaskState.COMPLETED, TaskState.CANCELLED, TaskState.WAITING_DEPENDENCY)

        checkAll(100, Arb.enum<TaskState>()) { state ->
            val nextStates = TaskStateMachine.getNextStates(state)
            if (state in statesWithEmptyTransitions) {
                nextStates.shouldBeEmpty()
            } else {
                nextStates.shouldNotBeEmpty()
            }
            if (state in terminalStates) {
                TaskStateMachine.isTerminal(state) shouldBe true
                nextStates.shouldBeEmpty()
            }
        }
    }

    // ===== Property 3: TaskStateMachine 转换副作用 — startedAt =====
    // **Validates: Requirements 5.6**

    test("Property 3: TaskStateMachine 转换副作用 — startedAt") {
        // States that can transition to RUNNING: ASSIGNED, PAUSED
        val statesCanTransitToRunning = arbitrary {
            val states = listOf(TaskState.ASSIGNED, TaskState.PAUSED)
            states[Arb.int(0..states.lastIndex).bind()]
        }

        checkAll(100, statesCanTransitToRunning, Arb.enum<TaskPriority>()) { fromState, priority ->
            val task = Task(
                id = "task_prop3",
                name = "属性测试任务",
                description = "测试 startedAt 副作用",
                state = fromState,
                priority = priority,
            )
            val result = TaskStateMachine.transition(task, TaskState.RUNNING)
            result.state shouldBe TaskState.RUNNING
            result.startedAt.shouldNotBeNull()
        }
    }

    // ===== Property 4: TaskStateMachine 转换副作用 — completedAt =====
    // **Validates: Requirements 5.7**

    test("Property 4: TaskStateMachine 转换副作用 — completedAt") {
        val completionTargets = arbitrary {
            val targets = listOf(TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED, TaskState.TIMED_OUT)
            targets[Arb.int(0..targets.lastIndex).bind()]
        }

        checkAll(100, completionTargets, Arb.enum<TaskPriority>()) { toState, priority ->
            val task = Task(
                id = "task_prop4",
                name = "属性测试任务",
                description = "测试 completedAt 副作用",
                state = TaskState.RUNNING,
                priority = priority,
            )
            val result = TaskStateMachine.transition(task, toState)
            result.state shouldBe toState
            result.completedAt.shouldNotBeNull()
        }
    }

    // ===== Property 5: TaskStateMachine 非法转换抛异常 =====
    // **Validates: Requirements 5.5**

    test("Property 5: TaskStateMachine 非法转换抛异常") {
        checkAll(100, Arb.enum<TaskState>(), Arb.enum<TaskState>()) { from, to ->
            if (!TaskStateMachine.canTransition(from, to)) {
                val task = Task(
                    id = "task_prop5",
                    name = "属性测试任务",
                    description = "测试非法转换",
                    state = from,
                )
                shouldThrow<IllegalStateException> {
                    TaskStateMachine.transition(task, to)
                }
            }
        }
    }
})
