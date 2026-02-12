package com.everflow.core.node.model

import com.everflow.core.util.TimeUtils
import java.time.Instant

/**
 * 节点信息 — 值对象
 *
 * 描述一个计算节点的完整信息。
 * 对应设计文档中 NodeRegistry 的 NodeInfo 定义。
 */
data class NodeInfo(
    val nodeId: String,
    val machineId: String,
    val agentIds: List<String> = emptyList(),
    val capabilities: Set<String> = emptySet(),
    val address: String = "",
    val metadata: Map<String, String> = emptyMap(),
    val registeredAt: Instant = TimeUtils.now(),
    val lastHeartbeat: Instant = TimeUtils.now(),
) {
    init {
        require(nodeId.isNotBlank()) { "nodeId must not be blank" }
        require(machineId.isNotBlank()) { "machineId must not be blank" }
    }
}
