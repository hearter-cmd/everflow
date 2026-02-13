package com.everflow.skill.parser

import com.charleskorn.kaml.Yaml
import com.everflow.skill.model.Skill
import com.everflow.skill.model.SkillFrontmatter
import com.everflow.skill.model.SkillSource

/**
 * SKILL.md 解析器
 *
 * 解析 YAML frontmatter + markdown body 格式的技能定义文件。
 */
object SkillMdParser {

    private val yaml = Yaml.default
    private const val DELIMITER = "---"

    /**
     * 解析 SKILL.md 内容
     *
     * @param content SKILL.md 文件内容
     * @param source 技能来源，默认 WORKSPACE
     * @return 解析结果
     */
    fun parse(content: String, source: SkillSource = SkillSource.WORKSPACE): Result<Skill> = runCatching {
        val trimmed = content.trimStart()
        require(trimmed.startsWith(DELIMITER)) { "SKILL.md must start with frontmatter delimiter '---'" }

        val afterFirst = trimmed.substring(DELIMITER.length).trimStart('\r', '\n')
        val endIndex = afterFirst.indexOf("\n$DELIMITER")
        require(endIndex >= 0) { "SKILL.md missing closing frontmatter delimiter '---'" }

        val yamlContent = afterFirst.substring(0, endIndex).trim()
        val body = afterFirst.substring(endIndex + DELIMITER.length + 1).trim()

        val frontmatter = yaml.decodeFromString(SkillFrontmatter.serializer(), yamlContent)

        Skill(
            name = frontmatter.name,
            description = frontmatter.description,
            instructions = body,
            source = source,
            triggers = frontmatter.triggers,
            mcpServers = frontmatter.mcpServers,
            tools = frontmatter.tools,
            enabled = frontmatter.enabled,
        )
    }
}
