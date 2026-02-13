package com.everflow.tools.model

import kotlinx.serialization.Serializable

/**
 * 工具策略 — 值对象
 *
 * 定义工具的访问控制规则。
 */
@Serializable
data class ToolPolicy(
    val allowedTools: Set<String> = emptySet(),
    val deniedTools: Set<String> = emptySet(),
    val requireApprovalTools: Set<String> = emptySet(),
    val pathRestrictions: PathRestrictions? = null,
    val dangerousOps: DangerousOperationsConfig? = null,
)

/**
 * 路径限制 — 值对象
 */
@Serializable
data class PathRestrictions(
    val allowedPaths: List<String> = emptyList(),
    val deniedPatterns: List<String> = emptyList(),
)

/**
 * 危险操作配置 — 值对象
 */
@Serializable
data class DangerousOperationsConfig(
    val allowDangerous: Boolean = false,
    val requireConfirmation: Boolean = true,
    val patterns: List<String> = emptyList(),
)
