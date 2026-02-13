package com.everflow.task.model

/**
 * 任务结果 — 密封接口
 *
 * 表达任务完成后的三种结果：成功、失败、取消。
 */
sealed interface TaskResult {

    data class Success(
        val taskId: String,
        val duration: Long,
        val output: String,
        val agentId: String? = null,
        val artifacts: List<Artifact> = emptyList(),
    ) : TaskResult

    data class Failure(
        val taskId: String,
        val duration: Long,
        val error: String,
        val errorCode: String? = null,
        val retryable: Boolean = false,
        val agentId: String? = null,
    ) : TaskResult

    data class Cancelled(
        val taskId: String,
        val duration: Long,
        val reason: String,
    ) : TaskResult
}

/**
 * 产物 — 值对象
 */
data class Artifact(
    val type: ArtifactType,
    val path: String,
    val description: String? = null,
)

/**
 * 产物类型枚举
 */
enum class ArtifactType {
    FILE,
    COMMIT,
    REPORT,
    LOG,
    OTHER,
}
