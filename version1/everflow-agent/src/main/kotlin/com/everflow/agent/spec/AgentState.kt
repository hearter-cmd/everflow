package com.everflow.agent.spec

enum class AgentState {
    IDLE, EXECUTING, COMPLETED, FAILED, CANCELLED, WAITING_TOOL, WAITING_APPROVAL
}
