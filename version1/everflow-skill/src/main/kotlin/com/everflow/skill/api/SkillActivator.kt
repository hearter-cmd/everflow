package com.everflow.skill.api

import com.everflow.skill.model.ActivationReason
import com.everflow.skill.model.SkillActivation

/**
 * 技能激活器接口 — 端口
 *
 * 管理技能的激活与停用。
 */
interface SkillActivator {
    /** 激活技能 */
    suspend fun activate(skillName: String, reason: ActivationReason): SkillActivation

    /** 停用技能 */
    suspend fun deactivate(skillName: String)

    /** 获取所有活跃技能 */
    fun getActiveSkills(): List<SkillActivation>
}
