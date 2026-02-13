package com.everflow.agent.delegate

data class DelegateTask(
    val targetAgent: String,
    val prompt: String,
    val category: String? = null,
    val background: Boolean = false,
    val timeout: Long? = null,
    val context: String? = null,
) {
    init {
        require(targetAgent.isNotBlank()) { "targetAgent must not be blank" }
        require(prompt.isNotBlank()) { "prompt must not be blank" }
    }
}

enum class DelegateStatus {
    COMPLETED, FAILED, TIMEOUT, CANCELLED
}

data class DelegateResult(
    val taskId: String,
    val sessionId: String,
    val status: DelegateStatus,
    val output: String? = null,
    val learnings: List<String> = emptyList(),
    val duration: Long = 0L,
    val error: String? = null,
)
