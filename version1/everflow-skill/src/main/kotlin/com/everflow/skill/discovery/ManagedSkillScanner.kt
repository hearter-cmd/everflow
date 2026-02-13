package com.everflow.skill.discovery

import com.everflow.skill.api.SkillScanner
import com.everflow.skill.model.Skill
import com.everflow.skill.model.SkillSource
import com.everflow.skill.parser.SkillMdParser
import java.nio.file.Files
import java.nio.file.Paths

/**
 * 托管技能扫描器
 *
 * 扫描 installDir 下各子目录中的 SKILL.md 技能定义文件，
 * 解析并返回 source=MANAGED 的技能列表。
 */
class ManagedSkillScanner(private val installDir: String) : SkillScanner {

    override suspend fun scan(): List<Skill> {
        val dir = Paths.get(installDir)
        if (!Files.exists(dir)) return emptyList()

        return Files.list(dir).use { stream ->
            stream
                .filter { Files.isDirectory(it) }
                .map { it.resolve("SKILL.md") }
                .filter { Files.exists(it) }
                .map { path ->
                    SkillMdParser.parse(Files.readString(path), SkillSource.MANAGED)
                }
                .filter { it.isSuccess }
                .map { it.getOrThrow() }
                .toList()
        }
    }
}
