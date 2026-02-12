package com.everflow.core.node.model

import java.time.Instant

/**
 * 节点注册结果 — 密封接口
 */
sealed interface RegisterResult {
    data class Success(val nodeId: String, val registeredAt: Instant) : RegisterResult
    data class AlreadyExists(val nodeId: String) : RegisterResult
}

/**
 * 心跳结果 — 密封接口
 */
sealed interface HeartbeatResult {
    data class Acknowledged(val nodeId: String, val timestamp: Instant) : HeartbeatResult
    data class NodeNotFound(val nodeId: String) : HeartbeatResult
}
