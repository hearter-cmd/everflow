package com.everflow.skill.trigger

/**
 * 技能触发器接口
 *
 * 定义触发器匹配逻辑，用于判断输入是否满足触发条件。
 */
interface SkillTrigger {

    /**
     * 判断输入是否匹配触发条件。
     *
     * @param input 输入文本或路径
     * @return 是否匹配
     */
    fun matches(input: String): Boolean
}
