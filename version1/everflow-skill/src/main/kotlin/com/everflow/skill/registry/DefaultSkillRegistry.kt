package com.everflow.skill.registry

import com.everflow.skill.api.SkillRegistry
import com.everflow.skill.model.Skill
import com.everflow.skill.model.TriggerType
import java.util.concurrent.ConcurrentHashMap

/**
 * 默认技能注册表实现
 *
 * 基于优先级的覆盖策略：高优先级来源覆盖低优先级，反之保留。
 * 使用 ConcurrentHashMap 保证线程安全。
 */
class DefaultSkillRegistry : SkillRegistry {

    private val skills = ConcurrentHashMap<String, Skill>()

    override fun register(skill: Skill) {
        skills.compute(skill.name) { _, existing ->
            if (existing == null || skill.source.priority >= existing.source.priority) {
                skill
            } else {
                existing
            }
        }
    }

    override fun unregister(name: String) {
        skills.remove(name)
    }

    override fun get(name: String): Skill? = skills[name]

    override fun list(): List<Skill> = skills.values.toList()

    override fun findByTrigger(context: String): List<Skill> =
        skills.values.filter { skill ->
            skill.enabled && skill.triggers.any { trigger ->
                when (trigger.type) {
                    TriggerType.KEYWORD -> trigger.pattern != null && context.contains(trigger.pattern, ignoreCase = true)
                    TriggerType.GLOB -> trigger.pattern != null && matchGlob(trigger.pattern, context)
                    TriggerType.ALWAYS -> true
                    TriggerType.MANUAL -> false
                }
            }
        }

    private fun matchGlob(pattern: String, input: String): Boolean {
        val regex = pattern
            .replace(".", "\\.")
            .replace("*", ".*")
            .replace("?", ".")
        return Regex(regex).containsMatchIn(input)
    }
}
