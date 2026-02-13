package com.everflow.agent.executor

import com.everflow.agent.api.Agent
import com.everflow.agent.model.AgentContext
import com.everflow.agent.model.AgentResult
import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookManager
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import com.everflow.core.model.Message
import com.everflow.core.model.TokenUsage
import com.everflow.llm.api.LlmProvider
import com.everflow.llm.model.CompletionRequest
import com.everflow.llm.model.CompletionResponse
import com.everflow.task.cancel.CancellationToken
import com.everflow.task.cancel.TaskCancelledException
import com.everflow.tools.api.ToolExecutor
import com.everflow.tools.model.ToolResult
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory

/**
 * Agent 循环 — 执行引擎核心
 *
 * 实现 LLM 调用 → 工具执行 → 再调用 的迭代流程。
 * 无轮次限制，Agent 自主决定何时结束。
 *
 * 伪代码：
 * 1. 构建系统提示词（spec.systemPrompt + wisdom + memory）
 * 2. loop:
 *    a. 检查取消令牌
 *    b. 执行 PRE_LLM_CALL Hook
 *    c. 调用 LLM
 *    d. 执行 POST_LLM_CALL Hook
 *    e. 如果有工具调用 → 执行工具 → 继续循环
 *    f. 如果无工具调用 → 返回结果
 */
class AgentLoop(
    private val llmProvider: LlmProvider,
    private val toolExecutor: ToolExecutor,
    private val hookManager: HookManager,
) : AgentExecutor {

    private val logger = LoggerFactory.getLogger(AgentLoop::class.java)
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun execute(
        agent: Agent,
        task: String,
        context: AgentContext,
        cancellationToken: CancellationToken,
    ): AgentResult {
        val spec = agent.spec
        val systemPrompt = buildSystemPrompt(spec.systemPrompt, context)
        val messages = mutableListOf(Message.user(task))
        var totalUsage = TokenUsage.ZERO

        try {
            while (true) {
                // a. 检查取消令牌（LLM 调用前检查点 — Req 10.1）
                checkCancellation(cancellationToken)

                // b. 执行 PRE_LLM_CALL Hook
                val preHookContext = HookContext(
                    trigger = HookTrigger.PRE_LLM_CALL,
                    agentId = spec.name,
                    sessionId = context.sessionId,
                )
                val preResult = hookManager.execute(HookTrigger.PRE_LLM_CALL, preHookContext)
                if (preResult is HookResult.Abort) {
                    logger.warn("PRE_LLM_CALL hook aborted: {}", preResult.reason)
                    return AgentResult.Error(
                        message = "Hook aborted: ${preResult.reason}",
                        code = "HOOK_ABORT",
                    )
                }

                // 再次检查取消令牌（Hook 执行后、LLM 调用前 — Req 10.1, 10.3）
                checkCancellation(cancellationToken)

                // c. 调用 LLM
                val request = CompletionRequest(
                    model = spec.model,
                    messages = messages,
                    temperature = spec.temperature,
                    maxTokens = spec.maxTokens,
                    thinkingConfig = spec.thinking,
                    systemPrompt = systemPrompt,
                )

                val response: CompletionResponse = llmProvider.complete(request)
                totalUsage += response.tokenUsage

                // LLM 调用后检查取消令牌（Req 10.3 — 下一个检查点中断）
                checkCancellation(cancellationToken)

                // d. 执行 POST_LLM_CALL Hook
                val postHookContext = HookContext(
                    trigger = HookTrigger.POST_LLM_CALL,
                    agentId = spec.name,
                    sessionId = context.sessionId,
                    response = response,
                )
                hookManager.execute(HookTrigger.POST_LLM_CALL, postHookContext)

                // e/f. 判断是否有工具调用
                if (response.toolCalls.isNotEmpty()) {
                    // 添加 assistant 消息（含工具调用）
                    messages.add(Message.assistant(response.content, response.toolCalls))

                    // 执行每个工具调用
                    for (toolCall in response.toolCalls) {
                        // 工具调用前检查取消令牌（Req 10.2）
                        checkCancellation(cancellationToken)

                        val arguments = parseArguments(toolCall.argumentsJson)
                        val toolResult = toolExecutor.execute(
                            toolName = toolCall.name,
                            arguments = arguments,
                            agentId = spec.name,
                        )

                        val resultContent = when (toolResult) {
                            is ToolResult.Success -> toolResult.output
                            is ToolResult.Error -> "Error: ${toolResult.error}"
                            is ToolResult.NeedsApproval -> "Needs approval: ${toolResult.reason}"
                        }

                        messages.add(Message.tool(resultContent, toolCall.id))
                    }
                    // 继续循环
                } else {
                    // 无工具调用 → 返回结果
                    return AgentResult.Success(
                        content = response.content,
                        usage = totalUsage,
                    )
                }
            }
        } catch (e: TaskCancelledException) {
            val reason = e.reason
            logger.info("AgentLoop cancelled for agent '{}': {}", spec.name, reason)
            return AgentResult.Error(
                message = "Agent execution cancelled: $reason",
                code = "CANCELLED",
                retryable = false,
                cause = e,
            )
        }
    }

    /**
     * 检查取消令牌状态，已取消则抛出 TaskCancelledException。
     * 集中化的取消检查点，用于 LLM 调用前和工具调用前。
     */
    private fun checkCancellation(cancellationToken: CancellationToken) {
        cancellationToken.throwIfCancelled()
    }

    /**
     * 构建系统提示词
     *
     * 将 Agent 的基础 systemPrompt 与上下文中的 wisdom 和 memory 合并。
     */
    private fun buildSystemPrompt(basePrompt: String, context: AgentContext): String {
        val parts = mutableListOf(basePrompt)

        if (context.wisdom.isNotEmpty()) {
            parts.add("\n\n## Wisdom\n" + context.wisdom.joinToString("\n") { "- $it" })
        }

        if (context.memory.isNotEmpty()) {
            parts.add("\n\n## Memory\n" + context.memory.entries.joinToString("\n") { "- ${it.key}: ${it.value}" })
        }

        return parts.joinToString("")
    }

    /**
     * 解析工具调用参数 JSON
     */
    @Suppress("UNCHECKED_CAST")
    private fun parseArguments(argumentsJson: String): Map<String, Any?> {
        if (argumentsJson.isBlank()) return emptyMap()
        return try {
            val element = json.parseToJsonElement(argumentsJson)
            jsonElementToMap(element)
        } catch (e: Exception) {
            logger.warn("Failed to parse tool arguments: {}", argumentsJson, e)
            emptyMap()
        }
    }

    /**
     * 将 JsonElement 转换为 Map
     */
    private fun jsonElementToMap(element: kotlinx.serialization.json.JsonElement): Map<String, Any?> {
        if (element !is kotlinx.serialization.json.JsonObject) return emptyMap()
        return element.mapValues { (_, value) -> jsonElementToValue(value) }
    }

    /**
     * 将 JsonElement 转换为普通值
     */
    private fun jsonElementToValue(element: kotlinx.serialization.json.JsonElement): Any? {
        return when (element) {
            is kotlinx.serialization.json.JsonPrimitive -> {
                when {
                    element.isString -> element.content
                    element.content == "true" -> true
                    element.content == "false" -> false
                    element.content == "null" -> null
                    element.content.contains('.') -> element.content.toDoubleOrNull()
                    else -> element.content.toLongOrNull() ?: element.content
                }
            }
            is kotlinx.serialization.json.JsonArray -> element.map { jsonElementToValue(it) }
            is kotlinx.serialization.json.JsonObject -> jsonElementToMap(element)
            else -> null
        }
    }
}
