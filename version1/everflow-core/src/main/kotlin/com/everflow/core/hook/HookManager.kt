package com.everflow.core.hook

import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Hook 管理器
 *
 * 责任链模式的核心编排器。
 * 管理 Hook 的注册、注销和链式执行。
 *
 * 设计模式：
 * - 责任链模式（Chain of Responsibility）—— Hook 链式执行
 * - 中介者模式（Mediator）—— 统一管理所有 Hook
 *
 * 线程安全：
 * - 使用 ConcurrentHashMap 存储 Hook 列表
 * - 使用 CopyOnWriteArrayList 保护并发修改
 */
class HookManager {

    private val logger = LoggerFactory.getLogger(HookManager::class.java)

    /** trigger → 按优先级排序的 Hook 列表 */
    private val hooks = ConcurrentHashMap<HookTrigger, CopyOnWriteArrayList<Hook>>()

    // ========== 注册管理 ==========

    /**
     * 注册 Hook
     *
     * Hook 自动按优先级降序排列（高优先级先执行）。
     */
    fun register(hook: Hook) {
        hooks.getOrPut(hook.trigger) { CopyOnWriteArrayList() }.apply {
            add(hook)
            sortByDescending { it.priority }
        }
        logger.info(
            "Registered hook: {} for {} (priority={})",
            hook.name, hook.trigger, hook.priority,
        )
    }

    /**
     * 批量注册 Hooks
     */
    fun registerAll(vararg hooksToRegister: Hook) {
        hooksToRegister.forEach { register(it) }
    }

    /**
     * 注销 Hook（按名称）
     */
    fun unregister(hookName: String) {
        hooks.values.forEach { list ->
            list.removeAll { it.name == hookName }
        }
        logger.info("Unregistered hook: {}", hookName)
    }

    /**
     * 注销指定触发点的所有 Hook
     */
    fun unregisterAll(trigger: HookTrigger) {
        hooks.remove(trigger)
    }

    /**
     * 清除所有 Hook
     */
    fun clear() {
        hooks.clear()
    }

    // ========== Hook 链执行 ==========

    /**
     * 执行 Hook 链
     *
     * 按优先级降序依次执行所有匹配的 Hook。
     * 任一 Hook 返回 Abort/Retry 将立即终止链。
     * Modify 结果会将修改后的 context 传递给下一个 Hook。
     *
     * @param trigger 触发点
     * @param context 初始上下文
     * @return 最终的 HookResult
     */
    suspend fun execute(trigger: HookTrigger, context: HookContext): HookResult {
        val hookList = hooks[trigger]?.filter { it.enabled } ?: return HookResult.Continue

        if (hookList.isEmpty()) return HookResult.Continue

        var currentContext = context
        var modified = false

        for (hook in hookList) {
            try {
                val result = hook.execute(currentContext)
                when (result) {
                    is HookResult.Continue -> {
                        // 继续下一个
                    }
                    is HookResult.Modify -> {
                        currentContext = result.context
                        modified = true
                    }
                    is HookResult.Abort -> {
                        logger.warn(
                            "Hook '{}' aborted execution at {}: {}",
                            hook.name, trigger, result.reason,
                        )
                        return result
                    }
                    is HookResult.Retry -> {
                        logger.info(
                            "Hook '{}' requested retry at {}, delay={}ms",
                            hook.name, trigger, result.delayMs,
                        )
                        return result
                    }
                }
            } catch (e: Exception) {
                logger.error("Hook '{}' threw exception at {}", hook.name, trigger, e)
                // 单个 Hook 异常不中断链，继续执行
            }
        }

        return if (modified) HookResult.Modify(currentContext) else HookResult.Continue
    }

    /**
     * 便捷方法：执行前置 Hook 并返回（可能修改的）上下文
     *
     * @return 修改后的上下文，如果 Hook 中止则返回 null
     */
    suspend fun executePreHook(trigger: HookTrigger, context: HookContext): HookContext? {
        return when (val result = execute(trigger, context)) {
            is HookResult.Continue -> context
            is HookResult.Modify -> result.context
            is HookResult.Abort -> null
            is HookResult.Retry -> null
        }
    }

    // ========== 查询 ==========

    /** 获取指定触发点的 Hook 列表 */
    fun getHooks(trigger: HookTrigger): List<Hook> =
        hooks[trigger]?.toList() ?: emptyList()

    /** 获取所有已注册的 Hook */
    fun getAllHooks(): Map<HookTrigger, List<Hook>> =
        hooks.mapValues { (_, list) -> list.toList() }

    /** 已注册 Hook 总数 */
    val hookCount: Int
        get() = hooks.values.sumOf { it.size }
}
