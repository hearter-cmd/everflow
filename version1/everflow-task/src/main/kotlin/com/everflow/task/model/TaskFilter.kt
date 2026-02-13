package com.everflow.task.model

import java.time.Instant

/**
 * 任务查询过滤器 — 值对象
 *
 * 所有字段可选，null 表示不过滤该维度。
 */
data class TaskFilter(
    val states: Set<TaskState>? = null,
    val priorities: Set<TaskPriority>? = null,
    val tags: Set<String>? = null,
    val assignedAgent: String? = null,
    val workflowId: String? = null,
    val createdAfter: Instant? = null,
    val createdBefore: Instant? = null,
)
