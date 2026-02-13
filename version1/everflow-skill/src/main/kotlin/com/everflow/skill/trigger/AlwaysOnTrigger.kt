package com.everflow.skill.trigger

/**
 * 常驻触发器
 *
 * 对任何输入始终返回 true。
 */
class AlwaysOnTrigger : SkillTrigger {

    override fun matches(input: String): Boolean = true
}
