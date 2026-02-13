package com.everflow.core.exception

/**
 * Everflow 错误码
 *
 * 对应 protocols/core/common.proto 中的 ErrorCode 枚举。
 * 采用分段式编码，便于错误分类和定位。
 */
enum class ErrorCode(val code: Int, val retryable: Boolean = false) {
    // 通用错误 (0-99)
    INTERNAL_ERROR(1),
    VALIDATION_ERROR(2),
    NOT_FOUND(3),
    TIMEOUT(4, retryable = true),
    PERMISSION_DENIED(5),
    RETRY_EXHAUSTED(6),

    // LLM 错误 (100-199)
    LLM_API_ERROR(100, retryable = true),
    LLM_RATE_LIMIT(101, retryable = true),
    LLM_CONTEXT_TOO_LONG(102),
    LLM_MODEL_UNAVAILABLE(103, retryable = true),

    // 工具错误 (200-299)
    TOOL_NOT_FOUND(200),
    TOOL_EXECUTION_ERROR(201),
    TOOL_APPROVAL_REQUIRED(202),
    TOOL_DANGEROUS_BLOCKED(203),

    // Agent 错误 (300-399)
    AGENT_NOT_FOUND(300),
    AGENT_BUSY(301, retryable = true),
    AGENT_FAILED(302),

    // 任务错误 (400-499)
    TASK_CANCELLED(400),
    TASK_DEPENDENCY_FAILED(401),

    // 工作流错误 (500-599)
    WORKFLOW_CYCLE_DETECTED(500),
    WORKFLOW_STEP_FAILED(501),

    // 配置错误 (600-699)
    CONFIG_ERROR(600),
    CONFIG_VALIDATION_ERROR(601),

    // 插件错误 (700-799)
    PLUGIN_NOT_FOUND(700),
    PLUGIN_LOAD_ERROR(701),
    PLUGIN_INVALID_MANIFEST(702),

    // 消息通信错误 (800-899)
    MESSAGING_SEND_FAILED(800),
    MESSAGING_SUBSCRIPTION_ERROR(801),
    NODE_NOT_FOUND(810),
    NODE_ALREADY_EXISTS(811),
}

/**
 * Everflow 基础异常
 *
 * 所有 Everflow 异常的根类，携带结构化的错误信息。
 * 对应 proto 中的 ErrorInfo 消息。
 */
open class EverflowException(
    val errorCode: ErrorCode,
    override val message: String,
    override val cause: Throwable? = null,
    val metadata: Map<String, String> = emptyMap(),
) : Exception(message, cause) {

    /** 该错误是否可重试 */
    val retryable: Boolean get() = errorCode.retryable

    override fun toString(): String =
        "EverflowException(code=${errorCode.name}, message=$message)"
}

/** 配置异常 */
class ConfigException(
    message: String,
    cause: Throwable? = null,
) : EverflowException(ErrorCode.CONFIG_ERROR, message, cause)

/** 配置校验异常 */
class ConfigValidationException(
    message: String,
    val violations: List<String> = emptyList(),
) : EverflowException(ErrorCode.CONFIG_VALIDATION_ERROR, message)

/** 验证异常 */
class ValidationException(
    message: String,
    val field: String? = null,
) : EverflowException(ErrorCode.VALIDATION_ERROR, message)

/** 资源未找到异常 */
class NotFoundException(
    message: String,
    val resourceType: String,
    val resourceId: String,
) : EverflowException(
    ErrorCode.NOT_FOUND, message,
    metadata = mapOf("resourceType" to resourceType, "resourceId" to resourceId),
)

/** 超时异常 */
class TimeoutException(
    message: String,
    val operation: String,
    val timeoutMs: Long,
) : EverflowException(
    ErrorCode.TIMEOUT, message,
    metadata = mapOf("operation" to operation, "timeoutMs" to timeoutMs.toString()),
)

/** 重试耗尽异常 */
class RetryExhaustedException(
    message: String,
    val attempts: Int,
    cause: Throwable? = null,
) : EverflowException(
    ErrorCode.RETRY_EXHAUSTED, message, cause,
    metadata = mapOf("attempts" to attempts.toString()),
)

/** 插件未找到异常 */
class PluginNotFoundException(
    val interfaceName: String,
    val pluginName: String,
) : EverflowException(
    ErrorCode.PLUGIN_NOT_FOUND,
    "Plugin not found: interface=$interfaceName, name=$pluginName",
    metadata = mapOf("interface" to interfaceName, "name" to pluginName),
)

/** 插件清单无效异常 */
class PluginManifestException(
    message: String,
    val manifestPath: String,
    cause: Throwable? = null,
) : EverflowException(
    ErrorCode.PLUGIN_INVALID_MANIFEST, message, cause,
    metadata = mapOf("manifestPath" to manifestPath),
)
