package com.everflow.task.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

class TaskModelsTest : FunSpec({

    // ===== TaskState 单元测试 =====

    test("TaskState — 包含 10 种状态") {
        TaskState.entries shouldHaveSize 10
        val expected = setOf(
            TaskState.PENDING, TaskState.QUEUED, TaskState.ASSIGNED,
            TaskState.RUNNING, TaskState.WAITING_DEPENDENCY, TaskState.PAUSED,
            TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED, TaskState.TIMED_OUT,
        )
        TaskState.entries.toSet() shouldBe expected
    }

    // ===== TaskPriority 单元测试 =====

    test("TaskPriority — 包含 6 级优先级") {
        TaskPriority.entries shouldHaveSize 6
    }

    test("TaskPriority — level 值正确") {
        TaskPriority.LOWEST.level shouldBe 1
        TaskPriority.LOW.level shouldBe 2
        TaskPriority.NORMAL.level shouldBe 3
        TaskPriority.HIGH.level shouldBe 4
        TaskPriority.HIGHEST.level shouldBe 5
        TaskPriority.CRITICAL.level shouldBe 6
    }

    test("TaskPriority — Comparable 排序正确（LOWEST < CRITICAL）") {
        val sorted = TaskPriority.entries.shuffled().sorted()
        sorted shouldBe listOf(
            TaskPriority.LOWEST, TaskPriority.LOW, TaskPriority.NORMAL,
            TaskPriority.HIGH, TaskPriority.HIGHEST, TaskPriority.CRITICAL,
        )
    }

    // ===== TaskMetadata 单元测试 =====

    test("TaskMetadata — 默认值正确") {
        val meta = TaskMetadata()
        meta.timeout shouldBe 1_800_000L
        meta.maxRetries shouldBe 0
        meta.retryCount shouldBe 0
        meta.customData shouldBe emptyMap()
        meta.tags shouldBe emptySet()
        meta.assignedAgent shouldBe null
        meta.workflowId shouldBe null
        meta.parentTaskId shouldBe null
    }

    // ===== Task 单元测试 =====

    test("Task — 默认值正确") {
        val task = Task(id = "task_001", name = "测试任务", description = "描述")
        task.state shouldBe TaskState.PENDING
        task.priority shouldBe TaskPriority.NORMAL
        task.startedAt shouldBe null
        task.completedAt shouldBe null
        task.dependencies shouldBe emptySet()
        task.requiredCapabilities shouldBe emptySet()
    }

    // ===== TaskResult 单元测试 =====

    test("TaskResult.Success — 字段正确") {
        val result = TaskResult.Success(
            taskId = "task_001",
            duration = 1000L,
            output = "done",
            agentId = "agent_001",
            artifacts = listOf(Artifact(ArtifactType.FILE, "/tmp/out.txt", "输出文件")),
        )
        result.taskId shouldBe "task_001"
        result.duration shouldBe 1000L
        result.output shouldBe "done"
        result.agentId shouldBe "agent_001"
        result.artifacts shouldHaveSize 1
    }

    test("TaskResult.Failure — 字段正确") {
        val result = TaskResult.Failure(
            taskId = "task_002",
            duration = 500L,
            error = "timeout",
            errorCode = "E001",
            retryable = true,
        )
        result.taskId shouldBe "task_002"
        result.error shouldBe "timeout"
        result.retryable shouldBe true
    }

    test("TaskResult.Cancelled — 字段正确") {
        val result = TaskResult.Cancelled(
            taskId = "task_003",
            duration = 200L,
            reason = "用户取消",
        )
        result.taskId shouldBe "task_003"
        result.reason shouldBe "用户取消"
    }

    // ===== Artifact / ArtifactType 单元测试 =====

    test("ArtifactType — 包含 5 种类型") {
        ArtifactType.entries shouldHaveSize 5
    }

    test("Artifact — 字段正确") {
        val artifact = Artifact(ArtifactType.COMMIT, "abc123", "提交记录")
        artifact.type shouldBe ArtifactType.COMMIT
        artifact.path shouldBe "abc123"
        artifact.description shouldBe "提交记录"
    }

    test("Artifact — description 可为 null") {
        val artifact = Artifact(ArtifactType.LOG, "/var/log/app.log")
        artifact.description shouldBe null
    }

    // ===== TaskFilter 单元测试 =====

    test("TaskFilter — 默认全部为 null") {
        val filter = TaskFilter()
        filter.states shouldBe null
        filter.priorities shouldBe null
        filter.tags shouldBe null
        filter.assignedAgent shouldBe null
        filter.workflowId shouldBe null
        filter.createdAfter shouldBe null
        filter.createdBefore shouldBe null
    }

    test("TaskFilter — 可设置过滤条件") {
        val filter = TaskFilter(
            states = setOf(TaskState.RUNNING, TaskState.PENDING),
            priorities = setOf(TaskPriority.HIGH),
            tags = setOf("urgent"),
        )
        filter.states shouldBe setOf(TaskState.RUNNING, TaskState.PENDING)
        filter.priorities shouldBe setOf(TaskPriority.HIGH)
        filter.tags shouldBe setOf("urgent")
    }

    // ===== TaskDefinition 单元测试 =====

    test("TaskDefinition — 默认值正确") {
        val def = TaskDefinition(name = "task", description = "desc")
        def.priority shouldBe TaskPriority.NORMAL
        def.requiredCapabilities shouldBe emptySet()
        def.dependencies shouldBe emptySet()
        def.timeout shouldBe 1_800_000L
        def.maxRetries shouldBe 0
        def.metadata shouldBe emptyMap()
        def.tags shouldBe emptySet()
    }

    test("TaskDefinition — 拒绝空白名称") {
        shouldThrow<IllegalArgumentException> {
            TaskDefinition(name = "", description = "desc")
        }
        shouldThrow<IllegalArgumentException> {
            TaskDefinition(name = "   ", description = "desc")
        }
    }

    test("TaskDefinition — 拒绝非法 timeout") {
        shouldThrow<IllegalArgumentException> {
            TaskDefinition(name = "task", description = "desc", timeout = 0)
        }
        shouldThrow<IllegalArgumentException> {
            TaskDefinition(name = "task", description = "desc", timeout = -1)
        }
    }

    test("TaskDefinition — 拒绝非法 maxRetries") {
        shouldThrow<IllegalArgumentException> {
            TaskDefinition(name = "task", description = "desc", maxRetries = -1)
        }
    }

    test("TaskDefinition.createTask — 产生正确的 Task") {
        val def = TaskDefinition(
            name = "build",
            description = "构建项目",
            priority = TaskPriority.HIGH,
            tags = setOf("ci"),
            dependencies = setOf("dep_001"),
            requiredCapabilities = setOf("docker"),
        )
        val task = def.createTask()
        task.name shouldBe "build"
        task.description shouldBe "构建项目"
        task.state shouldBe TaskState.PENDING
        task.priority shouldBe TaskPriority.HIGH
        task.id.shouldNotBeBlank()
        task.createdAt.shouldNotBeNull()
        task.metadata.tags shouldBe setOf("ci")
        task.dependencies shouldBe setOf("dep_001")
        task.requiredCapabilities shouldBe setOf("docker")
    }

    // ===== Property 6: TaskDefinition 拒绝非法参数 =====
    // **Validates: Requirements 3.1**

    test("Property 6: TaskDefinition 拒绝非法参数") {
        // blank name
        val blankStrings = arbitrary {
            val len = Arb.int(0..5).bind()
            " ".repeat(len)
        }
        checkAll(100, blankStrings) { blankName ->
            shouldThrow<IllegalArgumentException> {
                TaskDefinition(name = blankName, description = "desc")
            }
        }

        // timeout <= 0
        checkAll(100, Arb.long(Long.MIN_VALUE..0L)) { timeout ->
            shouldThrow<IllegalArgumentException> {
                TaskDefinition(name = "task", description = "desc", timeout = timeout)
            }
        }

        // maxRetries < 0
        checkAll(100, Arb.int(Int.MIN_VALUE..-1)) { retries ->
            shouldThrow<IllegalArgumentException> {
                TaskDefinition(name = "task", description = "desc", maxRetries = retries)
            }
        }
    }

    // ===== Property 7: TaskDefinition.createTask 产生 PENDING 状态 =====
    // **Validates: Requirements 3.4**

    test("Property 7: TaskDefinition.createTask 产生 PENDING 状态") {
        val validDefinitions = arbitrary {
            TaskDefinition(
                name = "task-${Arb.int(1..10000).bind()}",
                description = "desc-${Arb.int().bind()}",
                priority = Arb.enum<TaskPriority>().bind(),
            )
        }
        checkAll(100, validDefinitions) { def ->
            val task = def.createTask()
            task.state shouldBe TaskState.PENDING
            task.id.shouldNotBeBlank()
            task.createdAt.shouldNotBeNull()
        }
    }
})
