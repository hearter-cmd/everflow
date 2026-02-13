package com.everflow.core.api

/**
 * 组件生命周期接口
 *
 * 所有需要启动/停止的组件都应实现此接口。
 * 遵循模板方法模式，子类实现具体的启动/停止逻辑。
 */
interface Lifecycle {

    /** 启动组件，应在启动完成后返回，或抛出异常 */
    suspend fun start()

    /** 停止组件，确保资源被正确释放 */
    suspend fun stop()

    /** 检查组件是否正在运行 */
    fun isRunning(): Boolean
}

/**
 * 生命周期状态
 * 对应 protocols/core/lifecycle.proto 中的 LifecycleState
 */
enum class LifecycleState {
    CREATED,
    STARTING,
    RUNNING,
    STOPPING,
    STOPPED,
    FAILED;

    /** 判断是否为终态 */
    val isTerminal: Boolean
        get() = this == STOPPED || this == FAILED

    /** 判断是否活跃 */
    val isActive: Boolean
        get() = this == STARTING || this == RUNNING
}

/**
 * 带状态的生命周期
 *
 * 通过状态机模式管理组件生命周期状态转换，
 * 确保状态变更的合法性和线程安全性。
 */
interface StatefulLifecycle : Lifecycle {

    /** 当前生命周期状态 */
    val state: LifecycleState
}

/**
 * 生命周期状态转换规则
 *
 * 采用状态机模式，定义合法的状态转换路径。
 */
object LifecycleTransitions {

    private val validTransitions: Map<LifecycleState, Set<LifecycleState>> = mapOf(
        LifecycleState.CREATED to setOf(LifecycleState.STARTING, LifecycleState.FAILED),
        LifecycleState.STARTING to setOf(LifecycleState.RUNNING, LifecycleState.FAILED),
        LifecycleState.RUNNING to setOf(LifecycleState.STOPPING, LifecycleState.FAILED),
        LifecycleState.STOPPING to setOf(LifecycleState.STOPPED, LifecycleState.FAILED),
        LifecycleState.STOPPED to emptySet(),
        LifecycleState.FAILED to setOf(LifecycleState.STARTING),
    )

    /** 校验状态转换是否合法 */
    fun isValid(from: LifecycleState, to: LifecycleState): Boolean =
        validTransitions[from]?.contains(to) ?: false

    /** 获取允许的目标状态集 */
    fun allowedTargets(from: LifecycleState): Set<LifecycleState> =
        validTransitions[from] ?: emptySet()
}

/**
 * 抽象生命周期基类
 *
 * 使用模板方法模式，提供生命周期状态管理的通用实现。
 * 子类只需实现 [doStart] 和 [doStop] 方法。
 */
abstract class AbstractLifecycle : StatefulLifecycle {

    @Volatile
    override var state: LifecycleState = LifecycleState.CREATED
        protected set

    override fun isRunning(): Boolean = state == LifecycleState.RUNNING

    override suspend fun start() {
        transitionTo(LifecycleState.STARTING)
        try {
            doStart()
            transitionTo(LifecycleState.RUNNING)
        } catch (e: Exception) {
            transitionTo(LifecycleState.FAILED)
            throw e
        }
    }

    override suspend fun stop() {
        if (state.isTerminal) return
        transitionTo(LifecycleState.STOPPING)
        try {
            doStop()
            transitionTo(LifecycleState.STOPPED)
        } catch (e: Exception) {
            transitionTo(LifecycleState.FAILED)
            throw e
        }
    }

    /** 子类实现具体启动逻辑 */
    protected abstract suspend fun doStart()

    /** 子类实现具体停止逻辑 */
    protected abstract suspend fun doStop()

    @Synchronized
    protected fun transitionTo(newState: LifecycleState) {
        require(LifecycleTransitions.isValid(state, newState)) {
            "Invalid lifecycle transition: $state -> $newState. " +
                "Allowed: ${LifecycleTransitions.allowedTargets(state)}"
        }
        state = newState
    }
}
