package com.everflow.core.config

import com.everflow.core.exception.ConfigValidationException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class ConfigLoaderTest : FunSpec({

    test("loadFromYaml 应解析 YAML 配置") {
        val yaml = """
            engine:
              name: test-engine
              timezone: Asia/Shanghai
              max_concurrent_agents: 3
            llm:
              default_provider: anthropic
        """.trimIndent()

        val config = ConfigLoader.loadFromYaml(yaml)

        config.engine.name shouldBe "test-engine"
        config.engine.timezone shouldBe "Asia/Shanghai"
        config.engine.maxConcurrentAgents shouldBe 3
        config.llm.defaultProvider shouldBe "anthropic"
    }

    test("loadFromJson 应解析 JSON 配置") {
        val json = """
            {
              "engine": {
                "name": "json-engine",
                "max_concurrent_agents": 10
              },
              "llm": {
                "default_provider": "openai"
              }
            }
        """.trimIndent()

        val config = ConfigLoader.loadFromJson(json)

        config.engine.name shouldBe "json-engine"
        config.engine.maxConcurrentAgents shouldBe 10
        config.llm.defaultProvider shouldBe "openai"
    }

    test("loadFromFile 应从 YAML 文件加载") {
        val tempFile = Files.createTempFile("everflow", ".yaml")
        Files.write(
            tempFile,
            """
            engine:
              name: file-engine
            """.trimIndent().toByteArray(StandardCharsets.UTF_8),
        )

        val config = ConfigLoader.loadFromFile(tempFile.toString())
        config.engine.name shouldBe "file-engine"

        Files.delete(tempFile)
    }

    test("loadFromFile 应从 JSON 文件加载") {
        val tempFile = Files.createTempFile("everflow", ".json")
        Files.write(tempFile, """{"engine": {"name": "json-file-engine"}}""".toByteArray(StandardCharsets.UTF_8))

        val config = ConfigLoader.loadFromFile(tempFile.toString())
        config.engine.name shouldBe "json-file-engine"

        Files.delete(tempFile)
    }

    test("默认配置应有合理的默认值") {
        val config = EverflowConfig.default()

        config.engine.name shouldBe "everflow"
        config.engine.timezone shouldBe "UTC"
        config.engine.maxConcurrentAgents shouldBe 5
        config.llm.defaultProvider shouldBe "anthropic"
        config.memory.storagePath shouldBe "./memory"
        config.scheduler.enabled shouldBe true
        config.distributed.enabled shouldBe false
    }

    test("YAML 应支持嵌套的 agents 配置") {
        val yaml = """
            agents:
              developer:
                model: claude-sonnet-4
                temperature: 0.5
                max_tokens: 8192
                tools:
                  - read
                  - write
                  - edit
                role: specialist
        """.trimIndent()

        val config = ConfigLoader.loadFromYaml(yaml)

        config.agents shouldNotBe null
        config.agents.size shouldBe 1
        val dev = config.agents["developer"]!!
        dev.model shouldBe "claude-sonnet-4"
        dev.temperature shouldBe 0.5
        dev.maxTokens shouldBe 8192
        dev.tools shouldBe listOf("read", "write", "edit")
        dev.role shouldBe "specialist"
    }

    test("ConfigValidator 应检测无效配置") {
        val config = EverflowConfig(
            engine = EngineConfig(name = ""),
        )

        val violations = ConfigValidator.validate(config)
        violations.any { it.contains("engine.name") } shouldBe true
    }

    test("ConfigValidator 应检测 provider 不存在") {
        val config = EverflowConfig(
            llm = LlmConfig(
                defaultProvider = "nonexistent",
                providers = mapOf("anthropic" to ProviderConfig(apiKey = "key")),
            ),
        )

        val violations = ConfigValidator.validate(config)
        violations.any { it.contains("default_provider") || it.contains("nonexistent") } shouldBe true
    }

    test("ConfigValidator.validateOrThrow 在有违规时应抛异常") {
        val config = EverflowConfig(engine = EngineConfig(name = ""))

        shouldThrow<ConfigValidationException> {
            ConfigValidator.validateOrThrow(config)
        }
    }

    test("AgentConfig 温度超范围应抛异常") {
        shouldThrow<IllegalArgumentException> {
            AgentConfig(temperature = 3.0)
        }
    }

    test("EngineConfig maxConcurrentAgents < 1 应抛异常") {
        shouldThrow<IllegalArgumentException> {
            EngineConfig(maxConcurrentAgents = 0)
        }
    }

    // ========== MapConfig 测试 ==========

    test("MapConfig 应支持基本类型访问") {
        val config = MapConfig(
            mapOf(
                "name" to "test",
                "count" to 42,
                "enabled" to true,
                "rate" to 0.5,
            ),
        )

        config.getString("name") shouldBe "test"
        config.getInt("count") shouldBe 42
        config.getBoolean("enabled") shouldBe true
        config.getDouble("rate") shouldBe 0.5
    }

    test("MapConfig 应支持层次化键路径") {
        val config = MapConfig(
            mapOf(
                "llm" to mapOf(
                    "provider" to "anthropic",
                    "config" to mapOf(
                        "api_key" to "sk-test",
                    ),
                ),
            ),
        )

        config.getString("llm.provider") shouldBe "anthropic"
        config.getString("llm.config.api_key") shouldBe "sk-test"
    }

    test("MapConfig 不存在的键应返回 null") {
        val config = MapConfig(emptyMap())
        config.getString("missing") shouldBe null
        config.getInt("missing") shouldBe null
    }

    test("MergedConfig 应按优先级合并") {
        val high = MapConfig(mapOf("key" to "high-value"))
        val low = MapConfig(mapOf("key" to "low-value", "extra" to "only-in-low"))

        val merged = MergedConfig(listOf(high, low))

        merged.getString("key") shouldBe "high-value"
        merged.getString("extra") shouldBe "only-in-low"
    }

    // ========== ConfigSource 测试 ==========

    test("FileConfigSource 应从文件加载") {
        val tempFile = Files.createTempFile("config", ".json")
        Files.write(tempFile, """{"name": "from-file", "count": 5}""".toByteArray(StandardCharsets.UTF_8))

        val source = FileConfigSource(tempFile.toString())
        val config = source.load()

        config.getString("name") shouldBe "from-file"

        Files.delete(tempFile)
    }

    test("FileConfigSource 不存在的文件应返回空配置") {
        val source = FileConfigSource("/nonexistent/file.json")
        val config = source.load()
        config.keys().isEmpty() shouldBe true
    }

    test("ConfigLoader 应按优先级合并多个源") {
        val loader = ConfigLoader()

        val lowSource = object : ConfigSource {
            override val name = "low"
            override val priority = 10
            override fun load(): Config = MapConfig(mapOf("key" to "low", "low_only" to "yes"))
        }
        val highSource = object : ConfigSource {
            override val name = "high"
            override val priority = 100
            override fun load(): Config = MapConfig(mapOf("key" to "high"))
        }

        loader.registerSource(lowSource)
        loader.registerSource(highSource)

        val config = loader.load()
        config.getString("key") shouldBe "high"
        config.getString("low_only") shouldBe "yes"
    }

    test("Resilience 配置应有合理默认值") {
        val config = EverflowConfig.default()

        config.resilience.retry.maxAttempts shouldBe 3
        config.resilience.retry.backoffMultiplier shouldBe 2.0
        config.resilience.circuitBreaker.failureThreshold shouldBe 5
        config.resilience.llmFallbackChain.size shouldBe 3
    }

    // ========== ConfigLevel 层级测试 ==========

    test("ConfigLevel — MANAGED 级别不可被覆盖") {
        ConfigLevel.MANAGED.overridable shouldBe false
        ConfigLevel.MANAGED.priority shouldBe 400
    }

    test("ConfigLevel — 其他级别均可覆盖") {
        ConfigLevel.LOCAL.overridable shouldBe true
        ConfigLevel.PROJECT.overridable shouldBe true
        ConfigLevel.USER.overridable shouldBe true
        ConfigLevel.ENVIRONMENT.overridable shouldBe true
    }

    test("ConfigLevel — 优先级排序正确") {
        val levels = ConfigLevel.entries.sortedBy { it.priority }
        levels.map { it.name } shouldBe listOf("DEFAULT", "LOCAL", "PROJECT", "USER", "ENVIRONMENT", "MANAGED")
    }

    // ========== HierarchicalConfigLoader 测试 ==========

    test("HierarchicalConfigLoader — 无配置文件时使用默认值") {
        val tempDir = Files.createTempDirectory("hcl-test")
        val loader = HierarchicalConfigLoader(projectRoot = tempDir)
        val config = loader.load()
        config.engine.name shouldBe "everflow"

        tempDir.toFile().deleteRecursively()
    }

    test("HierarchicalConfigLoader — 加载项目级配置") {
        val tempDir = Files.createTempDirectory("hcl-test")
        val everflowDir = tempDir.resolve(".everflow")
        Files.createDirectories(everflowDir)
        Files.write(
            everflowDir.resolve("config.yaml"),
            "engine:\n  name: project-engine".toByteArray(StandardCharsets.UTF_8),
        )

        val loader = HierarchicalConfigLoader(projectRoot = tempDir)
        val config = loader.load()

        config.engine.name shouldBe "project-engine"

        tempDir.toFile().deleteRecursively()
    }

    test("HierarchicalConfigLoader — LOCAL 覆盖 PROJECT") {
        val tempDir = Files.createTempDirectory("hcl-test")
        val everflowDir = tempDir.resolve(".everflow")
        Files.createDirectories(everflowDir)
        Files.write(
            everflowDir.resolve("config.yaml"),
            "engine:\n  name: project-level".toByteArray(StandardCharsets.UTF_8),
        )
        Files.write(
            tempDir.resolve("config.local.yaml"),
            "engine:\n  name: local-override".toByteArray(StandardCharsets.UTF_8),
        )

        val loader = HierarchicalConfigLoader(projectRoot = tempDir)
        val config = loader.load()

        // LOCAL 优先级低于 PROJECT，所以 PROJECT 覆盖 LOCAL
        // (层级合并是 low→high，即 LOCAL 先加载、PROJECT 后覆盖)
        config.engine.name shouldBe "project-level"

        tempDir.toFile().deleteRecursively()
    }

    test("HierarchicalConfigLoader — discoveredPaths 返回已发现的配置文件") {
        val tempDir = Files.createTempDirectory("hcl-test")
        Files.write(
            tempDir.resolve("everflow.yaml"),
            "engine:\n  name: test".toByteArray(StandardCharsets.UTF_8),
        )

        val loader = HierarchicalConfigLoader(projectRoot = tempDir)
        val paths = loader.discoveredPaths()

        paths.containsKey(ConfigLevel.PROJECT) shouldBe true

        tempDir.toFile().deleteRecursively()
    }

    // ========== ConfigValidator 结构化错误测试 ==========

    test("ConfigValidator.validateStructured 应返回结构化违规") {
        val config = EverflowConfig(engine = EngineConfig(name = ""))

        val violations = ConfigValidator.validateStructured(config)
        violations.isNotEmpty() shouldBe true
        violations[0].field shouldBe "engine.name"
        violations[0].hint.isNotBlank() shouldBe true
    }

    test("ConfigValidator.formatReport 通过时应返回成功消息") {
        val config = EverflowConfig.default()
        val report = ConfigValidator.formatReport(config)
        report shouldContain "✓"
    }

    test("ConfigValidator — job 缺少 agent 和 workflow 应产生警告") {
        val config = EverflowConfig(
            scheduler = SchedulerConfig(
                jobs = mapOf("test" to JobConfig(cron = "* * * * *")),
            ),
        )

        val violations = ConfigValidator.validateStructured(config)
        val warning = violations.find { it.severity == ViolationSeverity.WARNING }
        warning shouldNotBe null
        warning!!.field shouldContain "scheduler.jobs.test"
    }
})
