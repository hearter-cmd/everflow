package com.everflow.core.node.api

import com.everflow.core.node.model.HeartbeatResult
import com.everflow.core.node.model.NodeFilter
import com.everflow.core.node.model.NodeInfo
import com.everflow.core.node.model.RegisterResult

/**
 * 节点注册与发现接口 — 端口
 *
 * 管理节点的注册、心跳、发现和注销。
 * Phase 0 提供 InMemory 实现，后续可替换为 etcd/Consul 实现。
 */
interface NodeRegistry {
    suspend fun register(node: NodeInfo): RegisterResult
    suspend fun heartbeat(nodeId: String): HeartbeatResult
    suspend fun discover(filter: NodeFilter): List<NodeInfo>
    suspend fun deregister(nodeId: String)
    fun getNode(nodeId: String): NodeInfo?
    fun listNodes(): List<NodeInfo>
}
