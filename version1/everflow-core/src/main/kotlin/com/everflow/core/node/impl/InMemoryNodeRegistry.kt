package com.everflow.core.node.impl

import com.everflow.core.event.EventBus
import com.everflow.core.node.api.NodeRegistry
import com.everflow.core.node.event.NodeDeregisteredEvent
import com.everflow.core.node.event.NodeRegisteredEvent
import com.everflow.core.node.model.HeartbeatResult
import com.everflow.core.node.model.NodeFilter
import com.everflow.core.node.model.NodeInfo
import com.everflow.core.node.model.RegisterResult
import com.everflow.core.util.TimeUtils
import java.util.concurrent.ConcurrentHashMap

/**
 * 内存节点注册表 — 测试/单进程实现
 *
 * 使用 ConcurrentHashMap 保证线程安全。
 * 通过 EventBus 发布节点注册/注销事件。
 *
 * 设计模式：注册表模式（Registry Pattern）
 */
class InMemoryNodeRegistry(
    private val eventBus: EventBus? = null,
) : NodeRegistry {
    private val nodes = ConcurrentHashMap<String, NodeInfo>()

    override suspend fun register(node: NodeInfo): RegisterResult {
        val existing = nodes.putIfAbsent(node.nodeId, node)
        return if (existing != null) {
            RegisterResult.AlreadyExists(node.nodeId)
        } else {
            eventBus?.publish(NodeRegisteredEvent(node.nodeId, node.machineId, node.address))
            RegisterResult.Success(node.nodeId, node.registeredAt)
        }
    }

    override suspend fun heartbeat(nodeId: String): HeartbeatResult {
        val now = TimeUtils.now()
        val updated = nodes.computeIfPresent(nodeId) { _, info ->
            info.copy(lastHeartbeat = now)
        }
        return if (updated != null) {
            HeartbeatResult.Acknowledged(nodeId, now)
        } else {
            HeartbeatResult.NodeNotFound(nodeId)
        }
    }

    override suspend fun discover(filter: NodeFilter): List<NodeInfo> =
        nodes.values.filter { filter.matches(it) }

    override suspend fun deregister(nodeId: String) {
        nodes.remove(nodeId)?.let {
            eventBus?.publish(NodeDeregisteredEvent(nodeId))
        }
    }

    override fun getNode(nodeId: String): NodeInfo? = nodes[nodeId]

    override fun listNodes(): List<NodeInfo> = nodes.values.toList()
}
