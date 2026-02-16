package com.everflow.agent.spec

import com.everflow.llm.model.ThinkingConfig
import com.everflow.tools.model.ToolPolicy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.result.shouldBeFailure
import io.kotest.matchers.result.shouldBeSuccess
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.io.File

class AgentSpecLoaderTest : FunSpec({

    val loader = AgentSpecLoader()
    val printer = AgentSpecPrinter()

    // ===== AgentSpecLoader YAML 解析 (Req 14.1) =====

    test("loadFromYaml — 解析最小有效 YAML") {
        val yaml = """
            name: test-agent
            displayName: Test Agent
            role: EXECUTOR
            model: gpt-4
            systemPrompt: You are a test agent.
        """.trimIndent()

        val result = loader.loadFromYaml(yaml)
        result.shouldBeSuccess()
        val spec = result.getOrThrow()
        spec.name shouldBe "test-agent"
        spec.displayName shouldBe "Test Agent"
        spec.role shouldBe AgentRole.EXECUTOR
        spec.model shouldBe "gpt-4"
        spec.systemPrompt shouldBe "You are a test agent."
        spec.temperature shouldBe 0.1
        spec.maxTokens shouldBe 4096
        spec.thinking shouldBe null
        spec.toolPolicy shouldBe ToolPolicy()
        spec.timeout shouldBe 0L
        spec.delegateTargets shouldBe emptySet()
    }

    test("loadFromYaml — 解析完整 YAML（含所有字段）") {
        val yaml = """
            name: full-agent
            displayName: Full Agent
            role: COORDINATOR
            model: claude-sonnet-4-20250514
            temperature: 0.7
            maxTokens: 8192
            thinking:
              enabled: true
              budgetTokens: 1000
            systemPrompt: You are a coordinator.
            toolPolicy:
              allowedTools:
                - read_file
                - write_file
              deniedTools:
                - delete_file
            timeout: 60000
            delegateTargets:
              - worker-1
              - worker-2
        """.trimIndent()

        val result = loader.loadFromYaml(yaml)
        result.shouldBeSuccess()
        val spec = result.getOrThrow()
        spec.name shouldBe "full-agent"
        spec.role shouldBe AgentRole.COORDINATOR
        spec.temperature shouldBe 0.7
        spec.maxTokens shouldBe 8192
        spec.thinking shouldBe ThinkingConfig(enabled = true, budgetTokens = 1000)
        spec.toolPolicy.allowedTools shouldBe setOf("read_file", "write_file")
        spec.toolPolicy.deniedTools shouldBe setOf("delete_file")
        spec.timeout shouldBe 60000L
        spec.delegateTargets shouldBe setOf("worker-1", "worker-2")
    }

    // ===== AgentSpecLoader JSON 解析 (Req 14.2) =====

    test("loadFromJson — 解析最小有效 JSON") {
        val json = """
            {
              "name": "json-agent",
              "displayName": "JSON Agent",
              "role": "SPECIALIST",
              "model": "gpt-4",
              "systemPrompt": "You are a specialist."
            }
        """.trimIndent()

        val result = loader.loadFromJson(json)
        result.shouldBeSuccess()
        val spec = result.getOrThrow()
        spec.name shouldBe "json-agent"
        spec.role shouldBe AgentRole.SPECIALIST
        spec.model shouldBe "gpt-4"
    }

    test("loadFromJson — 解析完整 JSON") {
        val json = """
            {
              "name": "full-json",
              "displayName": "Full JSON",
              "role": "ADVISOR",
              "model": "claude-sonnet-4-20250514",
              "temperature": 0.5,
              "maxTokens": 2048,
              "thinking": { "enabled": false },
              "systemPrompt": "You are an advisor.",
              "toolPolicy": {
                "allowedTools": ["tool1"],
                "deniedTools": []
              },
              "timeout": 30000,
              "delegateTargets": ["target-1"]
            }
        """.trimIndent()

        val result = loader.loadFromJson(json)
        result.shouldBeSuccess()
        val spec = result.getOrThrow()
        spec.name shouldBe "full-json"
        spec.role shouldBe AgentRole.ADVISOR
        spec.temperature shouldBe 0.5
        spec.maxTokens shouldBe 2048
        spec.timeout shouldBe 30000L
        spec.delegateTargets shouldBe setOf("target-1")
    }

    // ===== AgentSpecLoader 错误处理 (Req 14.3) =====

    test("loadFromYaml — 无效 YAML 返回失败结果") {
        val invalidYaml = "{{{{not valid yaml"
        val result = loader.loadFromYaml(invalidYaml)
        result.shouldBeFailure()
        result.exceptionOrNull()!!.message shouldContain "YAML 解析失败"
    }

    test("loadFromYaml — 缺少必填字段返回失败结果") {
        val yaml = """
            name: incomplete
            displayName: Incomplete
        """.trimIndent()
        val result = loader.loadFromYaml(yaml)
        result.shouldBeFailure()
    }

    test("loadFromJson — 无效 JSON 返回失败结果") {
        val invalidJson = "not json at all"
        val result = loader.loadFromJson(invalidJson)
        result.shouldBeFailure()
        result.exceptionOrNull()!!.message shouldContain "JSON 解析失败"
    }

    test("loadFromJson — 缺少必填字段返回失败结果") {
        val json = """{"name": "incomplete"}"""
        val result = loader.loadFromJson(json)
        result.shouldBeFailure()
    }

    test("loadFromYaml — AgentSpec 校验失败返回失败结果（空白 name）") {
        val yaml = """
            name: "   "
            displayName: X
            role: EXECUTOR
            model: gpt-4
            systemPrompt: prompt
        """.trimIndent()
        val result = loader.loadFromYaml(yaml)
        result.shouldBeFailure()
    }

    // ===== AgentSpecLoader 文件加载 =====

    test("loadFromFile — 加载 YAML 文件") {
        val tempFile = File.createTempFile("agent", ".yaml")
        try {
            tempFile.writeText("""
                name: file-agent
                displayName: File Agent
                role: EXECUTOR
                model: gpt-4
                systemPrompt: prompt
            """.trimIndent())
            val result = loader.loadFromFile(tempFile.absolutePath)
            result.shouldBeSuccess()
            result.getOrThrow().name shouldBe "file-agent"
        } finally {
            tempFile.delete()
        }
    }

    test("loadFromFile — 加载 JSON 文件") {
        val tempFile = File.createTempFile("agent", ".json")
        try {
            tempFile.writeText("""
                {
                  "name": "json-file-agent",
                  "displayName": "JSON File Agent",
                  "role": "SPECIALIST",
                  "model": "gpt-4",
                  "systemPrompt": "prompt"
                }
            """.trimIndent())
            val result = loader.loadFromFile(tempFile.absolutePath)
            result.shouldBeSuccess()
            result.getOrThrow().name shouldBe "json-file-agent"
        } finally {
            tempFile.delete()
        }
    }

    test("loadFromFile — 文件不存在返回失败结果") {
        val result = loader.loadFromFile("/nonexistent/path/agent.yaml")
        result.shouldBeFailure()
        result.exceptionOrNull()!!.message shouldContain "文件不存在"
    }

    test("loadFromFile — 不支持的扩展名返回失败结果") {
        val tempFile = File.createTempFile("agent", ".xml")
        try {
            tempFile.writeText("<agent/>")
            val result = loader.loadFromFile(tempFile.absolutePath)
            result.shouldBeFailure()
            result.exceptionOrNull()!!.message shouldContain "不支持的文件格式"
        } finally {
            tempFile.delete()
        }
    }

    // ===== AgentSpecPrinter YAML 输出 (Req 14.4) =====

    test("printToYaml — 输出有效 YAML") {
        val spec = AgentSpec(
            name = "print-agent",
            displayName = "Print Agent",
            role = AgentRole.EXECUTOR,
            model = "gpt-4",
            systemPrompt = "You are a test agent.",
        )
        val yaml = printer.printToYaml(spec)
        // 验证输出的 YAML 可以被重新解析
        val reloaded = loader.loadFromYaml(yaml)
        reloaded.shouldBeSuccess()
        reloaded.getOrThrow().name shouldBe "print-agent"
    }

    test("printToYaml — 完整字段输出") {
        val spec = AgentSpec(
            name = "full-print",
            displayName = "Full Print",
            role = AgentRole.COORDINATOR,
            model = "claude-sonnet-4-20250514",
            temperature = 0.8,
            maxTokens = 2048,
            thinking = ThinkingConfig(enabled = true, budgetTokens = 500),
            systemPrompt = "coordinator prompt",
            toolPolicy = ToolPolicy(
                allowedTools = setOf("tool1", "tool2"),
                deniedTools = setOf("tool3"),
            ),
            timeout = 120000L,
            delegateTargets = setOf("worker-a"),
        )
        val yaml = printer.printToYaml(spec)
        val reloaded = loader.loadFromYaml(yaml)
        reloaded.shouldBeSuccess()
        val result = reloaded.getOrThrow()
        result.name shouldBe "full-print"
        result.temperature shouldBe 0.8
        result.thinking shouldBe ThinkingConfig(enabled = true, budgetTokens = 500)
        result.toolPolicy.allowedTools shouldBe setOf("tool1", "tool2")
        result.delegateTargets shouldBe setOf("worker-a")
    }

    // ===== 往返一致性 (Req 14.5) =====

    test("YAML 往返一致性 — 最小 AgentSpec") {
        val original = AgentSpec(
            name = "roundtrip",
            displayName = "Roundtrip",
            role = AgentRole.SPECIALIST,
            model = "gpt-4",
            systemPrompt = "test prompt",
        )
        val yaml = printer.printToYaml(original)
        val roundtripped = loader.loadFromYaml(yaml).getOrThrow()
        roundtripped shouldBe original
    }

    test("YAML 往返一致性 — 完整 AgentSpec") {
        val original = AgentSpec(
            name = "full-roundtrip",
            displayName = "Full Roundtrip",
            role = AgentRole.COORDINATOR,
            model = "claude-sonnet-4-20250514",
            temperature = 1.5,
            maxTokens = 16384,
            thinking = ThinkingConfig(enabled = true, budgetTokens = 2000),
            systemPrompt = "You are a coordinator agent with full config.",
            toolPolicy = ToolPolicy(
                allowedTools = setOf("read", "write"),
                deniedTools = setOf("delete"),
            ),
            timeout = 300000L,
            delegateTargets = setOf("sub-1", "sub-2", "sub-3"),
        )
        val yaml = printer.printToYaml(original)
        val roundtripped = loader.loadFromYaml(yaml).getOrThrow()
        roundtripped shouldBe original
    }
})
