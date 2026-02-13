package com.everflow.core.plugin

import com.everflow.core.exception.PluginNotFoundException
import com.everflow.core.util.JsonUtils
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.test.runTest
import java.nio.file.Files

class PluginRegistryTest : FunSpec({

    lateinit var registry: PluginRegistry

    beforeEach {
        registry = PluginRegistry()
    }

    test("register 应正确注册插件") {
        val plugin = createTestPlugin("test-plugin", "LlmProvider", "anthropic", 10)
        registry.register(plugin)

        registry.pluginCount shouldBe 1
        registry.has("LlmProvider", "anthropic") shouldBe true
    }

    test("get 应按接口名和实现名查找") {
        val plugin = createTestPlugin("test-plugin", "LlmProvider", "anthropic", 10)
        registry.register(plugin)

        val entry = registry.get("LlmProvider", "anthropic")
        entry shouldNotBe null
        entry!!.implementationName shouldBe "anthropic"
        entry.priority shouldBe 10
    }

    test("getRequired 不存在时应抛出 PluginNotFoundException") {
        shouldThrow<PluginNotFoundException> {
            registry.getRequired("LlmProvider", "nonexistent")
        }
    }

    test("getDefault 应返回优先级最高的实现") {
        registry.register(createTestPlugin("plugin-a", "LlmProvider", "openai", 5))
        registry.register(createTestPlugin("plugin-b", "LlmProvider", "anthropic", 10))
        registry.register(createTestPlugin("plugin-c", "LlmProvider", "gemini", 3))

        val default = registry.getDefault("LlmProvider")
        default shouldNotBe null
        default!!.implementationName shouldBe "anthropic"
    }

    test("getAll 应返回按优先级降序排列的所有实现") {
        registry.register(createTestPlugin("plugin-a", "Tool", "read", 5))
        registry.register(createTestPlugin("plugin-b", "Tool", "write", 10))
        registry.register(createTestPlugin("plugin-c", "Tool", "exec", 1))

        val all = registry.getAll("Tool")
        all shouldHaveSize 3
        all[0].implementationName shouldBe "write"
        all[1].implementationName shouldBe "read"
        all[2].implementationName shouldBe "exec"
    }

    test("unregister 应正确移除插件") {
        registry.register(createTestPlugin("test-plugin", "LlmProvider", "anthropic", 10))
        registry.pluginCount shouldBe 1

        registry.unregister("test-plugin")
        registry.pluginCount shouldBe 0
        registry.has("LlmProvider", "anthropic") shouldBe false
    }

    test("getRegisteredInterfaces 应返回所有接口名") {
        registry.register(createTestPlugin("p1", "LlmProvider", "anthropic"))
        registry.register(createTestPlugin("p2", "Tool", "read"))
        registry.register(createTestPlugin("p3", "MemoryStore", "file"))

        val interfaces = registry.getRegisteredInterfaces()
        interfaces shouldBe setOf("LlmProvider", "Tool", "MemoryStore")
    }

    test("一个插件可以提供多个接口实现") {
        val manifest = PluginManifest(
            name = "multi-provider",
            version = "1.0.0",
            provides = listOf(
                PluginProvide("LlmProvider", "openai", 5),
                PluginProvide("EmbeddingProvider", "openai", 10),
            ),
        )
        registry.register(LoadedPlugin(manifest, "/tmp"))

        registry.has("LlmProvider", "openai") shouldBe true
        registry.has("EmbeddingProvider", "openai") shouldBe true
    }

    test("PluginScanner 应扫描目录中的 manifest.json") {
        // 创建临时目录和 manifest.json
        val tempDir = Files.createTempDirectory("plugin-test")
        val pluginDir = tempDir.resolve("test-plugin")
        Files.createDirectory(pluginDir)

        val manifest = PluginManifest(
            name = "test-plugin",
            version = "1.0.0",
            provides = listOf(PluginProvide("LlmProvider", "test", 1)),
        )
        Files.write(
            pluginDir.resolve("manifest.json"),
            JsonUtils.toPrettyJson(manifest).toByteArray(Charsets.UTF_8),
        )

        val scanner = PluginScanner()
        val plugins = scanner.scan(listOf(tempDir.toString()))

        plugins shouldHaveSize 1
        plugins[0].name shouldBe "test-plugin"

        // 清理
        pluginDir.resolve("manifest.json").toFile().delete()
        pluginDir.toFile().delete()
        tempDir.toFile().delete()
    }

    test("PluginScanner 应忽略不存在的路径") {
        val scanner = PluginScanner()
        val plugins = scanner.scan(listOf("/nonexistent/path"))
        plugins shouldHaveSize 0
    }

    test("PluginManifest 校验 — name 不能为空") {
        shouldThrow<IllegalArgumentException> {
            PluginManifest(name = "", version = "1.0.0")
        }
    }

    test("PluginManifest 校验 — name 格式限制") {
        shouldThrow<IllegalArgumentException> {
            PluginManifest(name = "Invalid_Name", version = "1.0.0")
        }
    }

    test("PluginManifest 校验 — version 必须是 semver") {
        shouldThrow<IllegalArgumentException> {
            PluginManifest(name = "test", version = "invalid")
        }
    }

    test("Lifecycle — start 和 stop") {
        runTest {
            registry.addScanPaths(emptyList())
            registry.start()
            registry.isRunning() shouldBe true

            registry.stop()
            registry.isRunning() shouldBe false
        }
    }

    // ========== PluginManifest 增强字段测试 ==========

    test("PluginManifest — category 默认为 OTHER") {
        val manifest = PluginManifest(name = "test-plugin", version = "1.0.0")
        manifest.category shouldBe PluginCategory.OTHER
    }

    test("PluginManifest — 支持 source 和 versionLock 字段") {
        val manifest = PluginManifest(
            name = "code-review",
            version = "1.0.0",
            category = PluginCategory.DEVELOPMENT,
            source = "github:org/repo/plugins/code-review",
            versionLock = "commit:68ba4785",
            autoUpdate = true,
            components = PluginComponents(
                commands = listOf("/code-review"),
                agents = listOf("reviewer"),
                hooks = listOf("PreToolUse"),
                skills = listOf("code-review-standard"),
            ),
        )

        manifest.category shouldBe PluginCategory.DEVELOPMENT
        manifest.source shouldBe "github:org/repo/plugins/code-review"
        manifest.versionLock shouldBe "commit:68ba4785"
        manifest.autoUpdate shouldBe true
        manifest.components.commands shouldBe listOf("/code-review")
        manifest.components.agents shouldBe listOf("reviewer")
    }

    test("PluginManifest — components 默认为空列表") {
        val manifest = PluginManifest(name = "simple", version = "1.0.0")
        manifest.components.commands shouldBe emptyList()
        manifest.components.agents shouldBe emptyList()
        manifest.components.hooks shouldBe emptyList()
        manifest.components.skills shouldBe emptyList()
        manifest.components.tools shouldBe emptyList()
    }

    // ========== PluginDiscoveryLevel 测试 ==========

    test("PluginDiscoveryLevel — PROJECT 优先级最高") {
        PluginDiscoveryLevel.PROJECT.priority shouldBe 200
        PluginDiscoveryLevel.USER.priority shouldBe 100
        PluginDiscoveryLevel.SYSTEM.priority shouldBe 0
    }

    test("withStandardPaths — 应配置三级发现路径") {
        runTest {
            val reg = PluginRegistry()
            reg.withStandardPaths(
                projectPlugins = null,
                userPlugins = null,
                systemPlugins = emptyList(),
            )
            reg.start()
            reg.isRunning() shouldBe true
            reg.stop()
        }
    }
})

// ========== 辅助函数 ==========

private fun createTestPlugin(
    name: String,
    interfaceName: String,
    implementation: String,
    priority: Int = 0,
): LoadedPlugin = LoadedPlugin(
    manifest = PluginManifest(
        name = name,
        version = "1.0.0",
        provides = listOf(PluginProvide(interfaceName, implementation, priority)),
    ),
    basePath = "/tmp/$name",
)
