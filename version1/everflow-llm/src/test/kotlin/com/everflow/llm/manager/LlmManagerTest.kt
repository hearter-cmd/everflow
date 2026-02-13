package com.everflow.llm.manager

import com.everflow.core.exception.NotFoundException
import com.everflow.llm.api.LlmProvider
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.mockk.mockk

class LlmManagerTest : FunSpec({

    test("注册提供者后可通过名称获取") {
        val manager = LlmManager()
        val provider = mockk<LlmProvider>()
        manager.registerProvider("test", provider)
        manager.getProvider("test") shouldBe provider
    }

    test("获取不存在的提供者抛出 NotFoundException") {
        val manager = LlmManager()
        shouldThrow<NotFoundException> {
            manager.getProvider("nonexistent")
        }
    }

    test("注销提供者后不可获取") {
        val manager = LlmManager()
        val provider = mockk<LlmProvider>()
        manager.registerProvider("test", provider)
        manager.unregisterProvider("test")
        shouldThrow<NotFoundException> {
            manager.getProvider("test")
        }
    }

    test("注册同名提供者覆盖旧的") {
        val manager = LlmManager()
        val provider1 = mockk<LlmProvider>()
        val provider2 = mockk<LlmProvider>()
        manager.registerProvider("test", provider1)
        manager.registerProvider("test", provider2)
        manager.getProvider("test") shouldBe provider2
    }

    test("获取默认提供者") {
        val manager = LlmManager(defaultProviderName = "myDefault")
        val provider = mockk<LlmProvider>()
        manager.registerProvider("myDefault", provider)
        manager.getDefaultProvider() shouldBe provider
    }

    test("默认提供者不存在时抛出 NotFoundException") {
        val manager = LlmManager(defaultProviderName = "missing")
        shouldThrow<NotFoundException> {
            manager.getDefaultProvider()
        }
    }

    test("listProviders 返回所有已注册提供者") {
        val manager = LlmManager()
        val p1 = mockk<LlmProvider>()
        val p2 = mockk<LlmProvider>()
        manager.registerProvider("a", p1)
        manager.registerProvider("b", p2)
        val providers = manager.listProviders()
        providers shouldHaveSize 2
        providers["a"] shouldBe p1
        providers["b"] shouldBe p2
    }

    test("listProviders 返回不可变快照") {
        val manager = LlmManager()
        val snapshot = manager.listProviders()
        manager.registerProvider("new", mockk())
        snapshot shouldHaveSize 0
    }

    // Feature: everflow-phase1-llm-tools, Property 4: LlmManager 注册后可检索
    test("Property 4: LlmManager 注册后可检索") {
        val nonBlankString = arbitrary { rs ->
            val s = Arb.string(1..30).bind()
            if (s.isBlank()) "provider-${rs.random.nextInt()}" else s
        }
        checkAll(100, nonBlankString) { name ->
            val manager = LlmManager()
            val provider = mockk<LlmProvider>()
            manager.registerProvider(name, provider)
            manager.getProvider(name) shouldBe provider
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 5: LlmManager 获取不存在的提供者抛出异常
    test("Property 5: LlmManager 获取不存在的提供者抛出异常") {
        val nonBlankString = arbitrary { rs ->
            val s = Arb.string(1..30).bind()
            if (s.isBlank()) "provider-${rs.random.nextInt()}" else s
        }
        checkAll(100, nonBlankString) { name ->
            val manager = LlmManager()
            shouldThrow<NotFoundException> {
                manager.getProvider(name)
            }
        }
    }

    // ========== Property 20: LlmManager 注册/注销一致性 ==========
    // Feature: everflow-phase1-completion, Property 20: LlmManager 注册/注销一致性

    /**
     * **Validates: Requirements 1.7, 1.8, 1.9**
     *
     * Property 20: 对任意 LlmProvider 实例和名称，注册后按名称查找应返回同一实例；
     * 注销后按名称查找应抛出 NotFoundException。
     */
    test("Property 20: LlmManager 注册/注销一致性") {
        val nonBlankString = arbitrary { rs ->
            val s = Arb.string(1..30).bind()
            if (s.isBlank()) "provider-${rs.random.nextInt()}" else s
        }
        checkAll(100, nonBlankString) { name ->
            val manager = LlmManager()
            val provider = mockk<LlmProvider>()

            // 需求 1.8: 查找未注册的提供者名称应抛出 NotFoundException
            shouldThrow<NotFoundException> {
                manager.getProvider(name)
            }

            // 需求 1.7: 注册后按名称查找应返回同一实例
            manager.registerProvider(name, provider)
            manager.getProvider(name) shouldBe provider

            // 需求 1.9: 注销后按名称查找应抛出 NotFoundException
            manager.unregisterProvider(name)
            shouldThrow<NotFoundException> {
                manager.getProvider(name)
            }
        }
    }
})
