package com.everflow.core.event

import com.everflow.core.model.Metadata
import com.everflow.core.model.TokenUsage
import com.everflow.core.util.IdGenerator
import com.everflow.core.util.TimeUtils
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

/**
 * 事件基础接口
 *
 * 对应 protocols/core/event.proto 中的 Event 消息。
 * 事件类型采用 "domain.action" 命名约定（字符串），不用枚举，
 * 新增事件类型无需修改协议文件。
 *
 * 设计模式：观察者模式（Observer Pattern）的消息载体
 */
interface Event {
    val eventId: String
    val eventType: String
    val source: String
    val timestamp: Instant
    val metadata: Metadata
}

/**
 * 基础事件实现
 *
 * 提供事件的通用属性，子类只需关注业务载荷。
 * 使用模板方法模式，eventType 由子类类名自动推导。
 */
abstract class BaseEvent(
    override val eventId: String = IdGenerator.eventId(),
    override val source: String = "unknown",
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : Event {
    override val eventType: String = this::class.simpleName ?: "UnknownEvent"
}

// ==================== 预定义事件 ====================
// 对应 protocols/core/event.proto 中的 Payload 消息

/** Agent 启动事件 */
data class AgentStartedEvent(
    val agentId: String,
    val agentName: String,
    val sessionId: String = "",
    override val source: String = "agent",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** Agent 完成事件 */
data class AgentCompletedEvent(
    val agentId: String,
    val taskId: String,
    val status: String,
    val durationMs: Long,
    val tokenUsage: TokenUsage? = null,
    override val source: String = "agent",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** Agent 失败事件 */
data class AgentFailedEvent(
    val agentId: String,
    val taskId: String,
    val errorCode: String,
    val errorMessage: String,
    override val source: String = "agent",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 任务创建事件 */
data class TaskCreatedEvent(
    val taskId: String,
    val taskType: String,
    val assignedAgent: String = "",
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 任务完成事件 */
data class TaskCompletedEvent(
    val taskId: String,
    val success: Boolean,
    val durationMs: Long,
    override val source: String = "task",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 工具执行事件 */
data class ToolExecutedEvent(
    val toolName: String,
    val agentId: String,
    val success: Boolean,
    val durationMs: Long,
    override val source: String = "tool",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 工作流启动事件 */
data class WorkflowStartedEvent(
    val workflowId: String,
    val workflowName: String,
    val totalSteps: Int,
    override val source: String = "workflow",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/** 工作流完成事件 */
data class WorkflowCompletedEvent(
    val workflowId: String,
    val success: Boolean,
    val completedSteps: Int,
    val durationMs: Long,
    override val source: String = "workflow",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)

/**
 * 通用自定义事件
 *
 * 用于无需专门事件类的场景。
 */
data class GenericEvent(
    override val eventType: String,
    val payload: Map<String, String> = emptyMap(),
    override val source: String = "generic",
    override val eventId: String = IdGenerator.eventId(),
    override val timestamp: Instant = TimeUtils.now(),
    override val metadata: Metadata = Metadata.EMPTY,
) : BaseEvent(eventId, source, timestamp, metadata)
