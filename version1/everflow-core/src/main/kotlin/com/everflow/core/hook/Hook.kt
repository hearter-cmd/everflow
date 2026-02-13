package com.everflow.core.hook

import com.everflow.core.api.Named
import com.everflow.core.api.Prioritized
import com.everflow.core.model.Metadata
import com.everflow.core.model.ToolCall

/**
 * Hook 触发点
 *
 * 对应 protocols/core/hook.proto 中的 HookTrigger 枚举。
 * 定义系统中所有可被 Hook 拦截的位置。
 */
enum class HookTrigger {
    // LLM 相关
    PRE_LLM_CALL,
    POST_LLM_CALL,

    // 工具相关
    PRE_TOOL_USE,
    POST_TOOL_USE,

    // Agent 相关
    ON_AGENT_START,
    ON_AGENT_STOP,
    ON_AGENT_ERROR,

    // 任务相关
    ON_TASK_CREATE,
    ON_TASK_COMPLETE,

    // 工作流相关
    ON_WORKFLOW_START,
    ON_WORKFLOW_STEP,
    ON_WORKFLOW_END,
}

/**
 * Hook 上下文 — 值对象
 *
 * 对应 protocols/core/hook.proto 中的 HookContext。
 * 携带 Hook 执行时的所有上下文信息。
 * 不可变对象，变更通过 copy() 或便捷方法实现。
 */
data class HookContext(
    val trigger: HookTrigger,
    val agentId: String? = null,
    val taskId: String? = null,
    val sessionId: String? = null,
    val toolCall: ToolCall? = null,
    val toolResult: String? = null,
    val errorMessage: String? = null,
    val request: Any? = null,
    val response: Any? = null,
    val metadata: Metadata = Metadata.EMPTY,
) {
    /** 追加元数据 */
    fun withMetadata(vararg pairs: Pair<String, String>): HookContext =
        copy(metadata = metadata.with(*pairs))

    /** 设置请求 */
    fun withRequest(request: Any): HookContext = copy(request = request)

    /** 设置响应 */
    fun withResponse(response: Any): HookContext = copy(response = response)
}

/**
 * Hook 执行结果 — 密封类
 *
 * 对应 protocols/core/hook.proto 中的 HookResult。
 * 使用密封类实现穷尽式模式匹配，编译时保证所有分支被处理。
 *
 * 设计模式：命令模式（Command Pattern）—— 结果即指令
 */
sealed class HookResult {
    /** 继续执行下一个 Hook */
    data object Continue : HookResult()

    /** 修改上下文后继续 */
    data class Modify(val context: HookContext) : HookResult()

    /** 中止整个操作 */
    data class Abort(val reason: String) : HookResult()

    /** 请求重试 */
    data class Retry(val delayMs: Long = 0) : HookResult()
}

/**
 * Hook 接口
 *
 * 对应 protocols/core/hook.proto 中的 HookRegistration。
 * 实现责任链模式中的处理器角色。
 *
 * 优先级越高越先执行，允许动态启用/禁用。
 */
interface Hook : Named, Prioritized {
    /** 触发点 */
    val trigger: HookTrigger

    /** 是否启用 */
    val enabled: Boolean get() = true

    /**
     * 执行 Hook 逻辑
     *
     * @param context 当前上下文
     * @return 执行结果，决定后续行为
     */
    suspend fun execute(context: HookContext): HookResult
}

/**
 * 抽象 Hook 基类
 *
 * 提供通用属性的默认实现，子类只需实现 [doExecute]。
 */
abstract class AbstractHook(
    override val name: String,
    override val trigger: HookTrigger,
    override val priority: Int = 0,
    override val enabled: Boolean = true,
) : Hook {

    override suspend fun execute(context: HookContext): HookResult {
        if (!enabled) return HookResult.Continue
        return doExecute(context)
    }

    protected abstract suspend fun doExecute(context: HookContext): HookResult
}

/**
 * Lambda Hook — 便捷创建 Hook
 *
 * 用于简单场景，无需定义类。
 */
class LambdaHook(
    override val name: String,
    override val trigger: HookTrigger,
    override val priority: Int = 0,
    override val enabled: Boolean = true,
    private val action: suspend (HookContext) -> HookResult,
) : Hook {
    override suspend fun execute(context: HookContext): HookResult = action(context)
}
