package com.everflow.task.api

import com.everflow.core.api.Lifecycle
import com.everflow.task.model.*

/**
 * 任务管理器接口 — 端口
 *
 * 统一管理任务的创建、状态更新、完成、取消和重试。
 * 实现 Lifecycle 接口，支持启动/停止管理。
 */
interface TaskManager : Lifecycle {

    /** 创建任务（无依赖则自动入队） */
    suspend fun create(definition: TaskDefinition): Task

    /** 批量创建 */
    suspend fun createBatch(definitions: List<TaskDefinition>): List<Task>

    /** 获取任务 */
    fun get(taskId: String): Task?

    /** 更新状态 */
    suspend fun updateState(taskId: String, state: TaskState, reason: String? = null): Task?

    /** 分配给 Agent */
    suspend fun assign(taskId: String, agentId: String): Task?

    /** 标记完成 */
    suspend fun complete(taskId: String, result: TaskResult): Task?

    /** 取消任务 */
    suspend fun cancel(taskId: String, reason: String): Task?

    /** 重试任务 */
    suspend fun retry(taskId: String): Task?

    /** 查询任务 */
    fun query(filter: TaskFilter): List<Task>
}
