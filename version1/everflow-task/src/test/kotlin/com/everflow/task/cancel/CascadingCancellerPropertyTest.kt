package com.everflow.task.cancel

import com.everflow.core.event.InMemoryEventBus
import com.everflow.task.hierarchy.TaskHierarchy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 表示一棵随机生成的树结构：根节点 + 所有节点 + 父子边列表
 */
private data class RandomTree(
    val root: String,
    val nodes: List<String>,
    val edges: List<Pair<String, String>>, // parentId -> childId
)

/**
 * CascadingCanceller 属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 CascadingCanceller 的自底向上取消顺序不变量。
 */
class CascadingCancellerPropertyTest : FunSpec({

    // ===== 生成器 =====

    /**
     * 生成随机树结构。
     * 策略：先生成 N 个唯一节点，第一个为根，后续节点随机选择已有节点作为父节点。
     */
    val randomTreeArb: Arb<RandomTree> = arbitrary {
        val nodeCount = Arb.int(2..15).bind()
        val nodes = (0 until nodeCount).map { "node-$it-${Arb.int(0..99999).bind()}" }
        val root = nodes[0]
        val edges = mutableListOf<Pair<String, String>>()

        for (i in 1 until nodes.size) {
            val parentIndex = Arb.int(0 until i).bind()
            edges.add(nodes[parentIndex] to nodes[i])
        }

        RandomTree(root = root, nodes = nodes, edges = edges)
    }

    val reasonArb: Arb<CancellationReason> = arbitrary {
        when (Arb.int(0..5).bind()) {
            0 -> CancellationReason.UserRequested
            1 -> CancellationReason.Timeout
            2 -> CancellationReason.ParentCancelled
            3 -> CancellationReason.SystemShutdown
            4 -> CancellationReason.ResourceExhausted
            else -> CancellationReason.Custom("custom-${Arb.int(0..9999).bind()}")
        }
    }

    // ===== Property 8: CascadingCanceller 自底向上取消顺序 =====
    // Feature: everflow-phase2-advanced, Property 8: CascadingCanceller 自底向上取消顺序
    // **Validates: Requirements 4.1**

    test("Property 8: CascadingCanceller 自底向上取消顺序 — 每个节点的取消时间戳应晚于其所有后代节点的取消时间戳") {
        checkAll(100, randomTreeArb, reasonArb) { tree, reason ->
            // 构建 TaskHierarchy
            val hierarchy = TaskHierarchy()
            for ((parentId, childId) in tree.edges) {
                hierarchy.registerChild(parentId, childId)
            }

            // 为每个节点创建独立的 CancellationToken，并用 AtomicInteger 追踪取消顺序
            val cancelOrder = ConcurrentHashMap<String, Int>()
            val orderCounter = AtomicInteger(0)
            val tokenRegistry = mutableMapOf<String, CancellationToken>()

            for (node in tree.nodes) {
                val token = CancellationToken.create()
                // 添加监听器记录取消顺序
                token.addListener { cancelOrder[node] = orderCounter.getAndIncrement() }
                tokenRegistry[node] = token
            }

            val eventBus = InMemoryEventBus()
            val canceller = CascadingCanceller(hierarchy, tokenRegistry, eventBus)

            // 执行级联取消（从根节点开始）
            canceller.cancelCascading(tree.root, reason)

            // 验证：所有节点都已被取消
            for (node in tree.nodes) {
                tokenRegistry[node]!!.isCancelled() shouldBe true
            }

            // 验证：对于每条父子边，子节点的取消顺序号应小于父节点的取消顺序号
            // （即子节点先被取消）
            for ((parentId, childId) in tree.edges) {
                val childOrder = cancelOrder[childId]!!
                val parentOrder = cancelOrder[parentId]!!
                // 子节点应先于父节点被取消（顺序号更小）
                (childOrder < parentOrder) shouldBe true
            }

            // 更强的验证：对于任意节点，其所有后代的取消顺序号都应小于该节点
            for (node in tree.nodes) {
                val descendants = hierarchy.getAllDescendants(node)
                val nodeOrder = cancelOrder[node]!!
                for (descendant in descendants) {
                    val descendantOrder = cancelOrder[descendant]!!
                    (descendantOrder < nodeOrder) shouldBe true
                }
            }
        }
    }
})
