package com.everflow.core.model

import com.everflow.core.exception.ErrorCode
import com.everflow.core.exception.EverflowException

/**
 * 结果类型 — 函数式错误处理
 *
 * 用于表示可能成功或失败的操作结果，
 * 替代异常驱动的控制流，使错误处理显式化。
 *
 * 设计模式：Result/Either Monad
 * 灵感来源：Kotlin Result、Rust Result<T, E>、Arrow Either
 */
sealed class Result<out T> {

    data class Success<T>(val value: T) : Result<T>()

    data class Failure(
        val code: ErrorCode,
        val message: String,
        val cause: Throwable? = null,
    ) : Result<Nothing>()

    // ========== 查询操作 ==========

    val isSuccess: Boolean get() = this is Success
    val isFailure: Boolean get() = this is Failure

    fun getOrNull(): T? = when (this) {
        is Success -> value
        is Failure -> null
    }

    fun getOrThrow(): T = when (this) {
        is Success -> value
        is Failure -> throw EverflowException(code, message, cause)
    }

    fun getOrDefault(default: @UnsafeVariance T): T = when (this) {
        is Success -> value
        is Failure -> default
    }

    fun getOrElse(fallback: (Failure) -> @UnsafeVariance T): T = when (this) {
        is Success -> value
        is Failure -> fallback(this)
    }

    fun exceptionOrNull(): Throwable? = when (this) {
        is Success -> null
        is Failure -> cause ?: EverflowException(code, message)
    }

    // ========== 变换操作 ==========

    inline fun <R> map(transform: (T) -> R): Result<R> = when (this) {
        is Success -> Success(transform(value))
        is Failure -> this
    }

    inline fun <R> flatMap(transform: (T) -> Result<R>): Result<R> = when (this) {
        is Success -> transform(value)
        is Failure -> this
    }

    inline fun mapFailure(transform: (Failure) -> Failure): Result<T> = when (this) {
        is Success -> this
        is Failure -> transform(this)
    }

    inline fun recover(transform: (Failure) -> @UnsafeVariance T): Result<T> = when (this) {
        is Success -> this
        is Failure -> Success(transform(this))
    }

    // ========== 副作用操作 ==========

    inline fun onSuccess(action: (T) -> Unit): Result<T> {
        if (this is Success) action(value)
        return this
    }

    inline fun onFailure(action: (Failure) -> Unit): Result<T> {
        if (this is Failure) action(this)
        return this
    }

    inline fun fold(
        onSuccess: (T) -> Unit,
        onFailure: (Failure) -> Unit,
    ) {
        when (this) {
            is Success -> onSuccess(value)
            is Failure -> onFailure(this)
        }
    }

    companion object {

        /** 创建成功结果 */
        fun <T> success(value: T): Result<T> = Success(value)

        /** 创建失败结果 */
        fun failure(
            code: ErrorCode,
            message: String,
            cause: Throwable? = null,
        ): Result<Nothing> = Failure(code, message, cause)

        /** 从异常创建失败结果 */
        fun fromException(e: EverflowException): Result<Nothing> =
            Failure(e.errorCode, e.message ?: "Unknown error", e.cause)

        /** 捕获异常并转换为 Result */
        inline fun <T> catching(block: () -> T): Result<T> = try {
            Success(block())
        } catch (e: EverflowException) {
            Failure(e.errorCode, e.message ?: "Unknown error", e)
        } catch (e: Exception) {
            Failure(ErrorCode.INTERNAL_ERROR, e.message ?: "Unknown error", e)
        }

        /** 异步版本的 catching */
        suspend inline fun <T> suspendCatching(crossinline block: suspend () -> T): Result<T> = try {
            Success(block())
        } catch (e: EverflowException) {
            Failure(e.errorCode, e.message ?: "Unknown error", e)
        } catch (e: Exception) {
            Failure(ErrorCode.INTERNAL_ERROR, e.message ?: "Unknown error", e)
        }
    }
}

// ========== 顶层便捷函数 ==========

/** 创建成功结果 */
fun <T> success(value: T): Result<T> = Result.success(value)

/** 创建失败结果 */
fun failure(
    code: ErrorCode = ErrorCode.INTERNAL_ERROR,
    message: String,
    cause: Throwable? = null,
): Result<Nothing> = Result.failure(code, message, cause)

/** 捕获异常并转换为 Result */
inline fun <T> resultOf(block: () -> T): Result<T> = Result.catching(block)

/** 异步版本 */
suspend inline fun <T> suspendResultOf(crossinline block: suspend () -> T): Result<T> =
    Result.suspendCatching(block)
