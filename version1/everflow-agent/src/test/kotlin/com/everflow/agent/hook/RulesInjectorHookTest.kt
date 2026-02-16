package com.everflow.agent.hook

import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import com.everflow.core.model.Metadata
import com.everflow.core.model.ToolCall
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File

class RulesInjectorHookTest : FunSpec({

    test("RulesInjectorHook — 基本属性验证") {
        val hook = RulesInjectorHook(rulesDirectory = "/tmp/rules")
        hook.name shouldBe "rules-injector"
        hook.trigger shouldBe HookTrigger.POST_TOOL_USE
        hook.priority shouldBe 40
        hook.enabled shouldBe true
    }

    test("RulesInjectorHook — 匹配规则文件时注入内容到 metadata") {
        val tempDir = createTempDir("rules-injector-test")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "kotlin-style.md").writeText(
                "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style\nUse val over var."
            )

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
            )

            val result = hook.execute(context)

            result.shouldBeInstanceOf<HookResult.Modify>()
            val modified = (result as HookResult.Modify).context
            val rules = modified.metadata["rules"]!!
            rules shouldBe "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style\nUse val over var."
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — 无匹配规则文件时返回 Continue") {
        val tempDir = createTempDir("rules-injector-nomatch")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "java-style.md").writeText(
                "---\nglobs: [\"*.java\"]\n---\n# Java Style"
            )

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
            )

            hook.execute(context) shouldBe HookResult.Continue
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — 规则目录不存在时返回 Continue") {
        val hook = RulesInjectorHook(rulesDirectory = "/nonexistent/rules/dir")
        val context = HookContext(
            trigger = HookTrigger.POST_TOOL_USE,
            agentId = "test-agent",
            metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("RulesInjectorHook — 无文件路径时返回 Continue") {
        val tempDir = createTempDir("rules-injector-nopath")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "kotlin-style.md").writeText(
                "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style"
            )

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
            )

            hook.execute(context) shouldBe HookResult.Continue
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — 从 toolCall argumentsJson 提取文件路径") {
        val tempDir = createTempDir("rules-injector-toolcall")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "kotlin-style.md").writeText(
                "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style\nUse val."
            )

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                toolCall = ToolCall(
                    id = "call-1",
                    name = "read_file",
                    argumentsJson = """{"path": "src/Main.kt"}""",
                ),
            )

            val result = hook.execute(context)

            result.shouldBeInstanceOf<HookResult.Modify>()
            val modified = (result as HookResult.Modify).context
            modified.metadata["rules"] shouldBe "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style\nUse val."
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — 多个规则文件匹配时合并内容") {
        val tempDir = createTempDir("rules-injector-multi")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "kotlin-style.md").writeText(
                "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style"
            )
            File(rulesDir, "src-rules.md").writeText(
                "---\nglobs: [\"src/**\"]\n---\n# Src Rules"
            )
            File(rulesDir, "java-only.md").writeText(
                "---\nglobs: [\"*.java\"]\n---\n# Java Only"
            )

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
            )

            val result = hook.execute(context)

            result.shouldBeInstanceOf<HookResult.Modify>()
            val modified = (result as HookResult.Modify).context
            val rules = modified.metadata["rules"]!!
            rules.contains("# Kotlin Style") shouldBe true
            rules.contains("# Src Rules") shouldBe true
            rules.contains("# Java Only") shouldBe false
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — 禁用时返回 Continue") {
        val tempDir = createTempDir("rules-injector-disabled")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "kotlin-style.md").writeText(
                "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style"
            )

            val hook = RulesInjectorHook(
                rulesDirectory = rulesDir.absolutePath,
                enabled = false,
            )
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
            )

            hook.execute(context) shouldBe HookResult.Continue
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — 规则文件无 frontmatter 时不匹配") {
        val tempDir = createTempDir("rules-injector-nofm")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "no-frontmatter.md").writeText("# Just content, no globs")

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
            )

            hook.execute(context) shouldBe HookResult.Continue
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("RulesInjectorHook — extractGlobs 解析 frontmatter 中的 globs") {
        val hook = RulesInjectorHook(rulesDirectory = "/tmp")

        val content = "---\nglobs: [\"*.kt\", \"*.kts\"]\n---\n# Content"
        hook.extractGlobs(content) shouldBe listOf("*.kt", "*.kts")
    }

    test("RulesInjectorHook — extractGlobs 单引号也能解析") {
        val hook = RulesInjectorHook(rulesDirectory = "/tmp")

        val content = "---\nglobs: ['*.kt', '*.kts']\n---\n# Content"
        hook.extractGlobs(content) shouldBe listOf("*.kt", "*.kts")
    }

    test("RulesInjectorHook — extractGlobs 无 frontmatter 返回空列表") {
        val hook = RulesInjectorHook(rulesDirectory = "/tmp")

        hook.extractGlobs("# Just content") shouldBe emptyList()
    }

    test("RulesInjectorHook — extractPathFromJson 支持多种参数名") {
        val hook = RulesInjectorHook(rulesDirectory = "/tmp")

        hook.extractPathFromJson("""{"path": "src/Main.kt"}""") shouldBe "src/Main.kt"
        hook.extractPathFromJson("""{"filePath": "src/Main.kt"}""") shouldBe "src/Main.kt"
        hook.extractPathFromJson("""{"file": "src/Main.kt"}""") shouldBe "src/Main.kt"
        hook.extractPathFromJson("""{"file_path": "src/Main.kt"}""") shouldBe "src/Main.kt"
        hook.extractPathFromJson("""{"other": "value"}""") shouldBe null
    }

    test("RulesInjectorHook — metadata 中的 filePath 优先于 toolCall") {
        val tempDir = createTempDir("rules-injector-priority")
        try {
            val rulesDir = File(tempDir, "rules")
            rulesDir.mkdirs()
            File(rulesDir, "kotlin-style.md").writeText(
                "---\nglobs: [\"*.kt\"]\n---\n# Kotlin Style"
            )

            val hook = RulesInjectorHook(rulesDirectory = rulesDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
                metadata = Metadata.EMPTY.with("filePath" to "src/Main.kt"),
                toolCall = ToolCall(
                    id = "call-1",
                    name = "read_file",
                    argumentsJson = """{"path": "src/Main.java"}""",
                ),
            )

            val result = hook.execute(context)

            // Should match *.kt from metadata, not *.java from toolCall
            result.shouldBeInstanceOf<HookResult.Modify>()
        } finally {
            tempDir.deleteRecursively()
        }
    }
})
