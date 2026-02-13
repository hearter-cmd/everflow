package com.everflow.task.queue

import com.everflow.task.api.TaskQueue
import com.everflow.task.model.Task
import java.util.PriorityQueue

/**
 * 优先级任务队列 — 适配器
 *
 * 按优先级降序排列（CRITICAL 优先），同优先级按 createdAt 升序（先创建先出队）。
 * 线程安全：所有操作使用 @Synchronized 保护。
 */
class PriorityTaskQueue : TaskQueue {

    private val queue = PriorityQueue<Task>(
        compareByDescending<Task> { it.priority.level }
            .thenBy { it.createdAt },
    )

    @Synchronized
    override fun enqueue(task: Task) {
        queue.add(task)
    }

    @Synchronized
    override fun dequeue(): Task? = queue.poll()

    @Synchronized
    override fun peek(): Task? = queue.peek()

    @Synchronized
    override fun size(): Int = queue.size

    @Synchronized
    override fun isEmpty(): Boolean = queue.isEmpty()
}
