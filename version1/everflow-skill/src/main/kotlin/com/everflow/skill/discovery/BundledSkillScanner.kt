package com.everflow.skill.discovery

import com.everflow.skill.api.SkillScanner
import com.everflow.skill.builtin.BuiltinSkills
import com.everflow.skill.model.Skill

/**
 * 内置技能扫描器
 *
 * 返回所有随 Everflow 发布的内置技能。
 */
class BundledSkillScanner : SkillScanner {

    override suspend fun scan(): List<Skill> = BuiltinSkills.all()
}
