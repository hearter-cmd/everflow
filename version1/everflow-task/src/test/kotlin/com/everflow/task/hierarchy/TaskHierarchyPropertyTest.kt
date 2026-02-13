package com.everflow.task.hierarchy

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

/**
 * 表示一棵随机生成的树结构：节点列表 + 父子边列表
 */
private data class RandomTree(
    val root: String,
    val nodes: List<String>,
    val edges: List<Pair<String, String>>, // parentId -> childId
)

/**
 * TaskHierarchy 属性测试
 *
 * 使用 Kotest Property-Based Testing 验证 TaskHierarchy 的核心不变量。
 */
class TaskHierarchyPropertyTest : FunSpec({

    // ===== 生成器 =====

    /** 生成唯一的 taskId */
    val taskIdArb: Arb<String> = arbitrary {
        "task-${Arb.string(1..10).bind()}-${Arb.int(0..99999).bind()}"
    }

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
            // 随机选择 [0, i) 中的一个节点作为父节点
            val parentIndex = Arb.int(0 until i).bind()
            edges.add(nodes[parentIndex] to nodes[i])
        }

        RandomTree(root = root, nodes = nodes, edges = edges)
    }

    /**
     * 生成随机链（线性层级），用于测试 getAncestors 的有序性。
     */
    val randomChainArb: Arb<List<String>> = arbitrary {
        val depth = Arb.int(2..10).bind()
        (0 until depth).map { "chain-$it-${Arb.int(0..99999).bind()}" }
    }

    // ===== Property 5: TaskHierarchy 注册/注销往返一致性 =====
    // Feature: everflow-phase2-advanced, Property 5: TaskHierarchy 注册/注销往返一致性
    // **Validates: Requirements 3.1, 3.2**

    test("Property 5: TaskHierarchy 注册/注销往返一致性 — 注册后逐一注销所有任务，应恢复到空状态") {
        checkAll(100, randomTreeArb) { tree ->
            val hierarchy = TaskHierarchy()

            // 注册所有父子关系
            for ((parentId, childId) in tree.edges) {
                hierarchy.registerChild(parentId, childId)
            }

            // 验证注册成功：每条边的关系都存在
            for ((parentId, childId) in tree.edges) {
                hierarchy.getParent(childId) shouldBe parentId
                hierarchy.getChildren(parentId).contains(childId) shouldBe true
            }

            // 逐一注销所有节点（从叶子到根，即逆序）
            for (node in tree.nodes.reversed()) {
                hierarchy.unregister(node)
            }

            // 验证恢复到空状态：所有节点无父子关系
            for (node in tree.nodes) {
                hierarchy.getChildren(node).shouldBeEmpty()
                hierarchy.getParent(node) shouldBe null
            }
        }
    }

    // ===== Property 6: TaskHierarchy getAllDescendants 完整性 =====
    // Feature: everflow-phase2-advanced, Property 6: TaskHierarchy getAllDescendants 完整性
    // **Validates: Requirements 3.3**

    test("Property 6: TaskHierarchy getAllDescendants 完整性 — 返回的集合应包含且仅包含从指定节点可达的所有后代节点") {
        checkAll(100, randomTreeArb) { tree ->
            val hierarchy = TaskHierarchy()

            // 注册所有父子关系
            for ((parentId, childId) in tree.edges) {
                hierarchy.registerChild(parentId, childId)
            }

            // 对每个节点，计算期望的后代集合并与 getAllDescendants 比较
            for (node in tree.nodes) {
                val expectedDescendants = computeExpectedDescendants(node, tree.edges)
                val actualDescendants = hierarchy.getAllDescendants(node)
                actualDescendants shouldBe expectedDescendants
            }
        }
    }

    // ===== Property 7: TaskHierarchy getAncestors 有序性 =====
    // Feature: everflow-phase2-advanced, Property 7: TaskHierarchy getAncestors 有序性
    // **Validates: Requirements 3.4**

    test("Property 7: TaskHierarchy getAncestors 有序性 — 从直接父级到根节点，列表长度等于节点深度") {
        checkAll(100, randomChainArb) { chain ->
            val hierarchy = TaskHierarchy()

            // 注册链式层级: chain[0] -> chain[1] -> ... -> chain[n-1]
            for (i in 0 until chain.size - 1) {
                hierarchy.registerChild(chain[i], chain[i + 1])
            }

            // 对链中每个节点验证 getAncestors
            for (i in chain.indices) {
                val ancestors = hierarchy.getAncestors(chain[i])
                val expectedDepth = i // 根节点深度为 0，第 i 个节点深度为 i

                // 长度等于深度
                ancestors.size shouldBe expectedDepth

                // 顺序：从直接父级到根
                val expectedAncestors = (i - 1 downTo 0).map { chain[it] }
                ancestors.shouldContainExactly(expectedAncestors)
            }
        }
    }

    // 同时验证树形结构中的 getAncestors
    test("Property 7 补充: TaskHierarchy getAncestors 有序性 — 树形结构中任意节点的祖先有序且长度等于深度") {
        checkAll(100, randomTreeArb) { tree ->
            val hierarchy = TaskHierarchy()

            // 注册所有父子关系
            for ((parentId, childId) in tree.edges) {
                hierarchy.registerChild(parentId, childId)
            }

            // 构建 parentMap 用于计算期望祖先
            val parentMap = tree.edges.associate { (p, c) -> c to p }

            for (node in tree.nodes) {
                val ancestors = hierarchy.getAncestors(node)

                // 计算期望祖先列表（从直接父级到根）
                val expectedAncestors = mutableListOf<String>()
                var current = parentMap[node]
                while (current != null) {
                    expectedAncestors.add(current)
                    current = parentMap[current]
                }

                // 长度等于深度
                ancestors.size shouldBe expectedAncestors.size

                // 顺序一致
                ancestors.shouldContainExactly(expectedAncestors)
            }
        }
    }
})

/**
 * 辅助函数：通过 BFS 计算从指定节点可达的所有后代节点（基于边列表）
 */
private fun computeExpectedDescendants(nodeId: String, edges: List<Pair<String, String>>): Set<String> {
    // 构建 parentId -> Set<childId> 映射
    val childrenMap = mutableMapOf<String, MutableSet<String>>()
    for ((parent, child) in edges) {
        childrenMap.getOrPut(parent) { mutableSetOf() }.add(child)
    }

    val result = mutableSetOf<String>()
    val queue = ArrayDeque(childrenMap[nodeId] ?: emptySet())
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        if (result.add(current)) {
            queue.addAll(childrenMap[current] ?: emptySet())
        }
    }
    return result
}
