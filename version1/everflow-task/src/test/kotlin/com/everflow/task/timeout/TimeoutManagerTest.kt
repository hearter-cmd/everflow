package com.everflow.task.timeout

import com.everflow.task.cancel.CancellationReason
import com.everflow.task.cancel.CancellationToken
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

class TimeoutManagerTest : FunSpec({

    // ===== Req 8.1: 默认配置值验证 =====

    test("默认配置值 — 任务超时 30 分钟") {
        val config = TimeoutConfig()
        config.taskTimeoutMs shouldBe 30 * 60 * 1000L
    }

    test("默认配置值 — LLM 请求超时 2 分钟") {
        val config = TimeoutConfig()
        config.llmRequestTimeoutMs shouldBe 2 * 60 * 1000L
    }

    test("默认配置值 — 工具执行超时 5 分钟") {
        val config = TimeoutConfig()
        config.toolExecutionTimeoutMs shouldBe 5 * 60 * 1000L
    }

    test("默认配置值 — TimeoutManager 使用默认配置") {
        val manager = TimeoutManager()
        val config = manager.currentConfig()
        config.taskTimeoutMs shouldBe 30 * 60 * 1000L
        config.llmRequestTimeoutMs shouldBe 2 * 60 * 1000L
        config.toolExecutionTimeoutMs shouldBe 5 * 60 * 1000L
    }

    test("TimeoutConfig — 非法参数校验") {
        shouldThrow<IllegalArgumentException> {
            TimeoutConfig(taskTimeoutMs = 0)
        }
        shouldThrow<IllegalArgumentException> {
            TimeoutConfig(llmRequestTimeoutMs = -1)
        }
        shouldThrow<IllegalArgumentException> {
            TimeoutConfig(toolExecutionTimeoutMs = -100)
        }
    }

    // ===== Req 8.2: 超时触发取消 =====

    test("超时触发取消 — 超时后 token 被取消") {
        val token = CancellationToken.create()
        val manager = TimeoutManager()

        coroutineScope {
            manager.startTaskTimeout("task-1", token, this, timeoutMs = 100)
            delay(250)
        }

        token.isCancelled() shouldBe true
        token.cancellationReason() shouldBe CancellationReason.Timeout
    }

    test("超时触发取消 — 超时前 token 未取消") {
        val token = CancellationToken.create()
        val manager = TimeoutManager()

        coroutineScope {
            manager.startTaskTimeout("task-2", token, this, timeoutMs = 500)
            delay(50)
            manager.cancelTimeout("task-2")
        }

        token.isCancelled() shouldBe false
    }

    // ===== Req 8.3: 配置更新 =====

    test("配置更新 — updateConfig 后 currentConfig 返回新配置") {
        val manager = TimeoutManager()
        val newConfig = TimeoutConfig(
            taskTimeoutMs = 10_000L,
            llmRequestTimeoutMs = 5_000L,
            toolExecutionTimeoutMs = 8_000L,
        )

        manager.updateConfig(newConfig)

        manager.currentConfig() shouldBe newConfig
        manager.currentConfig().taskTimeoutMs shouldBe 10_000L
    }

    // ===== cancelTimeout =====

    test("cancelTimeout — 取消超时后 token 不被取消") {
        val token = CancellationToken.create()
        val manager = TimeoutManager()

        coroutineScope {
            manager.startTaskTimeout("task-3", token, this, timeoutMs = 100)
            delay(30)
            manager.cancelTimeout("task-3")
            delay(200)
        }

        token.isCancelled() shouldBe false
    }

    test("cancelTimeout — 取消不存在的 taskId 不抛异常") {
        val manager = TimeoutManager()
        manager.cancelTimeout("nonexistent")
        // 不抛异常即通过
    }
})
