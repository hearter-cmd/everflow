package com.everflow.core.config

/**
 * 配置接口 — 抽象配置访问
 *
 * 提供类型安全的配置值访问。
 * 支持层次化的键路径（如 "llm.providers.anthropic.api_key"）。
 *
 * 设计模式：适配器模式（将不同配置源适配为统一接口）
 */
interface Config {

    /** 获取字符串值 */
    fun getString(key: String): String?
    fun getString(key: String, default: String): String = getString(key) ?: default

    /** 获取整数值 */
    fun getInt(key: String): Int?
    fun getInt(key: String, default: Int): Int = getInt(key) ?: default

    /** 获取长整数值 */
    fun getLong(key: String): Long?
    fun getLong(key: String, default: Long): Long = getLong(key) ?: default

    /** 获取双精度浮点数 */
    fun getDouble(key: String): Double?
    fun getDouble(key: String, default: Double): Double = getDouble(key) ?: default

    /** 获取布尔值 */
    fun getBoolean(key: String): Boolean?
    fun getBoolean(key: String, default: Boolean): Boolean = getBoolean(key) ?: default

    /** 获取子配置 */
    fun getConfig(key: String): Config?

    /** 获取字符串列表 */
    fun getStringList(key: String): List<String>

    /** 检查键是否存在 */
    fun hasPath(key: String): Boolean

    /** 获取所有键 */
    fun keys(): Set<String>

    /** 转为 Map */
    fun toMap(): Map<String, Any?>
}

/**
 * 配置源接口
 *
 * 代表一个配置数据来源（如文件、环境变量、命令行参数）。
 * 按优先级排序，数字越大优先级越高。
 */
interface ConfigSource {
    val name: String
    val priority: Int

    /** 该配置源所属的层级 */
    val level: ConfigLevel get() = ConfigLevel.PROJECT

    fun load(): Config
}

/**
 * 配置层级 — 借鉴 Claude Code 四级配置体系
 *
 * 四级优先级合并设计，企业级应用最佳实践。
 * MANAGED 级别的配置**不可被下级覆盖**，确保安全策略强制执行。
 *
 * ```
 * 优先级（高 → 低）：
 * Level 4: MANAGED  — 企业策略强制，不可覆盖（/etc/everflow/managed-settings.yaml）
 * Level 3: USER     — 用户全局配置（~/.everflow/config.yaml）
 * Level 2: PROJECT  — 项目级配置（.everflow/config.yaml）
 * Level 1: LOCAL    — 本地测试覆盖（config.local.yaml，gitignored）
 * Level 0: DEFAULT  — 代码默认值
 * ```
 */
enum class ConfigLevel(
    val priority: Int,
    /** 是否允许被更低级别覆盖 */
    val overridable: Boolean,
    /** 层级描述 */
    val description: String,
) {
    /** 代码默认值 — 最低优先级 */
    DEFAULT(0, overridable = true, "Code defaults"),

    /** 本地测试覆盖 — config.local.yaml（应加入 .gitignore） */
    LOCAL(100, overridable = true, "Local override (gitignored)"),

    /** 项目级配置 — .everflow/config.yaml */
    PROJECT(200, overridable = true, "Project settings"),

    /** 用户全局配置 — ~/.everflow/config.yaml */
    USER(300, overridable = true, "User global settings"),

    /** 环境变量 */
    ENVIRONMENT(350, overridable = true, "Environment variables"),

    /** 企业策略强制 — 不可被下级覆盖 */
    MANAGED(400, overridable = false, "Enterprise managed (enforced)"),
}
