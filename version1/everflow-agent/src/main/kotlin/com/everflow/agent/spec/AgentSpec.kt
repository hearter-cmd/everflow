package com.everflow.agent.spec

import com.everflow.llm.model.ThinkingConfig
import com.everflow.tools.model.ToolPolicy
import kotlinx.serialization.Serializable

@Serializable
data class AgentSpec(
    val name: String,
    val displayName: String,
    val role: AgentRole,
    val model: String,
    val temperature: Double = 0.1,
    val maxTokens: Int = 4096,
    val thinking: ThinkingConfig? = null,
    val systemPrompt: String,
    val toolPolicy: ToolPolicy = ToolPolicy(),
    val timeout: Long = 0L,
    val delegateTargets: Set<String> = emptySet(),
) {
    init {
        require(name.isNotBlank()) { "Agent name must not be blank" }
        require(systemPrompt.isNotBlank()) { "systemPrompt must not be blank" }
        require(temperature in 0.0..2.0) { "temperature must be in [0.0, 2.0]" }
        require(maxTokens > 0) { "maxTokens must be positive" }
        require(timeout >= 0) { "timeout must be non-negative" }
    }
}
