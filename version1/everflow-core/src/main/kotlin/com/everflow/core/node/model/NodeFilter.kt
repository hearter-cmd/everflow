package com.everflow.core.node.model

/**
 * 节点过滤条件 — 值对象
 *
 * 用于 NodeRegistry.discover() 的查询条件。
 * 所有条件取交集（AND 语义）。
 */
data class NodeFilter(
    val capabilities: Set<String> = emptySet(),
    val machineId: String? = null,
    val hasAgent: String? = null,
) {
    /**
     * 判断节点是否匹配所有过滤条件
     */
    fun matches(node: NodeInfo): Boolean {
        if (capabilities.isNotEmpty() && !node.capabilities.containsAll(capabilities)) return false
        if (machineId != null && node.machineId != machineId) return false
        if (hasAgent != null && hasAgent !in node.agentIds) return false
        return true
    }
}
