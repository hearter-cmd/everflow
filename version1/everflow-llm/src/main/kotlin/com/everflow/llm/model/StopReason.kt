package com.everflow.llm.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * LLM 补全停止原因
 *
 * 表示 LLM 生成结束的原因，对应不同的终止条件。
 */
@Serializable
enum class StopReason {
    /** 正常结束 */
    @SerialName("stop") STOP,

    /** 达到最大 token 限制 */
    @SerialName("max_tokens") MAX_TOKENS,

    /** 模型请求调用工具 */
    @SerialName("tool_call") TOOL_CALL,

    /** 内容被安全过滤器拦截 */
    @SerialName("content_filter") CONTENT_FILTER,
}
