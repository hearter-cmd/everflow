package com.everflow.agent.hook

import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File

class ContextInjectorHookTest : FunSpec({

    test("ContextInjectorHook — 工作目录存在 AGENTS.md 时注入内容到 metadata") {
        val tempDir = createTempDir("ctx-injector-test")
        try {
            val agentsMd = File(tempDir, "AGENTS.md")
            agentsMd.writeText("# Team Agents\n- agent-a: coder\n- agent-b: reviewer")

            val hook = ContextInjectorHook(workingDirectory = tempDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
            )

            val result = hook.execute(context)

            result.shouldBeInstanceOf<HookResult.Modify>()
            val modified = (result as HookResult.Modify).context
            modified.metadata["agents.md"] shouldBe "# Team Agents\n- agent-a: coder\n- agent-b: reviewer"
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("ContextInjectorHook — 祖先目录存在 AGENTS.md 时向上遍历找到并注入") {
        val rootDir = createTempDir("ctx-injector-root")
        try {
            val childDir = File(rootDir, "sub/deep")
            childDir.mkdirs()
            val agentsMd = File(rootDir, "AGENTS.md")
            agentsMd.writeText("root agents content")

            val hook = ContextInjectorHook(workingDirectory = childDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
            )

            val result = hook.execute(context)

            result.shouldBeInstanceOf<HookResult.Modify>()
            val modified = (result as HookResult.Modify).context
            modified.metadata["agents.md"] shouldBe "root agents content"
        } finally {
            rootDir.deleteRecursively()
        }
    }

    test("ContextInjectorHook — AGENTS.md 不存在时返回 Continue") {
        val tempDir = createTempDir("ctx-injector-empty")
        try {
            val hook = ContextInjectorHook(workingDirectory = tempDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
            )

            hook.execute(context) shouldBe HookResult.Continue
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("ContextInjectorHook — 禁用时返回 Continue") {
        val tempDir = createTempDir("ctx-injector-disabled")
        try {
            File(tempDir, "AGENTS.md").writeText("should not be injected")

            val hook = ContextInjectorHook(
                workingDirectory = tempDir.absolutePath,
                enabled = false,
            )
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
            )

            hook.execute(context) shouldBe HookResult.Continue
        } finally {
            tempDir.deleteRecursively()
        }
    }

    test("ContextInjectorHook — 最近的 AGENTS.md 优先（子目录优先于祖先目录）") {
        val rootDir = createTempDir("ctx-injector-priority")
        try {
            val childDir = File(rootDir, "project")
            childDir.mkdirs()
            File(rootDir, "AGENTS.md").writeText("root agents")
            File(childDir, "AGENTS.md").writeText("child agents")

            val hook = ContextInjectorHook(workingDirectory = childDir.absolutePath)
            val context = HookContext(
                trigger = HookTrigger.POST_TOOL_USE,
                agentId = "test-agent",
            )

            val result = hook.execute(context)

            result.shouldBeInstanceOf<HookResult.Modify>()
            val modified = (result as HookResult.Modify).context
            modified.metadata["agents.md"] shouldBe "child agents"
        } finally {
            rootDir.deleteRecursively()
        }
    }

    test("ContextInjectorHook — 工作目录不存在时返回 Continue") {
        val hook = ContextInjectorHook(workingDirectory = "/nonexistent/path/that/does/not/exist")
        val context = HookContext(
            trigger = HookTrigger.POST_TOOL_USE,
            agentId = "test-agent",
        )

        hook.execute(context) shouldBe HookResult.Continue
    }

    test("ContextInjectorHook — 基本属性验证") {
        val hook = ContextInjectorHook(workingDirectory = "/tmp")
        hook.name shouldBe "context-injector"
        hook.trigger shouldBe HookTrigger.POST_TOOL_USE
        hook.priority shouldBe 50
        hook.enabled shouldBe true
    }
})
