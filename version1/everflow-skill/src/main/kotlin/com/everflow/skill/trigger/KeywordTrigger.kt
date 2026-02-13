package com.everflow.skill.trigger

/**
 * 关键词触发器
 *
 * 对输入文本进行大小写不敏感的关键词包含匹配。
 */
class KeywordTrigger(private val keyword: String) : SkillTrigger {

    override fun matches(input: String): Boolean =
        input.contains(keyword, ignoreCase = true)
}
