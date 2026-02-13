package com.everflow.agent.hook

import com.everflow.core.hook.AbstractHook
import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import org.slf4j.LoggerFactory

/**
 * 安全检查 Hook
 *
 * 在 PRE_TOOL_USE 触发（高优先级 1000），检测工具调用参数中的危险模式。
 * 匹配到危险操作时返回 Abort，阻止执行。
 *
 * 检测模式：
 * - rm -rf /（递归删除根目录）
 * - DROP DATABASE（删除数据库）
 * - fork bomb（:(){ :|:& };:）
 * - 敏感文件访问（/etc/passwd、/etc/shadow、~/.ssh/）
 *
 * Requirements: 18.2
 */
class SafetyHook(
    override val enabled: Boolean = true,
) : AbstractHook(
    name = "safety-check",
    trigger = HookTrigger.PRE_TOOL_USE,
    priority = 1000,
    enabled = enabled,
) {
    private val logger = LoggerFactory.getLogger(SafetyHook::class.java)

    /** 危险模式列表：pattern → 描述 */
    private val dangerousPatterns: List<Pair<Regex, String>> = listOf(
        Regex("""rm\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\s+/""") to "递归删除根目录",
        Regex("""rm\s+-[a-zA-Z]*f[a-zA-Z]*r[a-zA-Z]*\s+/""") to "递归删除根目录",
        Regex("""DROP\s+DATABASE""", RegexOption.IGNORE_CASE) to "删除数据库",
        Regex(""":\(\)\s*\{\s*:\s*\|\s*:\s*&\s*\}\s*;\s*:""") to "Fork bomb",
        Regex("""/etc/passwd""") to "敏感文件访问: /etc/passwd",
        Regex("""/etc/shadow""") to "敏感文件访问: /etc/shadow",
        Regex("""~?/\.ssh/""") to "敏感文件访问: ~/.ssh/",
    )

    override suspend fun doExecute(context: HookContext): HookResult {
        val toolCall = context.toolCall ?: return HookResult.Continue
        val argsToCheck = toolCall.argumentsJson

        for ((pattern, description) in dangerousPatterns) {
            if (pattern.containsMatchIn(argsToCheck)) {
                logger.error(
                    "SafetyHook: 检测到危险操作 [{}] — tool={}, agent={}",
                    description, toolCall.name, context.agentId,
                )
                return HookResult.Abort("Dangerous operation detected: $description")
            }
        }

        return HookResult.Continue
    }
}
