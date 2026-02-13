package com.everflow.task.model

/**
 * 任务元数据 — 值对象
 *
 * 包含超时、重试、标签等任务运行时配置。
 * 不可变，所有字段使用 val。
 */
data class TaskMetadata(
    val timeout: Long = 1_800_000L,
    val maxRetries: Int = 0,
    val retryCount: Int = 0,
    val customData: Map<String, String> = emptyMap(),
    val tags: Set<String> = emptySet(),
    val assignedAgent: String? = null,
    val workflowId: String? = null,
    val parentTaskId: String? = null,
)
