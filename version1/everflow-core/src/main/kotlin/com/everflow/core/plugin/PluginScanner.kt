package com.everflow.core.plugin

import com.everflow.core.exception.PluginManifestException
import com.everflow.core.util.JsonUtils
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.streams.toList

/**
 * 插件扫描器
 *
 * 负责从文件系统扫描和解析 manifest.json 文件。
 * 实现了插件发现的核心逻辑。
 *
 * 扫描策略：
 * 1. 遍历指定目录下的所有子目录
 * 2. 在每个子目录中查找 manifest.json
 * 3. 解析并校验 manifest 内容
 * 4. 返回所有合法的 LoadedPlugin 列表
 */
class PluginScanner {

    private val logger = LoggerFactory.getLogger(PluginScanner::class.java)

    /**
     * 扫描指定目录列表，查找所有插件
     *
     * @param paths 要扫描的目录路径列表
     * @return 发现的插件列表
     */
    fun scan(paths: List<String>): List<LoadedPlugin> {
        val plugins = mutableListOf<LoadedPlugin>()

        for (pathStr in paths) {
            val path = Paths.get(pathStr)
            if (!path.exists()) {
                logger.warn("Plugin scan path does not exist: {}", pathStr)
                continue
            }
            if (!path.isDirectory()) {
                logger.warn("Plugin scan path is not a directory: {}", pathStr)
                continue
            }

            val found = scanDirectory(path)
            plugins.addAll(found)
            logger.info("Scanned {} plugins from {}", found.size, pathStr)
        }

        return plugins
    }

    /**
     * 扫描单个目录，查找所有子目录中的 manifest.json
     */
    fun scanDirectory(directory: Path): List<LoadedPlugin> {
        val plugins = mutableListOf<LoadedPlugin>()

        // 检查当前目录是否有 manifest.json
        val directManifest = directory.resolve(PluginManifest.MANIFEST_FILENAME)
        if (directManifest.isRegularFile()) {
            loadManifest(directManifest)?.let { plugins.add(it) }
        }

        // 遍历子目录
        Files.list(directory).use { stream ->
            stream.toList()
                .filter { it.isDirectory() }
                .forEach { subDir ->
                    val manifestFile = subDir.resolve(PluginManifest.MANIFEST_FILENAME)
                    if (manifestFile.isRegularFile()) {
                        loadManifest(manifestFile)?.let { plugins.add(it) }
                    }
                }
        }

        return plugins
    }

    /**
     * 从单个 manifest.json 文件加载插件
     */
    fun loadManifest(manifestPath: Path): LoadedPlugin? = try {
        val content = manifestPath.readText(Charsets.UTF_8)
        val manifest = JsonUtils.lenient.decodeFromString<PluginManifest>(content)
        val basePath = manifestPath.parent.toString()

        logger.debug(
            "Loaded plugin: {} v{} from {} (provides: {})",
            manifest.name, manifest.version, basePath,
            manifest.provides.joinToString { "${it.interfaceName}:${it.implementation}" },
        )

        LoadedPlugin(manifest = manifest, basePath = basePath)
    } catch (e: Exception) {
        logger.error("Failed to load plugin manifest: {}", manifestPath, e)
        throw PluginManifestException(
            message = "Failed to parse manifest: ${e.message}",
            manifestPath = manifestPath.toString(),
            cause = e,
        )
    }

    /**
     * 校验 manifest 的基本合法性
     */
    fun validate(manifest: PluginManifest): List<String> {
        val violations = mutableListOf<String>()

        if (manifest.name.isBlank()) {
            violations.add("Plugin name must not be blank")
        }
        if (manifest.provides.isEmpty()) {
            violations.add("Plugin must provide at least one interface implementation")
        }
        manifest.provides.forEachIndexed { index, provide ->
            if (provide.interfaceName.isBlank()) {
                violations.add("provides[$index].interface must not be blank")
            }
            if (provide.implementation.isBlank()) {
                violations.add("provides[$index].implementation must not be blank")
            }
        }

        return violations
    }
}
