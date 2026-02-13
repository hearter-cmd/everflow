package com.everflow.core.event

import kotlinx.coroutines.flow.Flow
import kotlin.reflect.KClass

/**
 * 事件处理器 — 函数式接口
 *
 * 事件驱动架构中的消费者角色。
 * 使用 suspend 支持异步处理。
 */
fun interface EventHandler<in T : Event> {
    suspend fun handle(event: T)
}

/**
 * 事件总线接口
 *
 * 模块解耦的核心基础设施，实现发布/订阅模式。
 * 对应架构文档中 EventBus 的定义。
 *
 * 设计模式：
 * - 观察者模式（Observer Pattern）
 * - 中介者模式（Mediator Pattern）
 *
 * 支持特性：
 * - 类型安全的事件订阅
 * - 全局事件监听
 * - 响应式 Flow 集成
 * - 异步非阻塞
 */
interface EventBus {

    /**
     * 发布事件
     *
     * 将事件分发给所有匹配的订阅者。
     * 订阅者按注册顺序依次调用。
     */
    suspend fun publish(event: Event)

    /**
     * 订阅特定类型的事件
     *
     * @param eventType 事件的 KClass
     * @param handler 事件处理器
     */
    fun <T : Event> subscribe(eventType: KClass<T>, handler: EventHandler<T>)

    /**
     * 订阅所有事件
     */
    fun subscribeAll(handler: EventHandler<Event>)

    /**
     * 取消订阅
     */
    fun <T : Event> unsubscribe(eventType: KClass<T>, handler: EventHandler<T>)

    /**
     * 取消全局订阅
     */
    fun unsubscribeAll(handler: EventHandler<Event>)

    /**
     * 获取指定类型的事件流
     *
     * 基于 Kotlin Flow 的响应式 API，支持背压。
     */
    fun <T : Event> asFlow(eventType: KClass<T>): Flow<T>

    /**
     * 获取所有事件流
     */
    fun asFlow(): Flow<Event>

    /**
     * 当前订阅者数量（用于监控）
     */
    fun subscriberCount(): Int
}

// ========== 扩展函数：便捷订阅 ==========

/** 类型推断版本的订阅 */
inline fun <reified T : Event> EventBus.subscribe(handler: EventHandler<T>) {
    subscribe(T::class, handler)
}

/** Lambda 版本的订阅 */
inline fun <reified T : Event> EventBus.on(crossinline handler: suspend (T) -> Unit) {
    subscribe(T::class, EventHandler { handler(it) })
}

/** 类型推断版本的事件流 */
inline fun <reified T : Event> EventBus.flowOf(): Flow<T> = asFlow(T::class)
