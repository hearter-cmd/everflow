package com.everflow.task.model

/**
 * 任务优先级枚举
 *
 * 6 级优先级，level 值越大优先级越高。
 * Kotlin 枚举天然实现 Comparable（按 ordinal 排序），
 * 此处 ordinal 顺序与 level 一致。
 */
enum class TaskPriority(val level: Int) : Comparable<TaskPriority> {
    LOWEST(1),
    LOW(2),
    NORMAL(3),
    HIGH(4),
    HIGHEST(5),
    CRITICAL(6),
}
