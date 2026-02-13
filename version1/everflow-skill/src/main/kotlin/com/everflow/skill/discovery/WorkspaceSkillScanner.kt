package com.everflow.skill.discovery

import com.everflow.skill.api.SkillScanner
import com.everflow.skill.model.Skill
import com.everflow.skill.model.SkillSource
import com.everflow.skill.parser.SkillMdParser
import java.nio.file.Files
import java.nio.file.Paths

/**
 * 工作区技能扫描器
 *
 * 扫描 {workspace}/.everflow/skills/ 目录下的 SKILL.md 文件，
 * 解析并返回 source=WORKSPACE 的技能列表。
 */
class WorkspaceSkillScanner(private val workspacePath: String) : SkillScanner {

    override suspend fun scan(): List<Skill> {
        val skillsDir = Paths.get(workspacePath, ".everflow", "skills")
        if (!Files.exists(skillsDir)) return emptyList()

        return Files.list(skillsDir).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .map { it.resolve("SKILL.md") }
                .filter { Files.exists(it) }
                .map { path ->
                    SkillMdParser.parse(Files.readString(path), SkillSource.WORKSPACE)
                }
                .filter { it.isSuccess }
                .map { it.getOrThrow() }
                .toList()
        }
    }
}
