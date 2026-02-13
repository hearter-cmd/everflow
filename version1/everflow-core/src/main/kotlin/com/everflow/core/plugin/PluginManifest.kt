package com.everflow.core.plugin

import com.everflow.core.api.Named
import com.everflow.core.api.Prioritized
import com.everflow.core.api.Versioned
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 插件清单 — 值对象
 *
 * 对应 schemas/plugin.schema.json 的定义。
 * 语言无关的插件声明规范，替代 Java SPI 机制（见 ADR-002）。
 *
 * 借鉴 Claude Code 的 marketplace 注册表设计，增加了：
 * - category: 分类体系
 * - source:   Git 仓库来源
 * - versionLock: Git SHA 精确锁定
 * - autoUpdate: 自动更新策略
 * - components: 插件组件声明（commands, agents, hooks, skills）
 */
@Serializable
data class PluginManifest(
    override val name: String,
    override val version: String,
    val description: String = "",
    /** 插件分类（借鉴 Claude Code marketplace 分类体系） */
    val category: PluginCategory = PluginCategory.OTHER,
    /** Git 仓库来源 URL（如 "github:org/repo/plugins/name"） */
    val source: String? = null,
    /** 版本精确锁定（Git SHA，如 "commit:68ba4785"），用于可复现构建 */
    @SerialName("version_lock")
    val versionLock: String? = null,
    /** 是否允许自动更新 */
    @SerialName("auto_update")
    val autoUpdate: Boolean = false,
    /** 插件包含的组件声明 */
    val components: PluginComponents = PluginComponents(),
    val provides: List<PluginProvide> = emptyList(),
    val requires: List<PluginDependency> = emptyList(),
    val hooks: List<PluginHook> = emptyList(),
) : Named, Versioned {

    init {
        require(name.isNotBlank()) { "Plugin name must not be blank" }
        require(name.matches(NAME_PATTERN)) {
            "Plugin name must match pattern: ^[a-z][a-z0-9-]*$, got: $name"
        }
        require(version.matches(VERSION_PATTERN)) {
            "Plugin version must follow semver: x.y.z, got: $version"
        }
    }

    companion object {
        /** 清单文件名 */
        const val MANIFEST_FILENAME = "manifest.json"

        private val NAME_PATTERN = Regex("^[a-z][a-z0-9-]*$")
        private val VERSION_PATTERN = Regex("^\\d+\\.\\d+\\.\\d+$")
    }
}

/**
 * 插件分类 — 借鉴 Claude Code marketplace 分类体系
 */
@Serializable
enum class PluginCategory {
    @SerialName("development") DEVELOPMENT,
    @SerialName("productivity") PRODUCTIVITY,
    @SerialName("learning") LEARNING,
    @SerialName("security") SECURITY,
    @SerialName("integration") INTEGRATION,
    @SerialName("other") OTHER,
}

/**
 * 插件组件声明 — 借鉴 Claude Code 插件注册表
 *
 * 声明插件包含的各类组件，用于注册表索引和发现。
 */
@Serializable
data class PluginComponents(
    val commands: List<String> = emptyList(),
    val agents: List<String> = emptyList(),
    val hooks: List<String> = emptyList(),
    val skills: List<String> = emptyList(),
    val tools: List<String> = emptyList(),
)

/**
 * 插件提供的接口实现声明
 */
@Serializable
data class PluginProvide(
    @SerialName("interface")
    val interfaceName: String,
    val implementation: String,
    override val priority: Int = 0,
    @SerialName("config_schema")
    val configSchema: String? = null,
) : Prioritized {

    init {
        require(interfaceName.isNotBlank()) { "Interface name must not be blank" }
        require(implementation.isNotBlank()) { "Implementation name must not be blank" }
    }
}

/**
 * 插件依赖声明
 */
@Serializable
data class PluginDependency(
    val name: String,
    val version: String? = null,
)

/**
 * 插件 Hook 声明
 */
@Serializable
data class PluginHook(
    val name: String,
    val trigger: String,
    val priority: Int = 0,
)

/**
 * 已加载的插件信息
 *
 * 包含清单信息和加载来源路径。
 * 作为 PluginRegistry 中的注册单元。
 */
data class LoadedPlugin(
    val manifest: PluginManifest,
    val basePath: String,
) : Named by manifest, Versioned by manifest {

    /** 获取该插件提供的所有接口名 */
    val providedInterfaces: Set<String>
        get() = manifest.provides.map { it.interfaceName }.toSet()
}
