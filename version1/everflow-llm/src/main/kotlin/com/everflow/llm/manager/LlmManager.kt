package com.everflow.llm.manager

import com.everflow.core.api.AbstractLifecycle
import com.everflow.core.exception.NotFoundException
import com.everflow.llm.api.LlmProvider
import java.util.concurrent.ConcurrentHashMap

/**
 * LLM 管理器 — 管理多个 LLM 提供者
 *
 * 提供统一的提供者注册、查找和路由能力。
 * 实现 Lifecycle 接口，支持启动/停止管理。
 * 线程安全：使用 ConcurrentHashMap 存储提供者。
 */
class LlmManager(
    private val defaultProviderName: String = "anthropic",
) : AbstractLifecycle() {

    private val providers = ConcurrentHashMap<String, LlmProvider>()

    /**
     * 注册 LLM 提供者
     *
     * @param name 提供者名称
     * @param provider 提供者实例
     */
    fun registerProvider(name: String, provider: LlmProvider) {
        providers[name] = provider
    }

    /**
     * 注销 LLM 提供者
     *
     * @param name 提供者名称
     */
    fun unregisterProvider(name: String) {
        providers.remove(name)
    }

    /**
     * 获取指定名称的提供者
     *
     * @param name 提供者名称
     * @return 提供者实例
     * @throws NotFoundException 提供者不存在时抛出
     */
    fun getProvider(name: String): LlmProvider =
        providers[name] ?: throw NotFoundException(
            message = "LLM provider not found: $name",
            resourceType = "LlmProvider",
            resourceId = name,
        )

    /**
     * 获取默认提供者
     *
     * @return 默认提供者实例
     * @throws NotFoundException 默认提供者不存在时抛出
     */
    fun getDefaultProvider(): LlmProvider = getProvider(defaultProviderName)

    /**
     * 列出所有已注册的提供者
     *
     * @return 提供者名称到实例的不可变映射
     */
    fun listProviders(): Map<String, LlmProvider> = providers.toMap()

    override suspend fun doStart() {
        // 初始化已注册的提供者（当前无需额外操作）
    }

    override suspend fun doStop() {
        providers.clear()
    }
}
