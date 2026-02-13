package com.everflow.skill.trigger

/**
 * Glob 触发器
 *
 * 对文件路径进行 glob 模式匹配，支持 **、*、? 通配符。
 */
class GlobTrigger(private val pattern: String) : SkillTrigger {

    private val regex: Regex by lazy {
        pattern
            .replace(".", "\\.")
            .replace("**/", "(.*/)?")
            .replace("*", "[^/]*")
            .replace("?", "[^/]")
            .let { Regex(it) }
    }

    override fun matches(input: String): Boolean = regex.containsMatchIn(input)
}
