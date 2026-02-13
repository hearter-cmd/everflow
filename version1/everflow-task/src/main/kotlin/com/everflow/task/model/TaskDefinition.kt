package com.everflow.task.model

import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils

/**
 * 任务定义 — 值对象
 *
 * 创建任务的输入模型。通过 [createTask] 工厂方法生成 [Task] 实例。
 * init 块执行防御性校验：name 非空、timeout 正数、maxRetries 非负。
 */
data class TaskDefinition(
    val name: String,
    val description: String,
    val priority: TaskPriority = TaskPriority.NORMAL,
    val requiredCapabilities: Set<String> = emptySet(),
    val dependencies: Set<String> = emptySet(),
    val timeout: Long = 1_800_000L,
    val maxRetries: Int = 0,
    val metadata: Map<String, String> = emptyMap(),
    val tags: Set<String> = emptySet(),
) {
    init {
        require(name.isNotBlank()) { "Task name must not be blank" }
        require(timeout > 0) { "timeout must be positive" }
        require(maxRetries >= 0) { "maxRetries must be non-negative" }
    }

    /** 创建 Task 实例 */
    fun createTask(): Task = Task(
        id = IdGenerator.taskId(),
        name = name,
        description = description,
        state = TaskState.PENDING,
        priority = priority,
        createdAt = TimeUtils.now(),
        metadata = TaskMetadata(
            timeout = timeout,
            maxRetries = maxRetries,
            customData = metadata,
            tags = tags,
        ),
        dependencies = dependencies,
        requiredCapabilities = requiredCapabilities,
    )
}
