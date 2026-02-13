package com.everflow.core.model

import com.everflow.core.exception.ErrorCode
import com.everflow.core.exception.EverflowException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ResultTest : FunSpec({

    test("Success 应正确封装值") {
        val result = success("hello")

        result.isSuccess shouldBe true
        result.isFailure shouldBe false
        result.getOrNull() shouldBe "hello"
        result.getOrThrow() shouldBe "hello"
        result.getOrDefault("default") shouldBe "hello"
    }

    test("Failure 应正确封装错误信息") {
        val result: Result<String> = failure(ErrorCode.NOT_FOUND, "资源未找到")

        result.isSuccess shouldBe false
        result.isFailure shouldBe true
        result.getOrNull() shouldBe null
        result.getOrDefault("fallback") shouldBe "fallback"
    }

    test("getOrThrow 在 Failure 时应抛出 EverflowException") {
        val result = failure(ErrorCode.INTERNAL_ERROR, "内部错误")

        try {
            result.getOrThrow()
            throw AssertionError("应该抛出异常")
        } catch (e: EverflowException) {
            e.errorCode shouldBe ErrorCode.INTERNAL_ERROR
            e.message shouldBe "内部错误"
        }
    }

    test("getOrElse 在 Failure 时应调用 fallback") {
        val result: Result<String> = failure(ErrorCode.NOT_FOUND, "not found")

        val value = result.getOrElse { "fallback_${it.code}" }
        value shouldBe "fallback_NOT_FOUND"
    }

    test("map 应转换 Success 的值") {
        val result = success(42).map { it * 2 }
        result.getOrThrow() shouldBe 84
    }

    test("map 不应影响 Failure") {
        val result: Result<Int> = failure(ErrorCode.INTERNAL_ERROR, "err")
        val mapped = result.map { it * 2 }
        mapped.isFailure shouldBe true
    }

    test("flatMap 应链式组合 Result") {
        val result = success(10)
            .flatMap { success(it + 5) }
            .flatMap { success(it * 2) }

        result.getOrThrow() shouldBe 30
    }

    test("flatMap 在遇到 Failure 时应短路") {
        val result = success(10)
            .flatMap { failure(ErrorCode.VALIDATION_ERROR, "校验失败") }
            .flatMap { success(999) }

        result.isFailure shouldBe true
    }

    test("recover 应将 Failure 恢复为 Success") {
        val result: Result<String> = failure(ErrorCode.NOT_FOUND, "missing")
        val recovered = result.recover { "default" }

        recovered.isSuccess shouldBe true
        recovered.getOrThrow() shouldBe "default"
    }

    test("onSuccess 应在 Success 时执行副作用") {
        var sideEffect = ""
        success("hello").onSuccess { sideEffect = it }
        sideEffect shouldBe "hello"
    }

    test("onFailure 应在 Failure 时执行副作用") {
        var sideEffect = ""
        failure(ErrorCode.INTERNAL_ERROR, "err").onFailure { sideEffect = it.message }
        sideEffect shouldBe "err"
    }

    test("fold 应根据状态调用不同分支") {
        var successValue = ""
        var failureMessage = ""

        success("ok").fold(
            onSuccess = { successValue = it },
            onFailure = { failureMessage = it.message },
        )
        successValue shouldBe "ok"
        failureMessage shouldBe ""
    }

    test("catching 应捕获异常并转为 Failure") {
        val result = resultOf {
            throw IllegalArgumentException("bad input")
        }

        result.isFailure shouldBe true
        result.shouldBeInstanceOf<Result.Failure>()
        (result as Result.Failure).code shouldBe ErrorCode.INTERNAL_ERROR
    }

    test("catching 应包装 EverflowException 的错误码") {
        val result = resultOf {
            throw EverflowException(ErrorCode.TIMEOUT, "超时")
        }

        result.isFailure shouldBe true
        (result as Result.Failure).code shouldBe ErrorCode.TIMEOUT
    }

    test("mapFailure 应转换 Failure") {
        val result: Result<String> = failure(ErrorCode.INTERNAL_ERROR, "原始错误")
        val mapped = result.mapFailure {
            Result.Failure(ErrorCode.TIMEOUT, "转换后: ${it.message}")
        }

        mapped.isFailure shouldBe true
        (mapped as Result.Failure).code shouldBe ErrorCode.TIMEOUT
    }
})
