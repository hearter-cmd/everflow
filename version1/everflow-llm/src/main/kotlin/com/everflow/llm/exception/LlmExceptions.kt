package com.everflow.llm.exception

import com.everflow.core.exception.ErrorCode
import com.everflow.core.exception.EverflowException

/**
 * LLM 基础异常
 *
 * 所有 LLM 相关异常的基类，携带提供者和模型信息。
 */
open class LlmException(
    val provider: String,
    val model: String? = null,
    errorCode: ErrorCode = ErrorCode.LLM_API_ERROR,
    message: String,
    cause: Throwable? = null,
) : EverflowException(
    errorCode, message, cause,
    metadata = buildMap {
        put("provider", provider)
        model?.let { put("model", it) }
    },
)

/**
 * LLM API 调用异常
 *
 * 当 LLM API 返回非成功 HTTP 状态码时抛出。
 */
class LlmApiException(
    provider: String,
    model: String? = null,
    val statusCode: Int,
    val responseBody: String? = null,
    message: String = "LLM API error: status=$statusCode",
    cause: Throwable? = null,
) : LlmException(provider, model, ErrorCode.LLM_API_ERROR, message, cause)

/**
 * 速率限制异常
 *
 * 当 LLM API 返回 429 Too Many Requests 时抛出。
 */
class RateLimitException(
    provider: String,
    model: String? = null,
    val retryAfterMs: Long? = null,
    message: String = "Rate limit exceeded${retryAfterMs?.let { ", retry after ${it}ms" } ?: ""}",
) : LlmException(provider, model, ErrorCode.LLM_RATE_LIMIT, message)

/**
 * 上下文过长异常
 *
 * 当输入 token 数超过模型最大上下文窗口时抛出。
 */
class ContextTooLongException(
    provider: String,
    model: String? = null,
    val tokenCount: Int,
    val maxTokens: Int,
    message: String = "Context too long: $tokenCount tokens exceeds max $maxTokens",
) : LlmException(provider, model, ErrorCode.LLM_CONTEXT_TOO_LONG, message)

/**
 * 模型不可用异常
 *
 * 当请求的模型暂时不可用或不存在时抛出。
 */
class ModelUnavailableException(
    provider: String,
    model: String? = null,
    message: String = "Model unavailable: ${model ?: "unknown"}",
) : LlmException(provider, model, ErrorCode.LLM_MODEL_UNAVAILABLE, message)
