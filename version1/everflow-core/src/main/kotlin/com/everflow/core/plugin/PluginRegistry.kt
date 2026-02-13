package com.everflow.core.plugin

import com.everflow.core.api.AbstractLifecycle
import com.everflow.core.exception.PluginNotFoundException
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

/**
 * 插件注册表
 *
 * 语言无关的插件管理中心，替代 Java SPI 机制（ADR-002）。
 *
 * 职责：
 * - 扫描 manifest.json 文件发现插件
 * - 按接口名/实现名注册和查询
 * - 按优先级选择默认实现
 * - 管理插件生命周期
 *
 * 设计模式：
 * - 注册表模式（Registry Pattern）
 * - 服务定位器模式（Service Locator）
 * - 策略模式（通过接口名切换实现）
 *
 * 线程安全：使用 ConcurrentHashMap 保证并发安全。
 */
/**
 * 插件发现层级 — 借鉴 Claude Code 三级插件发现
 *
 * ```
 * 发现优先级（高→低）：
 * 1. PROJECT — .everflow/plugins/（项目特定插件）
 * 2. USER    — ~/.everflow/plugins/（用户安装的全局插件）
 * 3. SYSTEM  — 系统级/Marketplace 注册表
 * ```
 *
 * 同名插件按发现层级覆盖：项目级 > 用户级 > 系统级
 */
enum class PluginDiscoveryLevel(val priority: Int, val description: String) {
    SYSTEM(0, "System / Marketplace plugins"),
    USER(100, "User global plugins (~/.everflow/plugins/)"),
    PROJECT(200, "Project plugins (.everflow/plugins/)"),
}

class PluginRegistry(
    private val scanner: PluginScanner = PluginScanner(),
) : AbstractLifecycle() {

    private val logger = LoggerFactory.getLogger(PluginRegistry::class.java)

    /**
     * 接口名 → (实现名 → PluginProvideEntry) 的二级索引
     */
    private val provideIndex = ConcurrentHashMap<String, ConcurrentHashMap<String, PluginProvideEntry>>()

    /**
     * 插件名 → LoadedPlugin
     */
    private val pluginMap = ConcurrentHashMap<String, LoadedPlugin>()

    /**
     * 扫描路径列表
     */
    private val scanPaths = mutableListOf<String>()

    /**
     * 三级发现路径 — 借鉴 Claude Code
     */
    private var projectPluginsPath: String? = null
    private var userPluginsPath: String? = null
    private var systemPluginsPaths: List<String> = emptyList()

    // ========== 生命周期 ==========

    override suspend fun doStart() {
        // 三级发现：按优先级从低到高扫描，高优先级覆盖低优先级同名插件
        val discoveredCount = discoverFromStandardPaths()

        // 额外扫描路径
        if (scanPaths.isNotEmpty()) {
            scan(scanPaths)
        }

        logger.info(
            "PluginRegistry started with {} plugins, {} interfaces (discovered {} from standard paths)",
            pluginMap.size, provideIndex.size, discoveredCount,
        )
    }

    override suspend fun doStop() {
        provideIndex.clear()
        pluginMap.clear()
        logger.info("PluginRegistry stopped")
    }

    // ========== 配置 ==========

    /** 添加扫描路径 */
    fun addScanPath(path: String): PluginRegistry {
        scanPaths.add(path)
        return this
    }

    /** 添加多个扫描路径 */
    fun addScanPaths(paths: List<String>): PluginRegistry {
        scanPaths.addAll(paths)
        return this
    }

    /** 配置三级标准发现路径 */
    fun withStandardPaths(
        projectPlugins: String? = ".everflow/plugins",
        userPlugins: String? = "${System.getProperty("user.home")}/.everflow/plugins",
        systemPlugins: List<String> = emptyList(),
    ): PluginRegistry {
        this.projectPluginsPath = projectPlugins
        this.userPluginsPath = userPlugins
        this.systemPluginsPaths = systemPlugins
        return this
    }

    // ========== 三级发现 ==========

    /**
     * 从标准路径三级发现插件
     *
     * 按 SYSTEM → USER → PROJECT 的顺序扫描，
     * 高优先级的同名插件覆盖低优先级的。
     */
    private fun discoverFromStandardPaths(): Int {
        var count = 0

        // Level 1: System / Marketplace（最低优先级）
        if (systemPluginsPaths.isNotEmpty()) {
            count += scan(systemPluginsPaths)
        }

        // Level 2: User global（中间优先级）
        userPluginsPath?.let { path ->
            val userPath = java.nio.file.Paths.get(path)
            if (userPath.toFile().exists()) {
                count += scan(listOf(path))
                logger.debug("Discovered user plugins from {}", path)
            }
        }

        // Level 3: Project（最高优先级，覆盖同名）
        projectPluginsPath?.let { path ->
            val projectPath = java.nio.file.Paths.get(path)
            if (projectPath.toFile().exists()) {
                count += scan(listOf(path))
                logger.debug("Discovered project plugins from {}", path)
            }
        }

        return count
    }

    // ========== 扫描 & 注册 ==========

    /** 扫描并注册所有插件 */
    fun scan(paths: List<String>): Int {
        val plugins = scanner.scan(paths)
        plugins.forEach { register(it) }
        return plugins.size
    }

    /** 注册单个插件 */
    fun register(plugin: LoadedPlugin) {
        pluginMap[plugin.name] = plugin

        for (provide in plugin.manifest.provides) {
            val entry = PluginProvideEntry(
                plugin = plugin,
                provide = provide,
            )
            provideIndex
                .getOrPut(provide.interfaceName) { ConcurrentHashMap() }[provide.implementation] = entry

            logger.debug(
                "Registered: {}:{} from {} (priority={})",
                provide.interfaceName, provide.implementation,
                plugin.name, provide.priority,
            )
        }
    }

    /** 注销插件 */
    fun unregister(pluginName: String) {
        val plugin = pluginMap.remove(pluginName) ?: return
        for (provide in plugin.manifest.provides) {
            provideIndex[provide.interfaceName]?.remove(provide.implementation)
        }
        logger.info("Unregistered plugin: {}", pluginName)
    }

    // ========== 查询 ==========

    /**
     * 获取指定接口的指定实现
     *
     * @param interfaceName 接口名称（如 "LlmProvider"）
     * @param implementationName 实现名称（如 "anthropic"）
     * @return 插件提供信息，或 null
     */
    fun get(interfaceName: String, implementationName: String): PluginProvideEntry? =
        provideIndex[interfaceName]?.get(implementationName)

    /**
     * 获取指定接口的指定实现（不存在时抛异常）
     */
    fun getRequired(interfaceName: String, implementationName: String): PluginProvideEntry =
        get(interfaceName, implementationName)
            ?: throw PluginNotFoundException(interfaceName, implementationName)

    /**
     * 获取指定接口的默认实现（优先级最高的）
     */
    fun getDefault(interfaceName: String): PluginProvideEntry? =
        provideIndex[interfaceName]?.values?.maxByOrNull { it.provide.priority }

    /**
     * 获取指定接口的所有实现
     */
    fun getAll(interfaceName: String): List<PluginProvideEntry> =
        provideIndex[interfaceName]?.values?.sortedByDescending { it.provide.priority }
            ?: emptyList()

    /**
     * 获取所有已注册的接口名
     */
    fun getRegisteredInterfaces(): Set<String> = provideIndex.keys.toSet()

    /**
     * 获取所有已注册的插件
     */
    fun getAllPlugins(): List<LoadedPlugin> = pluginMap.values.toList()

    /**
     * 检查是否存在指定实现
     */
    fun has(interfaceName: String, implementationName: String): Boolean =
        provideIndex[interfaceName]?.containsKey(implementationName) == true

    /**
     * 检查是否存在指定接口的任意实现
     */
    fun hasInterface(interfaceName: String): Boolean =
        provideIndex[interfaceName]?.isNotEmpty() == true

    /** 已注册插件数量 */
    val pluginCount: Int get() = pluginMap.size

    /** 已注册接口数量 */
    val interfaceCount: Int get() = provideIndex.size
}

/**
 * 插件提供条目
 *
 * 关联插件与其声明的接口实现信息。
 */
data class PluginProvideEntry(
    val plugin: LoadedPlugin,
    val provide: PluginProvide,
) {
    val interfaceName: String get() = provide.interfaceName
    val implementationName: String get() = provide.implementation
    val priority: Int get() = provide.priority
    val configSchemaPath: String? get() = provide.configSchema?.let { "${plugin.basePath}/$it" }
}
