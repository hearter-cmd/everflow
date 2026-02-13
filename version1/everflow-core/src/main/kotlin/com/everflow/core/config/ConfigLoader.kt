package com.everflow.core.config

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlConfiguration
import com.everflow.core.exception.ConfigException
import com.everflow.core.exception.ConfigValidationException
import com.everflow.core.util.JsonUtils
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.readText

/**
 * 配置加载器
 *
 * 支持多配置源、多格式（YAML/JSON）加载与合并。
 * 配置优先级：环境变量 > 命令行参数 > 配置文件 > 默认值
 *
 * 设计模式：
 * - 构建者模式（Builder）—— 链式注册配置源
 * - 策略模式（Strategy）—— 不同格式的解析策略
 * - 责任链模式（Chain of Responsibility）—— 多源合并
 */
class ConfigLoader {

    private val logger = LoggerFactory.getLogger(ConfigLoader::class.java)
    private val sources = mutableListOf<ConfigSource>()

    companion object {
        /** YAML 解析器（宽松模式） */
        internal val yaml = Yaml(
            configuration = YamlConfiguration(
                strictMode = false,
            ),
        )

        /**
         * 从文件加载 EverflowConfig
         */
        fun loadFromFile(path: String): EverflowConfig {
            val filePath = Paths.get(path)
            require(filePath.exists()) { "Config file not found: $path" }

            val content = filePath.readText(Charsets.UTF_8)
            return when (filePath.extension.lowercase()) {
                "yaml", "yml" -> yaml.decodeFromString(EverflowConfig.serializer(), content)
                "json" -> JsonUtils.lenient.decodeFromString(EverflowConfig.serializer(), content)
                else -> throw ConfigException("Unsupported config format: ${filePath.extension}")
            }
        }

        /**
         * 从字符串加载配置
         */
        fun loadFromYaml(yamlContent: String): EverflowConfig =
            yaml.decodeFromString(EverflowConfig.serializer(), yamlContent)

        fun loadFromJson(jsonContent: String): EverflowConfig =
            JsonUtils.lenient.decodeFromString(EverflowConfig.serializer(), jsonContent)
    }

    /** 注册配置源 */
    fun registerSource(source: ConfigSource): ConfigLoader {
        sources.add(source)
        sources.sortByDescending { it.priority }
        logger.debug("Registered config source: {} (priority={})", source.name, source.priority)
        return this
    }

    /** 加载合并后的通用配置 */
    fun load(): Config {
        val configs = sources.map { source ->
            try {
                source.load()
            } catch (e: Exception) {
                logger.error("Failed to load config source: {}", source.name, e)
                throw ConfigException("Failed to load config source: ${source.name}", e)
            }
        }
        return MergedConfig(configs)
    }

    /** 加载类型化的 EverflowConfig */
    fun loadEverflowConfig(configFilePath: String? = null): EverflowConfig {
        val fileConfig = configFilePath?.let { loadFromFile(it) }
        val envConfig = loadFromEnvironment()
        return mergeConfigs(envConfig, fileConfig ?: EverflowConfig.default())
    }

    /**
     * 从环境变量加载配置覆盖
     *
     * 环境变量命名约定: EVERFLOW_<SECTION>_<KEY>
     * 例: EVERFLOW_LLM_DEFAULT_PROVIDER=anthropic
     */
    private fun loadFromEnvironment(): Map<String, String> {
        val prefix = "EVERFLOW_"
        return System.getenv()
            .filterKeys { it.startsWith(prefix) }
            .mapKeys { (key, _) ->
                key.removePrefix(prefix)
                    .lowercase()
                    .replace("_", ".")
            }
    }

    /**
     * 合并环境变量覆盖到配置
     */
    private fun mergeConfigs(envOverrides: Map<String, String>, base: EverflowConfig): EverflowConfig {
        if (envOverrides.isEmpty()) return base

        val baseJson = JsonUtils.lenient.encodeToJsonElement(EverflowConfig.serializer(), base)
        val overridden = applyOverrides(baseJson.jsonObject, envOverrides)
        return JsonUtils.lenient.decodeFromJsonElement(EverflowConfig.serializer(), overridden)
    }

    /**
     * 递归应用环境变量覆盖
     */
    private fun applyOverrides(obj: JsonObject, overrides: Map<String, String>): JsonObject {
        val mutable = obj.toMutableMap()
        for ((key, value) in overrides) {
            val parts = key.split(".", limit = 2)
            if (parts.size == 1) {
                mutable[parts[0]] = JsonPrimitive(value)
            }
        }
        return JsonObject(mutable)
    }
}

/**
 * 层级化配置加载器 — 借鉴 Claude Code 四级配置体系
 *
 * 自动从标准路径发现和加载四级配置，并按优先级合并。
 * MANAGED 级别的配置**不可被覆盖**，确保企业安全策略强制执行。
 *
 * ```
 * 合并顺序（低→高）：
 * DEFAULT → LOCAL → PROJECT → USER → ENVIRONMENT → MANAGED(不可覆盖)
 * ```
 *
 * 标准路径：
 * - MANAGED:  /etc/everflow/managed-settings.yaml (Linux) / 系统级
 * - USER:     ~/.everflow/config.yaml
 * - PROJECT:  .everflow/config.yaml 或 everflow.yaml
 * - LOCAL:    config.local.yaml / .everflow/config.local.yaml（gitignored）
 *
 * 设计模式：
 * - 模板方法（标准路径发现）
 * - 策略模式（各级加载策略不同）
 * - 责任链（层叠合并）
 */
class HierarchicalConfigLoader(
    private val projectRoot: Path = Paths.get("."),
    private val userHome: Path = Paths.get(System.getProperty("user.home")),
) {
    private val logger = LoggerFactory.getLogger(HierarchicalConfigLoader::class.java)

    /** 强制字段（MANAGED 级别中标记为 enforced 的键，不可被覆盖） */
    private val enforcedKeys = mutableSetOf<String>()

    /**
     * 加载四级合并后的 EverflowConfig
     *
     * 按 MANAGED → USER → PROJECT → LOCAL → ENV 优先级合并。
     * MANAGED 中标记 enforced 的字段不可被覆盖。
     */
    fun load(): EverflowConfig {
        val layers = mutableListOf<Pair<ConfigLevel, EverflowConfig>>()

        // Level 1: LOCAL — config.local.yaml（gitignored）
        loadLocalConfig()?.let {
            layers.add(ConfigLevel.LOCAL to it)
            logger.debug("Loaded LOCAL config from {}", localConfigPaths())
        }

        // Level 2: PROJECT — .everflow/config.yaml 或 everflow.yaml
        loadProjectConfig()?.let {
            layers.add(ConfigLevel.PROJECT to it)
            logger.debug("Loaded PROJECT config")
        }

        // Level 3: USER — ~/.everflow/config.yaml
        loadUserConfig()?.let {
            layers.add(ConfigLevel.USER to it)
            logger.debug("Loaded USER config from ~/.everflow/config.yaml")
        }

        // Level 4: MANAGED — /etc/everflow/managed-settings.yaml
        loadManagedConfig()?.let {
            layers.add(ConfigLevel.MANAGED to it)
            logger.debug("Loaded MANAGED config (enterprise enforced)")
        }

        if (layers.isEmpty()) {
            logger.info("No config files found, using defaults")
            return EverflowConfig.default()
        }

        // 按优先级从低到高排序，逐级合并
        layers.sortBy { it.first.priority }

        var result = EverflowConfig.default()
        for ((level, config) in layers) {
            result = mergeLevel(result, config, level)
        }

        logger.info(
            "Config loaded from {} levels: {}",
            layers.size, layers.map { it.first.name },
        )
        return result
    }

    /**
     * 获取所有已发现的配置文件路径（用于调试）
     */
    fun discoveredPaths(): Map<ConfigLevel, String> {
        val result = mutableMapOf<ConfigLevel, String>()
        localConfigPaths().firstOrNull { Paths.get(it).exists() }?.let {
            result[ConfigLevel.LOCAL] = it
        }
        projectConfigPaths().firstOrNull { Paths.get(it).exists() }?.let {
            result[ConfigLevel.PROJECT] = it
        }
        userConfigPath().takeIf { Paths.get(it).exists() }?.let {
            result[ConfigLevel.USER] = it
        }
        managedConfigPaths().firstOrNull { Paths.get(it).exists() }?.let {
            result[ConfigLevel.MANAGED] = it
        }
        return result
    }

    // ========== 各级加载 ==========

    private fun loadLocalConfig(): EverflowConfig? =
        loadFirstExisting(localConfigPaths())

    private fun loadProjectConfig(): EverflowConfig? =
        loadFirstExisting(projectConfigPaths())

    private fun loadUserConfig(): EverflowConfig? =
        loadFirstExisting(listOf(userConfigPath()))

    private fun loadManagedConfig(): EverflowConfig? =
        loadFirstExisting(managedConfigPaths())

    // ========== 标准路径 ==========

    private fun localConfigPaths(): List<String> = listOf(
        projectRoot.resolve("config.local.yaml").toString(),
        projectRoot.resolve("config.local.yml").toString(),
        projectRoot.resolve(".everflow/config.local.yaml").toString(),
    )

    private fun projectConfigPaths(): List<String> = listOf(
        projectRoot.resolve(".everflow/config.yaml").toString(),
        projectRoot.resolve(".everflow/config.yml").toString(),
        projectRoot.resolve("everflow.yaml").toString(),
        projectRoot.resolve("everflow.yml").toString(),
    )

    private fun userConfigPath(): String =
        userHome.resolve(".everflow/config.yaml").toString()

    private fun managedConfigPaths(): List<String> = listOf(
        "/etc/everflow/managed-settings.yaml",
        "/etc/everflow/managed-settings.json",
    )

    // ========== 合并逻辑 ==========

    /**
     * 合并单个层级的配置
     * MANAGED 层级的字段不可被低优先级覆盖
     */
    private fun mergeLevel(
        base: EverflowConfig,
        overlay: EverflowConfig,
        level: ConfigLevel,
    ): EverflowConfig {
        // 将两者序列化为 JsonObject 并深度合并
        val baseJson = JsonUtils.lenient.encodeToJsonElement(
            EverflowConfig.serializer(), base,
        ).jsonObject
        val overlayJson = JsonUtils.lenient.encodeToJsonElement(
            EverflowConfig.serializer(), overlay,
        ).jsonObject

        val merged = deepMerge(baseJson, overlayJson, level)
        return JsonUtils.lenient.decodeFromJsonElement(EverflowConfig.serializer(), merged)
    }

    /**
     * 深度合并两个 JsonObject
     * 如果 level 是 MANAGED，记录 enforced key
     */
    private fun deepMerge(
        base: JsonObject,
        overlay: JsonObject,
        level: ConfigLevel,
        prefix: String = "",
    ): JsonObject {
        val result = base.toMutableMap()

        for ((key, value) in overlay) {
            val fullKey = if (prefix.isEmpty()) key else "$prefix.$key"

            // MANAGED 级别不可被覆盖检查
            if (!level.overridable) {
                enforcedKeys.add(fullKey)
            }
            if (enforcedKeys.contains(fullKey) && level.overridable) {
                logger.warn("Key '{}' is enforced by MANAGED config, skipping override from {}", fullKey, level)
                continue
            }

            val baseValue = result[key]
            result[key] = if (baseValue is JsonObject && value is JsonObject) {
                deepMerge(baseValue, value, level, fullKey)
            } else {
                value
            }
        }

        return JsonObject(result)
    }

    private fun loadFirstExisting(paths: List<String>): EverflowConfig? {
        for (path in paths) {
            val file = Paths.get(path)
            if (file.exists()) {
                return try {
                    ConfigLoader.loadFromFile(path)
                } catch (e: Exception) {
                    logger.warn("Failed to load config from {}: {}", path, e.message)
                    null
                }
            }
        }
        return null
    }
}

// ========== 内置配置源 ==========

/**
 * 环境变量配置源
 */
class EnvironmentConfigSource(
    private val prefix: String = "EVERFLOW_",
) : ConfigSource {
    override val name: String = "environment"
    override val priority: Int = 300

    override fun load(): Config {
        val env = System.getenv()
            .filterKeys { it.startsWith(prefix) }
            .mapKeys { (key, _) ->
                key.removePrefix(prefix).lowercase().replace("_", ".")
            }
        return MapConfig(env)
    }
}

/**
 * 文件配置源
 */
class FileConfigSource(
    private val filePath: String,
    override val priority: Int = 100,
) : ConfigSource {
    override val name: String = "file:$filePath"

    @Suppress("UNCHECKED_CAST")
    override fun load(): Config {
        val path = Paths.get(filePath)
        if (!path.exists()) return MapConfig(emptyMap())

        val content = path.readText(Charsets.UTF_8)
        val element = when (path.extension.lowercase()) {
            "yaml", "yml" -> {
                val yamlParser = Yaml(configuration = YamlConfiguration(strictMode = false))
                val jsonStr = JsonUtils.lenient.encodeToString(
                    JsonElement.serializer(),
                    yamlParser.decodeFromString(JsonElement.serializer(), content),
                )
                JsonUtils.lenient.parseToJsonElement(jsonStr)
            }
            "json" -> JsonUtils.lenient.parseToJsonElement(content)
            else -> throw ConfigException("Unsupported config format: ${path.extension}")
        }

        return MapConfig(jsonElementToMap(element))
    }

    private fun jsonElementToMap(element: JsonElement): Map<String, Any?> {
        if (element !is JsonObject) return emptyMap()
        return element.entries.associate { (key, value) ->
            key to jsonElementToAny(value)
        }
    }

    private fun jsonElementToAny(element: JsonElement): Any? = when (element) {
        is JsonPrimitive -> {
            when {
                element.isString -> element.content
                element.content == "true" || element.content == "false" -> element.content.toBoolean()
                element.content.toLongOrNull() != null -> element.content.toLong()
                element.content.toDoubleOrNull() != null -> element.content.toDouble()
                else -> element.content
            }
        }
        is JsonObject -> element.entries.associate { (k, v) -> k to jsonElementToAny(v) }
        is kotlinx.serialization.json.JsonArray -> element.map { jsonElementToAny(it) }
        else -> null
    }
}

/**
 * 配置校验结果 — 结构化错误描述
 *
 * 借鉴 Claude Code 的用户友好错误提示设计。
 * 每个校验违规都包含字段路径、错误描述、修复建议和严重级别。
 */
data class ConfigViolation(
    /** 配置字段路径（如 "llm.default_provider"） */
    val field: String,
    /** 错误描述 */
    val message: String,
    /** 修复建议（用户友好提示） */
    val hint: String = "",
    /** 严重级别 */
    val severity: ViolationSeverity = ViolationSeverity.ERROR,
) {
    /** 格式化为用户可读字符串 */
    fun format(): String = buildString {
        val icon = when (severity) {
            ViolationSeverity.ERROR -> "✗"
            ViolationSeverity.WARNING -> "⚠"
        }
        append("$icon [$field] $message")
        if (hint.isNotBlank()) {
            append("\n  → 建议: $hint")
        }
    }
}

enum class ViolationSeverity { ERROR, WARNING }

/**
 * 配置校验器 — 增强版
 *
 * 对 EverflowConfig 进行业务规则校验。
 * 返回结构化的 [ConfigViolation] 列表，包含用户友好的修复建议。
 */
object ConfigValidator {

    /**
     * 校验配置，返回结构化违规列表
     */
    fun validateStructured(config: EverflowConfig): List<ConfigViolation> {
        val violations = mutableListOf<ConfigViolation>()

        // 引擎配置校验
        if (config.engine.name.isBlank()) {
            violations.add(
                ConfigViolation(
                    field = "engine.name",
                    message = "引擎名称不能为空",
                    hint = "在配置文件中设置 engine.name，例如: engine: { name: \"my-everflow\" }",
                ),
            )
        }

        // LLM 配置校验
        if (config.llm.defaultProvider.isNotBlank() && config.llm.providers.isNotEmpty()) {
            if (config.llm.defaultProvider !in config.llm.providers) {
                violations.add(
                    ConfigViolation(
                        field = "llm.default_provider",
                        message = "默认 LLM 提供者 '${config.llm.defaultProvider}' 未在 providers 中定义",
                        hint = "可选的 provider: ${config.llm.providers.keys.joinToString(", ")}。" +
                            "请在 llm.providers 中添加 '${config.llm.defaultProvider}' 的配置，或修改 default_provider。",
                    ),
                )
            }
        }

        // Agent 配置校验
        config.agents.forEach { (name, agent) ->
            if (agent.temperature !in 0.0..2.0) {
                violations.add(
                    ConfigViolation(
                        field = "agents.$name.temperature",
                        message = "temperature 值 ${agent.temperature} 超出有效范围 [0.0, 2.0]",
                        hint = "推荐值：0.0（确定性输出）、0.7（平衡创造性）、1.0（高创造性）",
                    ),
                )
            }
            if (agent.maxTokens < 1) {
                violations.add(
                    ConfigViolation(
                        field = "agents.$name.max_tokens",
                        message = "max_tokens 必须 >= 1，当前值: ${agent.maxTokens}",
                        hint = "常用值：4096（标准）、8192（长输出）、16384（超长输出）",
                    ),
                )
            }
        }

        // Scheduler 校验
        config.scheduler.jobs.forEach { (name, job) ->
            if (job.cron.isBlank()) {
                violations.add(
                    ConfigViolation(
                        field = "scheduler.jobs.$name.cron",
                        message = "cron 表达式不能为空",
                        hint = "示例: \"0 18 * * *\"（每天18点）、\"*/30 * * * *\"（每30分钟）",
                    ),
                )
            }
            if (job.agent == null && job.workflow == null) {
                violations.add(
                    ConfigViolation(
                        field = "scheduler.jobs.$name",
                        message = "定时任务必须指定 agent 或 workflow",
                        hint = "设置 agent 名称或 workflow 名称来执行此定时任务",
                        severity = ViolationSeverity.WARNING,
                    ),
                )
            }
        }

        return violations
    }

    /**
     * 兼容旧版：返回字符串列表
     */
    fun validate(config: EverflowConfig): List<String> =
        validateStructured(config)
            .filter { it.severity == ViolationSeverity.ERROR }
            .map { it.format() }

    /**
     * 校验并抛异常
     */
    fun validateOrThrow(config: EverflowConfig) {
        val violations = validateStructured(config).filter { it.severity == ViolationSeverity.ERROR }
        if (violations.isNotEmpty()) {
            val formatted = violations.joinToString("\n") { it.format() }
            throw ConfigValidationException(
                "配置校验失败 (${violations.size} 个错误):\n$formatted",
                violations.map { it.format() },
            )
        }
    }

    /**
     * 格式化所有校验结果（含警告）为用户可读报告
     */
    fun formatReport(config: EverflowConfig): String {
        val violations = validateStructured(config)
        if (violations.isEmpty()) return "✓ 配置校验通过"

        val errors = violations.filter { it.severity == ViolationSeverity.ERROR }
        val warnings = violations.filter { it.severity == ViolationSeverity.WARNING }

        return buildString {
            if (errors.isNotEmpty()) {
                appendLine("错误 (${errors.size}):")
                errors.forEach { appendLine("  ${it.format()}") }
            }
            if (warnings.isNotEmpty()) {
                appendLine("警告 (${warnings.size}):")
                warnings.forEach { appendLine("  ${it.format()}") }
            }
        }.trim()
    }
}
