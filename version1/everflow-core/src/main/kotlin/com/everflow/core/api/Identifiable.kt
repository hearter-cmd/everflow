package com.everflow.core.api

/**
 * 可标识接口
 *
 * DDD 实体（Entity）的核心特征：具有唯一标识。
 * 所有需要唯一标识的领域对象都应实现此接口。
 */
interface Identifiable<T> {
    val id: T
}

/** 字符串 ID 的便捷特化 */
interface StringIdentifiable : Identifiable<String>

/**
 * 可命名接口
 *
 * 提供人类可读的名称标识，常用于插件、Agent、工具等组件。
 */
interface Named {
    val name: String
}

/**
 * 可描述接口
 *
 * 为组件提供描述信息，用于文档生成和调试输出。
 */
interface Describable {
    val description: String
}

/**
 * 带版本的接口
 *
 * 用于插件、协议等需要版本管理的组件。
 */
interface Versioned {
    val version: String
}

/**
 * 可优先级排序接口
 *
 * 用于 Plugin Manifest 和 Hook 等需要按优先级排序的组件。
 * 数字越大优先级越高。
 */
interface Prioritized {
    val priority: Int get() = 0
}
