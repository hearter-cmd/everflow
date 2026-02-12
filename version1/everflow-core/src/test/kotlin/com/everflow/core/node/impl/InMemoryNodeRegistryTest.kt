package com.everflow.core.node.impl

import com.everflow.core.node.model.HeartbeatResult
import com.everflow.core.node.model.NodeFilter
import com.everflow.core.node.model.NodeInfo
import com.everflow.core.node.model.RegisterResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.set
import io.kotest.property.checkAll

class InMemoryNodeRegistryTest : FunSpec({

    val nonBlankStr = arbitrary {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val len = Arb.int(1..20).bind()
        (1..len).map { chars[Arb.int(chars.indices).bind()] }.joinToString("")
    }

    val arbNodeInfo = arbitrary {
        NodeInfo(
            nodeId = nonBlankStr.bind(),
            machineId = nonBlankStr.bind(),
            agentIds = Arb.list(nonBlankStr, 0..5).bind(),
            capabilities = Arb.set(nonBlankStr, 0..5).bind(),
            address = nonBlankStr.bind(),
        )
    }

    val arbNodeFilter = arbitrary {
        NodeFilter(
            capabilities = Arb.set(nonBlankStr, 0..3).bind(),
            machineId = nonBlankStr.orNull(0.5).bind(),
            hasAgent = nonBlankStr.orNull(0.5).bind(),
        )
    }

    // ========== Property 5: NodeRegistry 注册幂等性 ==========
    // Validates: Requirements 4.2, 4.3

    test("Property 5: 首次注册返回 Success，重复注册返回 AlreadyExists，getNode 返回已注册节点") {
        checkAll(100, arbNodeInfo) { node ->
            val registry = InMemoryNodeRegistry()

            // 首次注册应返回 Success
            val first = registry.register(node)
            first.shouldBeInstanceOf<RegisterResult.Success>()
            first.nodeId shouldBe node.nodeId

            // 重复注册应返回 AlreadyExists
            val second = registry.register(node)
            second.shouldBeInstanceOf<RegisterResult.AlreadyExists>()
            second.nodeId shouldBe node.nodeId

            // getNode 应返回已注册节点
            val found = registry.getNode(node.nodeId)
            found.shouldNotBeNull()
            found.nodeId shouldBe node.nodeId
            found.machineId shouldBe node.machineId
        }
    }

    // ========== Property 6: NodeRegistry 心跳正确性 ==========
    // Validates: Requirements 4.4, 4.5

    test("Property 6: 已注册节点心跳返回 Acknowledged 且 lastHeartbeat 更新，未注册节点返回 NodeNotFound") {
        checkAll(100, arbNodeInfo, nonBlankStr) { node, unknownId ->
            val registry = InMemoryNodeRegistry()
            registry.register(node)

            // 已注册节点心跳
            val ack = registry.heartbeat(node.nodeId)
            ack.shouldBeInstanceOf<HeartbeatResult.Acknowledged>()
            ack.nodeId shouldBe node.nodeId

            // lastHeartbeat 应被更新（>= 原始值）
            val updated = registry.getNode(node.nodeId)
            updated.shouldNotBeNull()
            val isUpdated = !updated.lastHeartbeat.isBefore(node.lastHeartbeat)
            isUpdated shouldBe true

            // 未注册节点心跳（确保 unknownId 不等于 node.nodeId）
            val safeUnknownId = if (unknownId == node.nodeId) "${unknownId}_unknown" else unknownId
            val notFound = registry.heartbeat(safeUnknownId)
            notFound.shouldBeInstanceOf<HeartbeatResult.NodeNotFound>()
            notFound.nodeId shouldBe safeUnknownId
        }
    }

    // ========== Property 7: NodeRegistry discover 返回精确匹配集 ==========
    // Validates: Requirements 4.6

    test("Property 7: discover 返回精确匹配 filter 的节点集合") {
        checkAll(100, Arb.list(arbNodeInfo, 1..10), arbNodeFilter) { nodes, filter ->
            val registry = InMemoryNodeRegistry()

            // 注册所有节点（去重 nodeId）
            val uniqueNodes = nodes.distinctBy { it.nodeId }
            uniqueNodes.forEach { registry.register(it) }

            // discover 结果
            val discovered = registry.discover(filter)

            // 期望结果：所有匹配 filter 的节点
            val expected = uniqueNodes.filter { filter.matches(it) }

            discovered.size shouldBe expected.size
            discovered.map { it.nodeId }.toSet() shouldBe expected.map { it.nodeId }.toSet()
        }
    }

    // ========== Property 8: NodeRegistry deregister 移除节点 ==========
    // Validates: Requirements 4.7

    test("Property 8: deregister 后 getNode 返回 null 且 listNodes 不包含该节点") {
        checkAll(100, arbNodeInfo) { node ->
            val registry = InMemoryNodeRegistry()
            registry.register(node)

            // 注销
            registry.deregister(node.nodeId)

            // getNode 应返回 null
            registry.getNode(node.nodeId).shouldBeNull()

            // listNodes 不应包含该节点
            registry.listNodes().map { it.nodeId } shouldNotContain node.nodeId
        }
    }
})
