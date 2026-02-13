package com.everflow.skill.api

import com.everflow.skill.model.Skill

/**
 * 技能扫描器接口 — 端口
 *
 * 从不同来源发现技能。
 */
interface SkillScanner {
    /** 扫描并返回发现的技能列表 */
    suspend fun scan(): List<Skill>
}
