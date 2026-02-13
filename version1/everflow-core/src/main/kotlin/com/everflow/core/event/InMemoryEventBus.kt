package com.everflow.core.event

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.reflect.KClass

/**
 * 内存事件总线实现
 *
 * 基于 Kotlin SharedFlow 和 ConcurrentHashMap 的进程内事件总线。
 * 适用于单体应用场景，分布式场景可替换为 NATS/Redis Streams 实现。
 *
 * 线程安全：
 * - 使用 CopyOnWriteArrayList 保护 handler 列表
 * - 使用 ConcurrentHashMap 保护 handler 索引
 * - SharedFlow 本身是线程安全的
 *
 * @param replayCount 事件重放数量（新订阅者可接收的历史事件数）
 * @param bufferCapacity 缓冲区容量（防止生产者过快时丢事件）
 */
class InMemoryEventBus(
    replayCount: Int = 0,
    bufferCapacity: Int = 1000,
) : EventBus {

    private val logger = LoggerFactory.getLogger(InMemoryEventBus::class.java)

    /** 类型化 handler 索引 */
    private val typedHandlers = ConcurrentHashMap<KClass<*>, CopyOnWriteArrayList<EventHandler<*>>>()

    /** 全局 handler 列表 */
    private val globalHandlers = CopyOnWriteArrayList<EventHandler<Event>>()

    /** 共享事件流 */
    private val eventFlow = MutableSharedFlow<Event>(
        replay = replayCount,
        extraBufferCapacity = bufferCapacity,
    )

    override suspend fun publish(event: Event) {
        logger.debug("Publishing event: {} from {}", event.eventType, event.source)

        // 发送到 SharedFlow（供 Flow 订阅者消费）
        eventFlow.emit(event)

        // 调用类型化 handler
        typedHandlers[event::class]?.forEach { handler ->
            try {
                @Suppress("UNCHECKED_CAST")
                (handler as EventHandler<Event>).handle(event)
            } catch (e: Exception) {
                logger.error(
                    "Error in event handler for {}: {}",
                    event.eventType, e.message, e,
                )
            }
        }

        // 调用全局 handler
        globalHandlers.forEach { handler ->
            try {
                handler.handle(event)
            } catch (e: Exception) {
                logger.error(
                    "Error in global event handler for {}: {}",
                    event.eventType, e.message, e,
                )
            }
        }
    }

    override fun <T : Event> subscribe(eventType: KClass<T>, handler: EventHandler<T>) {
        typedHandlers.getOrPut(eventType) { CopyOnWriteArrayList() }.add(handler)
        logger.debug("Subscribed handler for event type: {}", eventType.simpleName)
    }

    override fun subscribeAll(handler: EventHandler<Event>) {
        globalHandlers.add(handler)
        logger.debug("Subscribed global handler")
    }

    override fun <T : Event> unsubscribe(eventType: KClass<T>, handler: EventHandler<T>) {
        typedHandlers[eventType]?.remove(handler)
    }

    override fun unsubscribeAll(handler: EventHandler<Event>) {
        globalHandlers.remove(handler)
    }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Event> asFlow(eventType: KClass<T>): Flow<T> =
        eventFlow.asSharedFlow()
            .filter { eventType.isInstance(it) }
            .map { it as T }

    override fun asFlow(): Flow<Event> = eventFlow.asSharedFlow()

    override fun subscriberCount(): Int {
        val typedCount = typedHandlers.values.sumOf { it.size }
        return typedCount + globalHandlers.size
    }

    /** 清除所有订阅者（用于测试） */
    fun clear() {
        typedHandlers.clear()
        globalHandlers.clear()
    }
}
