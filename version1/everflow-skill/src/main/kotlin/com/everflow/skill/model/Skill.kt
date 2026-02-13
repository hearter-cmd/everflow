package com.everflow.skill.model

import kotlinx.serialization.Serializable

/**
 * 技能定义 — 值对象
 *
 * 描述一个可激活的技能，包含名称、描述、指令、触发器等。
 */
@Serializable
data class Skill(
    val name: String,
    val description: String,
    val instructions: String = "",
    val source: SkillSource = SkillSource.BUNDLED,
    val triggers: List<SkillTriggerConfig> = emptyList(),
    val mcpServers: List<McpServerRef> = emptyList(),
    val tools: List<String> = emptyList(),
    val enabled: Boolean = true,
) {
    init {
        require(name.isNotBlank()) { "Skill name must not be blank" }
    }
}

/**
 * 技能来源枚举
 *
 * 优先级：WORKSPACE (20) > MANAGED (10) > BUNDLED (0)
 */
@Serializable
enum class SkillSource(val priority: Int) {
    BUNDLED(0),
    MANAGED(10),
    WORKSPACE(20),
}

/**
 * 技能触发器配置 — 值对象
 */
@Serializable
data class SkillTriggerConfig(
    val type: TriggerType,
    val pattern: String? = null,
)

/**
 * 触发器类型枚举
 */
@Serializable
enum class TriggerType {
    KEYWORD, GLOB, MANUAL, ALWAYS,
}

/**
 * MCP 服务器引用 — 值对象
 */
@Serializable
data class McpServerRef(
    val name: String,
    val command: String,
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
)

/**
 * 技能激活记录 — 值对象
 */
data class SkillActivation(
    val skill: Skill,
    val activatedAt: Long,
    val reason: ActivationReason,
    val active: Boolean = true,
)

/**
 * 激活原因枚举
 */
@Serializable
enum class ActivationReason {
    MANUAL, TRIGGER_MATCH, ALWAYS_ON, PROJECT_CONTEXT,
}
