package com.everflow.agent.hook

import com.everflow.core.hook.AbstractHook
import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import com.everflow.llm.model.CompletionResponse
import org.slf4j.LoggerFactory

/**
 * TODO 强制执行 Hook
 *
 * 在 POST_LLM_CALL 触发，检测 LLM 响应中是否包含未完成的 TODO 模式（"- [ ]"）。
 * 如果 Agent 试图结束（无工具调用）但仍有未完成 TODO，返回 Modify 附带提醒消息。
 *
 * Requirements: 18.1
 */
class TodoEnforcerHook(
    override val enabled: Boolean = true,
) : AbstractHook(
    name = "todo-enforcer",
    trigger = HookTrigger.POST_LLM_CALL,
    priority = 100,
    enabled = enabled,
) {
    private val logger = LoggerFactory.getLogger(TodoEnforcerHook::class.java)

    /** 未完成 TODO 的正则模式 */
    private val todoPattern = Regex("""- \[ ]""")

    override suspend fun doExecute(context: HookContext): HookResult {
        val response = context.response as? CompletionResponse ?: return HookResult.Continue
        val content = response.content

        // 仅在无工具调用（Agent 试图结束）时检查
        if (response.toolCalls.isNotEmpty()) return HookResult.Continue

        if (todoPattern.containsMatchIn(content)) {
            val count = todoPattern.findAll(content).count()
            logger.warn("TodoEnforcer: 检测到 {} 个未完成 TODO，提醒 Agent 继续", count)

            val reminder = "\n\n⚠️ 检测到 $count 个未完成的 TODO 项（\"- [ ]\"），请先完成所有 TODO 再结束。"
            val modifiedContext = context.copy(
                metadata = context.metadata.with("todo_reminder" to reminder),
            )
            return HookResult.Modify(modifiedContext)
        }

        return HookResult.Continue
    }
}
