package com.everflow.core.hook

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class HookManagerTest : FunSpec({

    lateinit var hookManager: HookManager

    beforeEach {
        hookManager = HookManager()
    }

    test("register 应正确注册 Hook") {
        val hook = createTestHook("test-hook", HookTrigger.PRE_LLM_CALL)
        hookManager.register(hook)

        hookManager.hookCount shouldBe 1
        hookManager.getHooks(HookTrigger.PRE_LLM_CALL) shouldBe listOf(hook)
    }

    test("execute 应按优先级降序执行 Hook") {
        val executionOrder = mutableListOf<String>()

        hookManager.register(createOrderTrackingHook("low", HookTrigger.PRE_LLM_CALL, 1, executionOrder))
        hookManager.register(createOrderTrackingHook("high", HookTrigger.PRE_LLM_CALL, 10, executionOrder))
        hookManager.register(createOrderTrackingHook("mid", HookTrigger.PRE_LLM_CALL, 5, executionOrder))

        val context = HookContext(trigger = HookTrigger.PRE_LLM_CALL)
        hookManager.execute(HookTrigger.PRE_LLM_CALL, context)

        executionOrder shouldBe listOf("high", "mid", "low")
    }

    test("execute 返回 Abort 应立即终止链") {
        val executionOrder = mutableListOf<String>()

        hookManager.register(createOrderTrackingHook("first", HookTrigger.PRE_LLM_CALL, 10, executionOrder))
        hookManager.register(LambdaHook("aborter", HookTrigger.PRE_LLM_CALL, 5) {
            executionOrder.add("aborter")
            HookResult.Abort("限流")
        })
        hookManager.register(createOrderTrackingHook("last", HookTrigger.PRE_LLM_CALL, 1, executionOrder))

        val result = hookManager.execute(
            HookTrigger.PRE_LLM_CALL,
            HookContext(trigger = HookTrigger.PRE_LLM_CALL),
        )

        result shouldBe HookResult.Abort("限流")
        executionOrder shouldBe listOf("first", "aborter")
        // "last" 不应被执行
    }

    test("execute 返回 Modify 应传递修改后的 context") {
        hookManager.register(LambdaHook("modifier", HookTrigger.PRE_LLM_CALL, 10) { ctx ->
            HookResult.Modify(ctx.withMetadata("modified" to "true"))
        })
        hookManager.register(LambdaHook("checker", HookTrigger.PRE_LLM_CALL, 5) { ctx ->
            // 验证收到了修改后的 context
            if (ctx.metadata["modified"] == "true") {
                HookResult.Continue
            } else {
                HookResult.Abort("未收到修改")
            }
        })

        val result = hookManager.execute(
            HookTrigger.PRE_LLM_CALL,
            HookContext(trigger = HookTrigger.PRE_LLM_CALL),
        )

        // 应该是 Modify（因为有修改但没有 Abort）
        result shouldBe HookResult.Modify(
            HookContext(
                trigger = HookTrigger.PRE_LLM_CALL,
                metadata = com.everflow.core.model.Metadata(mapOf("modified" to "true")),
            ),
        )
    }

    test("execute 返回 Retry 应立即终止链") {
        hookManager.register(LambdaHook("retrier", HookTrigger.POST_LLM_CALL, 10) {
            HookResult.Retry(delayMs = 1000)
        })

        val result = hookManager.execute(
            HookTrigger.POST_LLM_CALL,
            HookContext(trigger = HookTrigger.POST_LLM_CALL),
        )

        result shouldBe HookResult.Retry(delayMs = 1000)
    }

    test("disabled Hook 不应被执行") {
        val executed = mutableListOf<String>()

        hookManager.register(LambdaHook("enabled", HookTrigger.PRE_LLM_CALL, 10, true) {
            executed.add("enabled")
            HookResult.Continue
        })
        hookManager.register(LambdaHook("disabled", HookTrigger.PRE_LLM_CALL, 5, false) {
            executed.add("disabled")
            HookResult.Continue
        })

        hookManager.execute(
            HookTrigger.PRE_LLM_CALL,
            HookContext(trigger = HookTrigger.PRE_LLM_CALL),
        )

        executed shouldBe listOf("enabled")
    }

    test("Hook 异常不应中断链") {
        val executed = mutableListOf<String>()

        hookManager.register(LambdaHook("thrower", HookTrigger.PRE_LLM_CALL, 10) {
            throw RuntimeException("boom")
        })
        hookManager.register(LambdaHook("survivor", HookTrigger.PRE_LLM_CALL, 5) {
            executed.add("survivor")
            HookResult.Continue
        })

        hookManager.execute(
            HookTrigger.PRE_LLM_CALL,
            HookContext(trigger = HookTrigger.PRE_LLM_CALL),
        )

        executed shouldBe listOf("survivor")
    }

    test("unregister 应按名称移除 Hook") {
        hookManager.register(createTestHook("hook-a", HookTrigger.PRE_LLM_CALL))
        hookManager.register(createTestHook("hook-b", HookTrigger.PRE_LLM_CALL))
        hookManager.hookCount shouldBe 2

        hookManager.unregister("hook-a")
        hookManager.hookCount shouldBe 1
    }

    test("无 Hook 注册时 execute 应返回 Continue") {
        val result = hookManager.execute(
            HookTrigger.PRE_LLM_CALL,
            HookContext(trigger = HookTrigger.PRE_LLM_CALL),
        )
        result shouldBe HookResult.Continue
    }

    test("executePreHook — Continue 应返回原始 context") {
        hookManager.register(createTestHook("noop", HookTrigger.ON_AGENT_START))

        val ctx = HookContext(trigger = HookTrigger.ON_AGENT_START, agentId = "agent_1")
        val result = hookManager.executePreHook(HookTrigger.ON_AGENT_START, ctx)

        result shouldBe ctx
    }

    test("executePreHook — Abort 应返回 null") {
        hookManager.register(LambdaHook("blocker", HookTrigger.ON_AGENT_START) {
            HookResult.Abort("blocked")
        })

        val result = hookManager.executePreHook(
            HookTrigger.ON_AGENT_START,
            HookContext(trigger = HookTrigger.ON_AGENT_START),
        )

        result shouldBe null
    }

    test("clear 应移除所有 Hook") {
        hookManager.register(createTestHook("a", HookTrigger.PRE_LLM_CALL))
        hookManager.register(createTestHook("b", HookTrigger.POST_LLM_CALL))
        hookManager.clear()
        hookManager.hookCount shouldBe 0
    }

    test("getAllHooks 应返回按触发点分组的 Hook") {
        hookManager.register(createTestHook("a", HookTrigger.PRE_LLM_CALL))
        hookManager.register(createTestHook("b", HookTrigger.POST_LLM_CALL))
        hookManager.register(createTestHook("c", HookTrigger.PRE_LLM_CALL))

        val all = hookManager.getAllHooks()
        all.size shouldBe 2
        all[HookTrigger.PRE_LLM_CALL]?.size shouldBe 2
        all[HookTrigger.POST_LLM_CALL]?.size shouldBe 1
    }
})

// ========== 辅助函数 ==========

private fun createTestHook(
    name: String,
    trigger: HookTrigger,
    priority: Int = 0,
): LambdaHook = LambdaHook(name, trigger, priority) { HookResult.Continue }

private fun createOrderTrackingHook(
    name: String,
    trigger: HookTrigger,
    priority: Int,
    order: MutableList<String>,
): LambdaHook = LambdaHook(name, trigger, priority) {
    order.add(name)
    HookResult.Continue
}
