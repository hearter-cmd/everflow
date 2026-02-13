package com.everflow.skill.registry

import com.everflow.core.exception.NotFoundException
import com.everflow.skill.api.SkillActivator
import com.everflow.skill.api.SkillRegistry
import com.everflow.skill.model.ActivationReason
import com.everflow.skill.model.SkillActivation
import java.util.concurrent.ConcurrentHashMap

/**
 * 默认技能激活器实现
 *
 * 使用 ConcurrentHashMap 存储激活记录。
 */
class DefaultSkillActivator(
    private val registry: SkillRegistry,
) : SkillActivator {

    private val activations = ConcurrentHashMap<String, SkillActivation>()

    override suspend fun activate(skillName: String, reason: ActivationReason): SkillActivation {
        val skill = registry.get(skillName)
            ?: throw NotFoundException(
                message = "Skill not found: $skillName",
                resourceType = "Skill",
                resourceId = skillName,
            )

        val activation = SkillActivation(
            skill = skill,
            activatedAt = System.currentTimeMillis(),
            reason = reason,
            active = true,
        )
        activations[skillName] = activation
        return activation
    }

    override suspend fun deactivate(skillName: String) {
        activations.remove(skillName)
    }

    override fun getActiveSkills(): List<SkillActivation> =
        activations.values.filter { it.active }
}
