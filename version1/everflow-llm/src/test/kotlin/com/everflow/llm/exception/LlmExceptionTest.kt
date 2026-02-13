package com.everflow.llm.exception

import com.everflow.core.exception.ErrorCode
import com.everflow.core.exception.EverflowException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class LlmExceptionTest : FunSpec({

    test("LlmException — 继承 EverflowException") {
        val ex = LlmException(provider = "anthropic", model = "claude-3", message = "test error")
        ex.shouldBeInstanceOf<EverflowException>()
        ex.errorCode shouldBe ErrorCode.LLM_API_ERROR
        ex.provider shouldBe "anthropic"
        ex.model shouldBe "claude-3"
        ex.retryable shouldBe true
    }

    test("LlmApiException — 携带 statusCode 和 responseBody") {
        val ex = LlmApiException(
            provider = "openai",
            model = "gpt-4",
            statusCode = 500,
            responseBody = """{"error":"internal"}""",
        )
        ex.shouldBeInstanceOf<LlmException>()
        ex.errorCode shouldBe ErrorCode.LLM_API_ERROR
        ex.statusCode shouldBe 500
        ex.responseBody shouldBe """{"error":"internal"}"""
        ex.retryable shouldBe true
    }

    test("RateLimitException — errorCode 为 LLM_RATE_LIMIT") {
        val ex = RateLimitException(
            provider = "anthropic",
            retryAfterMs = 5000L,
        )
        ex.shouldBeInstanceOf<LlmException>()
        ex.errorCode shouldBe ErrorCode.LLM_RATE_LIMIT
        ex.retryAfterMs shouldBe 5000L
        ex.retryable shouldBe true
    }

    test("RateLimitException — retryAfterMs 为 null") {
        val ex = RateLimitException(provider = "openai")
        ex.retryAfterMs shouldBe null
        ex.retryable shouldBe true
    }

    test("ContextTooLongException — 携带 tokenCount 和 maxTokens") {
        val ex = ContextTooLongException(
            provider = "anthropic",
            model = "claude-3",
            tokenCount = 250000,
            maxTokens = 200000,
        )
        ex.shouldBeInstanceOf<LlmException>()
        ex.errorCode shouldBe ErrorCode.LLM_CONTEXT_TOO_LONG
        ex.tokenCount shouldBe 250000
        ex.maxTokens shouldBe 200000
        ex.retryable shouldBe false
    }

    test("ModelUnavailableException — errorCode 为 LLM_MODEL_UNAVAILABLE") {
        val ex = ModelUnavailableException(
            provider = "anthropic",
            model = "claude-4-opus",
        )
        ex.shouldBeInstanceOf<LlmException>()
        ex.errorCode shouldBe ErrorCode.LLM_MODEL_UNAVAILABLE
        ex.retryable shouldBe true
    }

    test("异常层次结构 — 所有子类都是 LlmException") {
        val exceptions: List<LlmException> = listOf(
            LlmApiException(provider = "p", statusCode = 400),
            RateLimitException(provider = "p"),
            ContextTooLongException(provider = "p", tokenCount = 100, maxTokens = 50),
            ModelUnavailableException(provider = "p"),
        )
        exceptions.forEach { it.shouldBeInstanceOf<LlmException>() }
        exceptions.forEach { it.shouldBeInstanceOf<EverflowException>() }
    }
})
