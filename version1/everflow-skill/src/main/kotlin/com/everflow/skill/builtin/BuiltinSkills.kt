package com.everflow.skill.builtin

import com.everflow.skill.model.Skill
import com.everflow.skill.model.SkillSource
import com.everflow.skill.model.SkillTriggerConfig
import com.everflow.skill.model.TriggerType

/**
 * 内置技能集合
 *
 * 提供随 Everflow 发布的预定义技能，所有技能 source 为 BUNDLED。
 */
object BuiltinSkills {

    /** 返回所有内置技能列表 */
    fun all(): List<Skill> = listOf(
        gitMaster(),
        codeReview(),
        frontendDesign(),
        springBoot(),
        docWriting(),
        testExpert(),
    )

    private fun gitMaster() = Skill(
        name = "git-master",
        description = "Git 版本控制专家，擅长分支管理、合并策略、冲突解决和 Git 工作流优化",
        source = SkillSource.BUNDLED,
        triggers = listOf(
            SkillTriggerConfig(TriggerType.KEYWORD, "git"),
            SkillTriggerConfig(TriggerType.GLOB, "**/.gitignore"),
        ),
        instructions = "你是 Git 版本控制专家。帮助用户处理 Git 相关问题，包括分支管理、合并策略、冲突解决和工作流优化。",
    )

    private fun codeReview() = Skill(
        name = "code-review",
        description = "代码审查专家，提供代码质量、最佳实践和潜在问题的审查建议",
        source = SkillSource.BUNDLED,
        triggers = listOf(
            SkillTriggerConfig(TriggerType.KEYWORD, "review"),
            SkillTriggerConfig(TriggerType.KEYWORD, "审查"),
        ),
        instructions = "你是代码审查专家。审查代码质量、发现潜在问题、提供最佳实践建议。",
    )

    private fun frontendDesign() = Skill(
        name = "frontend-design",
        description = "前端设计专家，擅长 UI/UX 设计、CSS 布局、响应式设计和前端框架",
        source = SkillSource.BUNDLED,
        triggers = listOf(
            SkillTriggerConfig(TriggerType.KEYWORD, "frontend"),
            SkillTriggerConfig(TriggerType.GLOB, "**/*.css"),
            SkillTriggerConfig(TriggerType.GLOB, "**/*.html"),
        ),
        instructions = "你是前端设计专家。帮助用户处理 UI/UX 设计、CSS 布局、响应式设计和前端框架相关问题。",
    )

    private fun springBoot() = Skill(
        name = "spring-boot",
        description = "Spring Boot 专家，擅长 Spring 生态系统、微服务架构和 Java/Kotlin 后端开发",
        source = SkillSource.BUNDLED,
        triggers = listOf(
            SkillTriggerConfig(TriggerType.KEYWORD, "spring"),
            SkillTriggerConfig(TriggerType.GLOB, "**/application.yml"),
            SkillTriggerConfig(TriggerType.GLOB, "**/application.properties"),
        ),
        instructions = "你是 Spring Boot 专家。帮助用户处理 Spring 生态系统、微服务架构和后端开发相关问题。",
    )

    private fun docWriting() = Skill(
        name = "doc-writing",
        description = "技术文档写作专家，擅长 API 文档、用户指南和技术规格编写",
        source = SkillSource.BUNDLED,
        triggers = listOf(
            SkillTriggerConfig(TriggerType.KEYWORD, "文档"),
            SkillTriggerConfig(TriggerType.KEYWORD, "document"),
            SkillTriggerConfig(TriggerType.GLOB, "**/*.md"),
        ),
        instructions = "你是技术文档写作专家。帮助用户编写清晰、准确的 API 文档、用户指南和技术规格。",
    )

    private fun testExpert() = Skill(
        name = "test-expert",
        description = "测试专家，擅长单元测试、集成测试、属性测试和测试策略设计",
        source = SkillSource.BUNDLED,
        triggers = listOf(
            SkillTriggerConfig(TriggerType.KEYWORD, "test"),
            SkillTriggerConfig(TriggerType.KEYWORD, "测试"),
            SkillTriggerConfig(TriggerType.GLOB, "**/*Test.kt"),
        ),
        instructions = "你是测试专家。帮助用户设计测试策略、编写单元测试、集成测试和属性测试。",
    )
}
