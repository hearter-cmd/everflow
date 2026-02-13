package com.everflow.skill.parser

import com.charleskorn.kaml.Yaml
import com.everflow.skill.model.Skill
import com.everflow.skill.model.SkillFrontmatter

/**
 * SKILL.md 格式化输出器
 *
 * 将 Skill 转换为 YAML frontmatter + markdown body 格式。
 */
object SkillMdPrinter {

    private val yaml = Yaml.default

    /**
     * 将 Skill 格式化为 SKILL.md 内容
     *
     * @param skill 技能定义
     * @return SKILL.md 格式的字符串
     */
    fun print(skill: Skill): String {
        val frontmatter = SkillFrontmatter(
            name = skill.name,
            description = skill.description,
            triggers = skill.triggers,
            mcpServers = skill.mcpServers,
            tools = skill.tools,
            enabled = skill.enabled,
        )
        val yamlContent = yaml.encodeToString(SkillFrontmatter.serializer(), frontmatter)
        return buildString {
            appendLine("---")
            appendLine(yamlContent)
            appendLine("---")
            if (skill.instructions.isNotEmpty()) {
                append(skill.instructions)
            }
        }
    }
}
