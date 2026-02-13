package com.everflow.task.model

import java.time.Instant

/**
 * 任务实体 — 数据类
 *
 * 任务的核心实体，包含 ID、名称、状态、优先级、时间戳、元数据、依赖关系等。
 * 不可变，状态变更通过 copy() 产生新实例。
 */
data class Task(
    val id: String,
    val name: String,
    val description: String,
    val state: TaskState = TaskState.PENDING,
    val priority: TaskPriority = TaskPriority.NORMAL,
    val createdAt: Instant = Instant.now(),
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,
    val metadata: TaskMetadata = TaskMetadata(),
    val dependencies: Set<String> = emptySet(),
    val requiredCapabilities: Set<String> = emptySet(),
)
