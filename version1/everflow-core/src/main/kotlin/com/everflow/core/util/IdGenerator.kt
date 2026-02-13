package com.everflow.core.util

import com.everflow.core.model.EntityId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * ID 生成器 — 工具类
 *
 * 提供多种 ID 生成策略，支持前缀化、时间戳化等模式。
 * 线程安全，适用于高并发场景。
 *
 * 设计模式：策略模式 + 工厂方法
 */
object IdGenerator {

    private val counter = AtomicLong(0)

    // ========== UUID 系列 ==========

    /** 生成标准 UUID */
    fun uuid(): String = UUID.randomUUID().toString()

    /** 生成短 UUID（前 8 位） */
    fun shortUuid(): String = UUID.randomUUID().toString().replace("-", "").take(8)

    /** 生成不含连字符的紧凑 UUID */
    fun compactUuid(): String = UUID.randomUUID().toString().replace("-", "")

    // ========== 带前缀的 ID ==========

    /** 生成带前缀的 ID: {prefix}_{shortUuid} */
    fun withPrefix(prefix: String): String = "${prefix}_${shortUuid()}"

    /** 生成 Agent ID */
    fun agentId(): String = withPrefix("agent")

    /** 生成任务 ID */
    fun taskId(): String = withPrefix("task")

    /** 生成会话 ID */
    fun sessionId(): String = withPrefix("session")

    /** 生成工作流 ID */
    fun workflowId(): String = withPrefix("workflow")

    /** 生成事件 ID */
    fun eventId(): String = withPrefix("evt")

    /** 生成 Hook ID */
    fun hookId(): String = withPrefix("hook")

    /** 生成消息 ID */
    fun messageId(): String = withPrefix("msg")

    // ========== EntityId 工厂 ==========

    /** 生成带类型的 EntityId */
    fun entityId(prefix: String): EntityId {
        val id = withPrefix(prefix)
        return EntityId(value = id, prefix = prefix)
    }

    // ========== 其他 ID 策略 ==========

    /** 单调递增序列号（进程内唯一） */
    fun sequential(): Long = counter.incrementAndGet()

    /** 时间戳 ID: {epochMillis}_{shortUuid} */
    fun timestampId(): String = "${System.currentTimeMillis()}_${shortUuid()}"

    /** 重置序列计数器（仅用于测试） */
    internal fun resetCounter() {
        counter.set(0)
    }
}
