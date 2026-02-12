package com.everflow.core.messaging.model

import kotlinx.serialization.Serializable

/**
 * 消息类型枚举
 *
 * 对应 messaging.proto 中的 MessageType。
 * 定义跨节点通信支持的消息种类。
 */
@Serializable
enum class MessageType {
    UNSPECIFIED,
    DIRECT,
    GROUP,
    BROADCAST,
    REQUEST,
    RESPONSE,
    EVENT,
    HEARTBEAT,
}
