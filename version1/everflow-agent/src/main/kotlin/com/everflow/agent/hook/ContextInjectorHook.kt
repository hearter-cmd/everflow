package com.everflow.agent.hook

import com.everflow.core.hook.AbstractHook
import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import org.slf4j.LoggerFactory
import java.io.File

/**
 * 上下文注入 Hook
 *
 * 在 POST_TOOL_USE 触发，从工作目录向上遍历查找 AGENTS.md 文件。
 * 找到则将其内容追加到 HookContext 的 metadata 中，供后续处理使用。
 * 未找到则跳过注入，返回 Continue。
 *
 * Requirements: 17.1, 17.2, 17.3
 */
class ContextInjectorHook(
    private val workingDirectory: String,
    override val enabled: Boolean = true,
) : AbstractHook(
    name = "context-injector",
    trigger = HookTrigger.POST_TOOL_USE,
    priority = 50,
    enabled = enabled,
) {
    private val logger = LoggerFactory.getLogger(ContextInjectorHook::class.java)

    override suspend fun doExecute(context: HookContext): HookResult {
        val agentsMd = findAgentsMd(workingDirectory)
        if (agentsMd == null) {
            logger.debug("ContextInjectorHook: AGENTS.md 未找到，跳过注入")
            return HookResult.Continue
        }

        return try {
            val content = agentsMd.readText()
            val modifiedContext = context.copy(
                metadata = context.metadata.with("agents.md" to content),
            )
            logger.debug("ContextInjectorHook: 已注入 AGENTS.md 内容 ({}字符)", content.length)
            HookResult.Modify(modifiedContext)
        } catch (e: Exception) {
            logger.warn("ContextInjectorHook: 读取 AGENTS.md 失败: {}", e.message)
            HookResult.Continue
        }
    }

    /**
     * 从指定目录向上遍历查找 AGENTS.md 文件
     *
     * @param dir 起始目录路径
     * @return 找到的 AGENTS.md 文件，未找到返回 null
     */
    internal fun findAgentsMd(dir: String): File? {
        var current = File(dir)
        while (current.exists()) {
            val agentsMd = File(current, "AGENTS.md")
            if (agentsMd.exists()) return agentsMd
            current = current.parentFile ?: break
        }
        return null
    }
}
