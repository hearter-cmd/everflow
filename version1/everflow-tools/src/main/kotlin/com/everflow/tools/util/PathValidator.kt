package com.everflow.tools.util

import com.everflow.tools.model.PathRestrictions

/**
 * 路径校验器 — 根据 PathRestrictions 校验文件路径访问权限
 *
 * 校验逻辑：
 * 1. 路径规范化（normalize）
 * 2. 匹配 deniedPatterns 中的正则模式 → 返回 false
 * 3. allowedPaths 非空且路径不在任何允许前缀下 → 返回 false
 * 4. allowedPaths 为空且不匹配任何 deniedPatterns → 返回 true
 */
object PathValidator {

    /**
     * 校验给定路径是否被允许访问。
     *
     * @param path 待校验的文件路径
     * @param restrictions 路径限制配置
     * @return true 表示允许访问，false 表示拒绝
     */
    fun isAllowed(path: String, restrictions: PathRestrictions): Boolean {
        val normalized = java.nio.file.Paths.get(path).normalize().toString()

        for (pattern in restrictions.deniedPatterns) {
            if (Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(normalized)) return false
        }

        if (restrictions.allowedPaths.isNotEmpty()) {
            return restrictions.allowedPaths.any { normalized.startsWith(it) }
        }

        return true
    }
}
