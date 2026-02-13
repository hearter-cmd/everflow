package com.everflow.agent.model

data class AgentContext(
    val sessionId: String,
    val parentSessionId: String? = null,
    val memory: Map<String, String> = emptyMap(),
    val wisdom: List<String> = emptyList(),
    val variables: Map<String, String> = emptyMap(),
)
