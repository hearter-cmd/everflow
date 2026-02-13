package com.everflow.task.api

import com.everflow.task.model.Task

/**
 * 任务队列接口 — 端口
 *
 * 定义任务队列的基本操作：入队、出队、查看、大小、判空。
 * 实现类需保证线程安全。
 */
interface TaskQueue {
    /** 将任务加入队列 */
    fun enqueue(task: Task)

    /** 取出并移除最高优先级任务，队列为空时返回 null */
    fun dequeue(): Task?

    /** 查看最高优先级任务但不移除，队列为空时返回 null */
    fun peek(): Task?

    /** 当前队列中的任务数量 */
    fun size(): Int

    /** 队列是否为空 */
    fun isEmpty(): Boolean
}
