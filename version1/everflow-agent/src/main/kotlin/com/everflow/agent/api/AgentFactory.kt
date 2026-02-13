package com.everflow.agent.api

import com.everflow.agent.spec.AgentSpec

/**
 * Agent 工厂接口 — 端口
 *
 * 根据规格创建 Agent 实例，管理规格注册。
 * 初始化时自动注册所有内置 Agent。
 */
interface AgentFactory {
    fun create(spec: AgentSpec): Agent
    fun createByName(name: String): Agent
    fun register(spec: AgentSpec)
    fun getSpec(name: String): AgentSpec?
    fun listSpecs(): List<AgentSpec>
}
