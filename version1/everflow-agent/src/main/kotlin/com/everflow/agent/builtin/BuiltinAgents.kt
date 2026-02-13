package com.everflow.agent.builtin

import com.everflow.agent.spec.AgentRole
import com.everflow.agent.spec.AgentSpec
import com.everflow.tools.model.ToolPolicy

/**
 * 内置 Agent 规格集合 — 预定义的 6 个 Agent
 *
 * 提供开箱即用的 Agent 规格：sisyphus（协调者）、oracle（顾问）、
 * developer/researcher/tester/reporter（执行者）。
 */
object BuiltinAgents {

    val sisyphus = AgentSpec(
        name = "sisyphus",
        displayName = "Sisyphus",
        role = AgentRole.COORDINATOR,
        model = "claude-sonnet-4-20250514",
        systemPrompt = "You are Sisyphus, the coordinator agent. You plan, decompose tasks, and delegate to specialist agents.",
        toolPolicy = ToolPolicy(),
        delegateTargets = setOf("oracle", "developer", "researcher", "tester", "reporter"),
    )

    val oracle = AgentSpec(
        name = "oracle",
        displayName = "Oracle",
        role = AgentRole.ADVISOR,
        model = "claude-sonnet-4-20250514",
        systemPrompt = "You are Oracle, the advisor agent. You provide guidance, review plans, and suggest improvements.",
        toolPolicy = ToolPolicy(),
    )

    val developer = AgentSpec(
        name = "developer",
        displayName = "Developer",
        role = AgentRole.EXECUTOR,
        model = "claude-sonnet-4-20250514",
        systemPrompt = "You are Developer, the coding agent. You write, modify, and refactor code.",
        toolPolicy = ToolPolicy(),
    )

    val researcher = AgentSpec(
        name = "researcher",
        displayName = "Researcher",
        role = AgentRole.EXECUTOR,
        model = "claude-sonnet-4-20250514",
        systemPrompt = "You are Researcher, the research agent. You search, analyze, and summarize information.",
        toolPolicy = ToolPolicy(),
    )

    val tester = AgentSpec(
        name = "tester",
        displayName = "Tester",
        role = AgentRole.EXECUTOR,
        model = "claude-sonnet-4-20250514",
        systemPrompt = "You are Tester, the testing agent. You write and run tests, verify correctness.",
        toolPolicy = ToolPolicy(),
    )

    val reporter = AgentSpec(
        name = "reporter",
        displayName = "Reporter",
        role = AgentRole.EXECUTOR,
        model = "claude-sonnet-4-20250514",
        systemPrompt = "You are Reporter, the reporting agent. You generate reports and documentation.",
        toolPolicy = ToolPolicy(),
    )

    private val allSpecs = listOf(sisyphus, oracle, developer, researcher, tester, reporter)
    private val specsByName = allSpecs.associateBy { it.name }

    /** 获取所有内置 Agent 规格 */
    fun getAll(): List<AgentSpec> = allSpecs

    /** 按名称获取 Agent 规格，不存在返回 null */
    fun getByName(name: String): AgentSpec? = specsByName[name]
}
