package com.everflow.skill.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * SKILL.md frontmatter 模型 — 值对象
 *
 * 用于 YAML 解析，映射 SKILL.md 文件的 frontmatter 部分。
 */
@Serializable
data class SkillFrontmatter(
    val name: String,
    val description: String = "",
    val triggers: List<SkillTriggerConfig> = emptyList(),
    @SerialName("mcp_servers")
    val mcpServers: List<McpServerRef> = emptyList(),
    val tools: List<String> = emptyList(),
    val enabled: Boolean = true,
)
