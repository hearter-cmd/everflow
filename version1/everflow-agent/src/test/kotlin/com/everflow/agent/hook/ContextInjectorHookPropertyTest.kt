package com.everflow.agent.hook

import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll
import java.io.File

/**
 * ContextInjectorHook 属性测试
 *
 * **Validates: Requirements 17.1, 17.2**
 */
@OptIn(io.kotest.common.ExperimentalKotest::class)
class ContextInjectorHookPropertyTest : FunSpec({

    // ===== Arb generators =====

    /** 生成安全的 AGENTS.md 内容 */
    val agentsMdContentArb: Arb<String> = Arb.string(1..200, Codepoint.alphanumeric())
        .filter { it.isNotBlank() }

    /** 生成 0..3 层子目录深度 */
    val depthArb: Arb<Int> = Arb.int(0..3)

    /** 生成安全的目录名 */
    val dirNameArb: Arb<String> = Arb.string(3..10, Codepoint.az())
        .filter { it.isNotBlank() }

    // ===================================================================
    // Feature: everflow-phase2-advanced, Property 21: ContextInjectorHook 注入条件
    // **Validates: Requirements 17.1, 17.2**
    // ===================================================================

    test("Property 21: ContextInjectorHook 注入条件 — 目录或祖先目录存在 AGENTS.md 时返回 Modify 且内容正确") {
        checkAll(PropTestConfig(iterations = 100), agentsMdContentArb, depthArb, Arb.list(dirNameArb, 1..4)) { content, agentsMdDepth, dirNames ->
            val rootDir = kotlin.io.path.createTempDirectory("ctx-prop-test").toFile()
            try {
                // 构建子目录链: root/a/b/c/...
                val subdirs = dirNames.take(dirNames.size.coerceAtMost(4))
                var currentDir = rootDir
                val allDirs = mutableListOf(rootDir)
                for (name in subdirs) {
                    currentDir = File(currentDir, name)
                    currentDir.mkdirs()
                    allDirs.add(currentDir)
                }

                // 在某个层级放置 AGENTS.md (agentsMdDepth 限制在有效范围内)
                val placementIndex = agentsMdDepth.coerceIn(0, allDirs.size - 1)
                val agentsMdFile = File(allDirs[placementIndex], "AGENTS.md")
                agentsMdFile.writeText(content)

                // 工作目录设为最深的子目录
                val workingDir = allDirs.last()
                val hook = ContextInjectorHook(workingDirectory = workingDir.absolutePath)
                val context = HookContext(trigger = HookTrigger.POST_TOOL_USE, agentId = "test-agent")

                val result = hook.execute(context)

                // 工作目录或其祖先存在 AGENTS.md → 必须返回 Modify
                result.shouldBeInstanceOf<HookResult.Modify>()
                val modified = (result as HookResult.Modify).context
                modified.metadata["agents.md"] shouldBe content
            } finally {
                rootDir.deleteRecursively()
            }
        }
    }

    test("Property 21: ContextInjectorHook 注入条件 — 目录及祖先目录均无 AGENTS.md 时返回 Continue") {
        checkAll(PropTestConfig(iterations = 100), Arb.list(dirNameArb, 1..4)) { dirNames ->
            val rootDir = kotlin.io.path.createTempDirectory("ctx-prop-noagents").toFile()
            try {
                // 构建子目录链，不放置任何 AGENTS.md
                var currentDir = rootDir
                for (name in dirNames) {
                    currentDir = File(currentDir, name)
                    currentDir.mkdirs()
                }

                val hook = ContextInjectorHook(workingDirectory = currentDir.absolutePath)
                val context = HookContext(trigger = HookTrigger.POST_TOOL_USE, agentId = "test-agent")

                val result = hook.execute(context)

                // 无 AGENTS.md → 必须返回 Continue
                result shouldBe HookResult.Continue
            } finally {
                rootDir.deleteRecursively()
            }
        }
    }
})
