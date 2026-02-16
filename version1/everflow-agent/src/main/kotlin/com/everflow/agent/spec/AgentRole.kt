package com.everflow.agent.spec

import kotlinx.serialization.Serializable

@Serializable
enum class AgentRole {
    COORDINATOR, SPECIALIST, ADVISOR, EXECUTOR
}
