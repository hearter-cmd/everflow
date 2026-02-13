package com.everflow.tools.model

import kotlinx.serialization.Serializable

/**
 * 工具分类枚举
 *
 * 按功能域对工具进行分类，用于策略检查和工具发现。
 */
@Serializable
enum class ToolCategory {
    FILE,
    SEARCH,
    SHELL,
    WEB,
    LSP,
    AGENT,
    GIT,
    SKILL,
    OTHER,
}
