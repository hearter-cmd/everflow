package com.everflow.core.api

/**
 * 可配置接口
 *
 * 策略模式的一部分：允许在运行时注入不同配置。
 * 泛型参数 T 约束了配置的类型安全。
 */
interface Configurable<T : Any> {

    /** 配置组件 */
    fun configure(config: T)

    /** 获取当前配置 */
    fun getConfig(): T
}

/**
 * 可重新配置接口
 *
 * 支持运行时热更新配置，无需重启组件。
 * 实现者需确保配置变更的线程安全性。
 */
interface Reconfigurable<T : Any> : Configurable<T> {

    /**
     * 重新配置（运行时）
     *
     * 实现者应确保：
     * 1. 新旧配置的平滑切换
     * 2. 配置变更的原子性
     * 3. 失败时回滚到旧配置
     */
    suspend fun reconfigure(config: T)
}
