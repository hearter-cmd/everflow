package com.everflow.task.dependency

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

class DependencyGraphTest : FunSpec({

    // ===== 辅助函数 =====

    /** 生成随机 DAG 的 Arb：N 个任务 t0..tN-1，ti 只能依赖 t0..ti-1 */
    val dagArb = arbitrary {
        val n = Arb.int(1..20).bind()
        val edges = mutableMapOf<String, Set<String>>()
        for (i in 0 until n) {
            val taskId = "t$i"
            if (i == 0) {
                edges[taskId] = emptySet()
            } else {
                // 每个任务随机选择 0..i-1 中的一些作为依赖
                val depCount = Arb.int(0..i).bind()
                val deps = if (depCount == 0) {
                    emptySet()
                } else {
                    (0 until i).shuffled().take(depCount).map { "t$it" }.toSet()
                }
                edges[taskId] = deps
            }
        }
        edges
    }

    fun buildGraph(edges: Map<String, Set<String>>): DependencyGraph {
        val graph = DependencyGraph()
        for ((taskId, deps) in edges) {
            graph.addTask(taskId, deps)
        }
        return graph
    }

    // ===== 单元测试 =====

    test("addTask — 注册任务及依赖") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B", setOf("A"))

        graph.getDependencies("B") shouldBe setOf("A")
        graph.getDependents("A") shouldBe setOf("B")
    }

    test("addTask — 无依赖任务") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.getDependencies("A") shouldBe emptySet()
        graph.getDependents("A") shouldBe emptySet()
    }

    test("addTask — 多个依赖") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B")
        graph.addTask("C", setOf("A", "B"))

        graph.getDependencies("C") shouldBe setOf("A", "B")
        graph.getDependents("A") shouldBe setOf("C")
        graph.getDependents("B") shouldBe setOf("C")
    }

    test("removeTask — 移除任务及其边") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B", setOf("A"))
        graph.addTask("C", setOf("B"))

        graph.removeTask("B")

        graph.getDependencies("B") shouldBe emptySet()
        graph.getDependents("B") shouldBe emptySet()
        graph.getDependents("A") shouldBe emptySet()
        graph.getDependencies("C") shouldBe emptySet()
    }

    test("getDependencies — 不存在的任务返回空集") {
        val graph = DependencyGraph()
        graph.getDependencies("nonexistent") shouldBe emptySet()
    }

    test("getDependents — 不存在的任务返回空集") {
        val graph = DependencyGraph()
        graph.getDependents("nonexistent") shouldBe emptySet()
    }

    test("hasCycle — 无环图返回 false") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B", setOf("A"))
        graph.addTask("C", setOf("A", "B"))

        graph.hasCycle() shouldBe false
    }

    test("hasCycle — 有环图返回 true") {
        val graph = DependencyGraph()
        graph.addTask("A", setOf("C"))
        graph.addTask("B", setOf("A"))
        graph.addTask("C", setOf("B"))

        graph.hasCycle() shouldBe true
    }

    test("hasCycle — 自环返回 true") {
        val graph = DependencyGraph()
        graph.addTask("A", setOf("A"))

        graph.hasCycle() shouldBe true
    }

    test("topologicalSort — 简单 DAG") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B", setOf("A"))
        graph.addTask("C", setOf("A", "B"))

        val sorted = graph.topologicalSort()
        sorted.indexOf("A") shouldBe 0
        (sorted.indexOf("B") < sorted.indexOf("C")) shouldBe true
    }

    test("topologicalSort — 有环抛 IllegalStateException") {
        val graph = DependencyGraph()
        graph.addTask("A", setOf("B"))
        graph.addTask("B", setOf("A"))

        shouldThrow<IllegalStateException> {
            graph.topologicalSort()
        }
    }

    test("getParallelGroups — 简单 DAG") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B")
        graph.addTask("C", setOf("A", "B"))
        graph.addTask("D", setOf("C"))

        val groups = graph.getParallelGroups()
        groups shouldHaveSize 3
        groups[0] shouldBe setOf("A", "B")
        groups[1] shouldBe setOf("C")
        groups[2] shouldBe setOf("D")
    }

    test("getParallelGroups — 空图返回空列表") {
        val graph = DependencyGraph()
        graph.getParallelGroups() shouldBe emptyList()
    }

    test("getParallelGroups — 有环抛 IllegalStateException") {
        val graph = DependencyGraph()
        graph.addTask("A", setOf("B"))
        graph.addTask("B", setOf("A"))

        shouldThrow<IllegalStateException> {
            graph.getParallelGroups()
        }
    }

    test("getParallelGroups — 全部独立任务在同一组") {
        val graph = DependencyGraph()
        graph.addTask("A")
        graph.addTask("B")
        graph.addTask("C")

        val groups = graph.getParallelGroups()
        groups shouldHaveSize 1
        groups[0] shouldBe setOf("A", "B", "C")
    }

    // ===== Property 10: DependencyGraph 无环检测 =====
    // **Validates: Requirements 8.3, 8.4**

    test("Property 10: DependencyGraph 无环检测 — DAG 返回 false") {
        checkAll(100, dagArb) { edges ->
            val graph = buildGraph(edges)
            graph.hasCycle() shouldBe false
        }
    }

    test("Property 10: DependencyGraph 无环检测 — 有环图返回 true") {
        // 生成链式 DAG (t0 → t1 → ... → tN-1) 后添加回边 t0 依赖 t(N-1) 制造环
        val cyclicGraphArb = arbitrary {
            val n = Arb.int(2..15).bind()
            val edges = mutableMapOf<String, Set<String>>()
            // 构建链：每个 ti 依赖 t(i-1)，保证 t0 到 t(n-1) 有路径
            for (i in 0 until n) {
                val taskId = "t$i"
                edges[taskId] = if (i == 0) emptySet() else setOf("t${i - 1}")
            }
            // 添加回边：让 t0 依赖 t(n-1)，制造环
            edges["t0"] = (edges["t0"] ?: emptySet()) + "t${n - 1}"
            edges
        }

        checkAll(100, cyclicGraphArb) { edges ->
            val graph = buildGraph(edges)
            graph.hasCycle() shouldBe true
        }
    }

    // ===== Property 11: DependencyGraph 拓扑排序有效性 =====
    // **Validates: Requirements 8.5**

    test("Property 11: DependencyGraph 拓扑排序有效性") {
        checkAll(100, dagArb) { edges ->
            val graph = buildGraph(edges)
            val sorted = graph.topologicalSort()

            // 所有任务都在排序结果中
            sorted.toSet() shouldBe edges.keys

            // 对于每条边 (dep → task)，dep 应在 task 之前
            val indexMap = sorted.withIndex().associate { (idx, id) -> id to idx }
            for ((taskId, deps) in edges) {
                for (dep in deps) {
                    (indexMap[dep]!! < indexMap[taskId]!!) shouldBe true
                }
            }
        }
    }

    // ===== Property 12: DependencyGraph 并行分组正确性 =====
    // **Validates: Requirements 8.7**

    test("Property 12: DependencyGraph 并行分组正确性") {
        checkAll(100, dagArb) { edges ->
            val graph = buildGraph(edges)
            val groups = graph.getParallelGroups()

            // (3) 所有组的并集等于所有任务
            val allTasks = groups.flatMap { it }.toSet()
            allTasks shouldBe edges.keys

            // 构建 taskId → groupIndex 映射
            val groupIndex = mutableMapOf<String, Int>()
            groups.forEachIndexed { idx, group ->
                for (taskId in group) {
                    groupIndex[taskId] = idx
                }
            }

            for ((taskId, deps) in edges) {
                val taskGroup = groupIndex[taskId]!!

                // (1) 同组内的任务互不依赖
                for (other in groups[taskGroup]) {
                    if (other != taskId) {
                        (other !in deps) shouldBe true
                        (taskId !in (edges[other] ?: emptySet())) shouldBe true
                    }
                }

                // (2) 所有依赖在更早的组中
                for (dep in deps) {
                    (groupIndex[dep]!! < taskGroup) shouldBe true
                }
            }
        }
    }
})
