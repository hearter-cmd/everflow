package com.everflow.tools.registry

import com.everflow.tools.api.Tool
import com.everflow.tools.model.*
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

class DefaultToolRegistryTest : FunSpec({

    fun stubTool(name: String, category: ToolCategory = ToolCategory.OTHER): Tool = object : Tool {
        override val name = name
        override val description = "stub"
        override val category = category
        override val parameters = ToolParameters()
        override suspend fun execute(arguments: Map<String, Any?>) = ToolResult.Success("ok")
        override fun validate(arguments: Map<String, Any?>) = ValidationResult.Valid
    }

    test("注册工具后可通过名称获取") {
        val registry = DefaultToolRegistry()
        val tool = stubTool("read_file")
        registry.register(tool)
        registry.get("read_file") shouldBe tool
    }

    test("获取不存在的工具返回 null") {
        val registry = DefaultToolRegistry()
        registry.get("nonexistent").shouldBeNull()
    }

    test("注册同名工具覆盖旧的") {
        val registry = DefaultToolRegistry()
        val tool1 = stubTool("read_file")
        val tool2 = stubTool("read_file")
        registry.register(tool1)
        registry.register(tool2)
        registry.get("read_file") shouldBe tool2
    }

    test("注销工具后不可获取") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("read_file"))
        registry.unregister("read_file")
        registry.get("read_file").shouldBeNull()
    }

    test("list 返回所有已注册工具") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("a"))
        registry.register(stubTool("b"))
        registry.list() shouldHaveSize 2
    }

    test("listByCategory 按分类过滤") {
        val registry = DefaultToolRegistry()
        registry.register(stubTool("read", ToolCategory.FILE))
        registry.register(stubTool("write", ToolCategory.FILE))
        registry.register(stubTool("search", ToolCategory.SEARCH))
        registry.listByCategory(ToolCategory.FILE) shouldHaveSize 2
        registry.listByCategory(ToolCategory.SEARCH) shouldHaveSize 1
        registry.listByCategory(ToolCategory.SHELL) shouldHaveSize 0
    }

    // Feature: everflow-phase1-llm-tools, Property 6: ToolRegistry 注册替换与空查询
    test("Property 6: ToolRegistry 注册替换与空查询") {
        checkAll(100, Arb.int(1..10)) { count ->
            val registry = DefaultToolRegistry()

            // 注册 count 个工具
            val tools = (1..count).map { stubTool("tool_$it") }
            tools.forEach { registry.register(it) }
            registry.list() shouldHaveSize count

            // 同名替换
            val replacement = stubTool("tool_1")
            registry.register(replacement)
            registry.get("tool_1") shouldBe replacement
            registry.list() shouldHaveSize count

            // 不存在的名称返回 null
            registry.get("nonexistent_${count}").shouldBeNull()
        }
    }

    // Feature: everflow-phase1-completion, Property 22: DefaultToolRegistry 注册/查找一致性
    // **Validates: Requirements 2.4, 2.5, 2.6**

    val toolNameArb: Arb<String> = Arb.string(1..30, Codepoint.alphanumeric()).filter { it.isNotBlank() }

    test("Property 22: 注册后按名称查找应返回该工具") {
        checkAll(100, toolNameArb) { name ->
            val registry = DefaultToolRegistry()
            val tool = stubTool(name)
            registry.register(tool)
            registry.get(name) shouldBe tool
        }
    }

    test("Property 22: 注册同名工具应覆盖旧工具，查找返回新工具") {
        checkAll(100, toolNameArb) { name ->
            val registry = DefaultToolRegistry()
            val oldTool = stubTool(name)
            val newTool = stubTool(name)
            registry.register(oldTool)
            registry.register(newTool)
            registry.get(name) shouldBe newTool
        }
    }

    test("Property 22: 查找未注册的工具名称应返回 null") {
        checkAll(100, toolNameArb) { name ->
            val registry = DefaultToolRegistry()
            registry.get(name).shouldBeNull()
        }
    }
})
