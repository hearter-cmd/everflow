package com.everflow.skill.api

import com.everflow.skill.model.Skill

/**
 * 技能注册表接口 — 端口
 *
 * 管理技能的注册与发现。
 */
interface SkillRegistry {
    /** 注册技能（基于优先级覆盖） */
    fun register(skill: Skill)

    /** 注销技能 */
    fun unregister(name: String)

    /** 按名称获取技能 */
    fun get(name: String): Skill?

    /** 列出所有已注册技能 */
    fun list(): List<Skill>

    /** 按触发器上下文查找匹配的技能 */
    fun findByTrigger(context: String): List<Skill>
}
