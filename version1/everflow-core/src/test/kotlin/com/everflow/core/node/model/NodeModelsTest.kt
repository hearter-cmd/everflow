package com.everflow.core.node.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.set
import io.kotest.property.checkAll

class NodeModelsTest : FunSpec({

    val nonBlankStr = arbitrary {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val len = Arb.int(1..20).bind()
        (1..len).map { chars[Arb.int(chars.indices).bind()] }.joinToString("")
    }

    val blankStr = arbitrary {
        val len = Arb.int(0..10).bind()
        " ".repeat(len)
    }

    val arbNodeInfo = arbitrary {
        NodeInfo(
            nodeId = nonBlankStr.bind(),
            machineId = nonBlankStr.bind(),
            agentIds = Arb.list(nonBlankStr, 0..5).bind(),
            capabilities = Arb.set(nonBlankStr, 0..5).bind(),
        )
    }

    val arbNodeFilter = arbitrary {
        NodeFilter(
            capabilities = Arb.set(nonBlankStr, 0..3).bind(),
            machineId = nonBlankStr.orNull(0.5).bind(),
            hasAgent = nonBlankStr.orNull(0.5).bind(),
        )
    }

    // ========== Property 1: 值对象拒绝非法空白字段（NodeInfo 部分） ==========
    // Validates: Requirements 2.1

    test("Property 1: NodeInfo 拒绝空白 nodeId") {
        checkAll(100, blankStr, nonBlankStr) { blankId, machineId ->
            shouldThrow<IllegalArgumentException> {
                NodeInfo(nodeId = blankId, machineId = machineId)
            }
        }
    }

    test("Property 1: NodeInfo 拒绝空白 machineId") {
        checkAll(100, nonBlankStr, blankStr) { nodeId, blankMachineId ->
            shouldThrow<IllegalArgumentException> {
                NodeInfo(nodeId = nodeId, machineId = blankMachineId)
            }
        }
    }

    test("Property 1: NodeInfo 接受非空白 nodeId 和 machineId") {
        checkAll(100, nonBlankStr, nonBlankStr) { nodeId, machineId ->
            val node = NodeInfo(nodeId = nodeId, machineId = machineId)
            node.nodeId shouldBe nodeId
            node.machineId shouldBe machineId
        }
    }

    // ========== Property 4: NodeFilter 匹配使用 AND 语义 ==========
    // Validates: Requirements 2.2, 2.3

    test("Property 4: NodeFilter.matches 使用 AND 语义") {
        checkAll(100, arbNodeInfo, arbNodeFilter) { node, filter ->
            val capMatch = filter.capabilities.isEmpty() || node.capabilities.containsAll(filter.capabilities)
            val machineMatch = filter.machineId == null || filter.machineId == node.machineId
            val agentMatch = filter.hasAgent == null || filter.hasAgent in node.agentIds

            val expected = capMatch && machineMatch && agentMatch
            filter.matches(node) shouldBe expected
        }
    }
})
