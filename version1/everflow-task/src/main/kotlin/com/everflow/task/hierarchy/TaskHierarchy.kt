package com.everflow.task.hierarchy

import java.util.concurrent.ConcurrentHashMap

/**
 * 父子任务层级管理器
 *
 * 维护双向映射：parent → children, child → parent。
 * 线程安全：使用 ConcurrentHashMap。
 */
class TaskHierarchy {
    /** parentId → Set<childId> */
    private val children = ConcurrentHashMap<String, MutableSet<String>>()
    /** childId → parentId */
    private val parents = ConcurrentHashMap<String, String>()

    fun registerChild(parentId: String, childId: String) {
        children.getOrPut(parentId) { ConcurrentHashMap.newKeySet() }.add(childId)
        parents[childId] = parentId
    }

    fun unregister(taskId: String) {
        // 移除作为子节点的记录
        val parentId = parents.remove(taskId)
        if (parentId != null) {
            children[parentId]?.remove(taskId)
        }
        // 移除作为父节点的记录（子节点变为孤儿）
        val childIds = children.remove(taskId)
        childIds?.forEach { parents.remove(it) }
    }

    fun getChildren(parentId: String): Set<String> =
        children[parentId]?.toSet() ?: emptySet()

    fun getParent(childId: String): String? = parents[childId]

    fun getAllDescendants(taskId: String): Set<String> {
        val result = mutableSetOf<String>()
        val queue = ArrayDeque(getChildren(taskId))
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (result.add(current)) {
                queue.addAll(getChildren(current))
            }
        }
        return result
    }

    fun getAncestors(taskId: String): List<String> {
        val result = mutableListOf<String>()
        var current = getParent(taskId)
        while (current != null) {
            result.add(current)
            current = getParent(current)
        }
        return result
    }
}
