package com.everflow.task.dependency

/**
 * 依赖图 — 管理任务间的依赖关系
 *
 * 支持环检测（DFS + 递归栈）、拓扑排序（DFS 后序反转）、并行分组。
 * 线程安全：所有变更操作使用 @Synchronized 保护。
 */
class DependencyGraph {

    /** adjacency: taskId → 直接依赖（前驱） */
    private val dependencies: MutableMap<String, MutableSet<String>> = mutableMapOf()

    /** reverse adjacency: taskId → 直接后继 */
    private val dependents: MutableMap<String, MutableSet<String>> = mutableMapOf()

    /**
     * 注册任务及其依赖
     *
     * @param taskId 任务 ID
     * @param dependencies 该任务依赖的任务 ID 集合（前驱）
     */
    @Synchronized
    fun addTask(taskId: String, dependencies: Set<String> = emptySet()) {
        this.dependencies.getOrPut(taskId) { mutableSetOf() }.addAll(dependencies)
        this.dependents.getOrPut(taskId) { mutableSetOf() }
        for (dep in dependencies) {
            this.dependencies.getOrPut(dep) { mutableSetOf() }
            this.dependents.getOrPut(dep) { mutableSetOf() }.add(taskId)
        }
    }

    /**
     * 移除任务及其所有边
     */
    @Synchronized
    fun removeTask(taskId: String) {
        val deps = this.dependencies.remove(taskId) ?: return
        for (dep in deps) {
            this.dependents[dep]?.remove(taskId)
        }
        val succs = this.dependents.remove(taskId) ?: return
        for (succ in succs) {
            this.dependencies[succ]?.remove(taskId)
        }
    }

    /**
     * 返回直接依赖（前驱）
     */
    fun getDependencies(taskId: String): Set<String> =
        dependencies[taskId]?.toSet() ?: emptySet()

    /**
     * 返回直接后继
     */
    fun getDependents(taskId: String): Set<String> =
        dependents[taskId]?.toSet() ?: emptySet()

    /**
     * 环检测 — DFS + 递归栈
     *
     * @return true 如果图中存在环
     */
    fun hasCycle(): Boolean {
        val visited = mutableSetOf<String>()
        val recursionStack = mutableSetOf<String>()

        fun dfs(node: String): Boolean {
            visited.add(node)
            recursionStack.add(node)
            val successors = dependents[node] ?: emptySet()
            for (next in successors) {
                if (next in recursionStack) return true
                if (next !in visited && dfs(next)) return true
            }
            recursionStack.remove(node)
            return false
        }

        for (node in dependencies.keys) {
            if (node !in visited && dfs(node)) return true
        }
        return false
    }

    /**
     * 拓扑排序 — DFS 后序反转
     *
     * @return 有效的拓扑排序列表（依赖在前，被依赖者在后）
     * @throws IllegalStateException 如果图中存在环
     */
    fun topologicalSort(): List<String> {
        if (hasCycle()) {
            throw IllegalStateException("Cannot perform topological sort: graph contains a cycle")
        }

        val visited = mutableSetOf<String>()
        val postOrder = mutableListOf<String>()

        fun dfs(node: String) {
            visited.add(node)
            val successors = dependents[node] ?: emptySet()
            for (next in successors) {
                if (next !in visited) dfs(next)
            }
            postOrder.add(node)
        }

        for (node in dependencies.keys) {
            if (node !in visited) dfs(node)
        }

        return postOrder.reversed()
    }

    /**
     * 并行分组 — 按依赖深度分组
     *
     * 同一组内的任务互不依赖，可并行执行。
     * 组按依赖深度排序：第 0 组无依赖，第 N 组的所有依赖在 0..N-1 组中。
     *
     * @return 分组列表，每组为可并行执行的任务 ID 集合
     * @throws IllegalStateException 如果图中存在环
     */
    fun getParallelGroups(): List<Set<String>> {
        if (hasCycle()) {
            throw IllegalStateException("Cannot compute parallel groups: graph contains a cycle")
        }

        if (dependencies.isEmpty()) return emptyList()

        // 计算每个节点的深度（最长路径从根到该节点）
        val depth = mutableMapOf<String, Int>()

        fun computeDepth(node: String): Int {
            depth[node]?.let { return it }
            val deps = dependencies[node] ?: emptySet()
            val d = if (deps.isEmpty()) 0 else deps.maxOf { computeDepth(it) } + 1
            depth[node] = d
            return d
        }

        for (node in dependencies.keys) {
            computeDepth(node)
        }

        // 按深度分组
        val maxDepth = depth.values.maxOrNull() ?: 0
        val groups = (0..maxDepth).map { d ->
            depth.filterValues { it == d }.keys.toSet()
        }

        return groups.filter { it.isNotEmpty() }
    }
}
