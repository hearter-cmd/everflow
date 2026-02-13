package com.everflow.skill.spec

/**
 * SKILL.md frontmatter 校验器
 *
 * 验证技能名称和描述字段的合法性。
 */
object SkillValidator {

    private val NAME_PATTERN = Regex("^[a-z][a-z0-9-]*[a-z0-9]$")

    /**
     * 校验技能名称和描述。
     *
     * @param name 技能名称
     * @param description 技能描述
     * @return 错误消息列表，空列表表示校验通过
     */
    fun validate(name: String?, description: String?): List<String> {
        val errors = mutableListOf<String>()

        // name 校验
        if (name.isNullOrBlank()) {
            errors.add("name must not be blank")
        } else {
            if (name.length > 64) errors.add("name must not exceed 64 characters")
            if (!NAME_PATTERN.matches(name) && name.length > 1) {
                errors.add("name must match pattern: lowercase letters, digits, hyphens; start with letter, end with letter/digit")
            }
            if (name.length == 1 && !name[0].isLetter()) {
                errors.add("single-char name must be a letter")
            }
            if (name.length == 1 && name[0].isLetter() && !name[0].isLowerCase()) {
                errors.add("name must match pattern: lowercase letters, digits, hyphens; start with letter, end with letter/digit")
            }
            if (name.endsWith("-")) errors.add("name must not end with hyphen")
            if (name.contains("--")) errors.add("name must not contain consecutive hyphens")
        }

        // description 校验
        if (description.isNullOrBlank()) {
            errors.add("description must not be blank")
        } else if (description.length > 1024) {
            errors.add("description must not exceed 1024 characters")
        }

        return errors
    }
}
