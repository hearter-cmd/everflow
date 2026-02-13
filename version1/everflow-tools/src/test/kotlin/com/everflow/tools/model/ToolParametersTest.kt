package com.everflow.tools.model

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.maps.shouldContainKey
import io.kotest.matchers.maps.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

class ToolParametersTest : FunSpec({

    test("toolParameters DSL — string 参数") {
        val params = toolParameters {
            string("path", "文件路径") { required() }
        }
        params.properties shouldContainKey "path"
        params.properties["path"]!!.type shouldBe "string"
        params.required shouldContain "path"
    }

    test("toolParameters DSL — 多种类型参数") {
        val params = toolParameters {
            string("name", "名称") { required() }
            integer("count", "数量")
            boolean("verbose", "详细模式")
            number("threshold", "阈值")
            array("tags", "标签列表") { items("string") }
            obj("config", "配置对象")
        }
        params.properties shouldHaveSize 6
        params.properties["name"]!!.type shouldBe "string"
        params.properties["count"]!!.type shouldBe "integer"
        params.properties["verbose"]!!.type shouldBe "boolean"
        params.properties["threshold"]!!.type shouldBe "number"
        params.properties["tags"]!!.type shouldBe "array"
        params.properties["tags"]!!.items!!.type shouldBe "string"
        params.properties["config"]!!.type shouldBe "object"
        params.required shouldBe listOf("name")
    }

    test("toolParameters DSL — enum 参数") {
        val params = toolParameters {
            string("mode", "模式") { enum("fast", "slow") }
        }
        params.properties["mode"]!!.enum shouldBe listOf("fast", "slow")
    }

    test("toolParameters DSL — default 参数") {
        val params = toolParameters {
            string("encoding", "编码") { default("utf-8") }
        }
        params.properties["encoding"]!!.default shouldBe "utf-8"
    }

    test("toJsonSchema — 转换正确") {
        val params = toolParameters {
            string("path", "文件路径") { required() }
            integer("line", "行号")
        }
        val schema = params.toJsonSchema()
        schema.type shouldBe "object"
        schema.properties shouldHaveSize 2
        schema.properties["path"]!!.type shouldBe "string"
        schema.properties["line"]!!.type shouldBe "integer"
        schema.required shouldBe listOf("path")
    }

    test("toToolDefinition — 转换正确") {
        val params = toolParameters {
            string("query", "搜索词") { required() }
        }
        val td = params.toToolDefinition("search", "搜索工具")
        td.name shouldBe "search"
        td.description shouldBe "搜索工具"
        td.parameters.properties shouldContainKey "query"
        td.parameters.required shouldBe listOf("query")
    }

    test("空 ToolParameters") {
        val params = toolParameters { }
        params.properties shouldHaveSize 0
        params.required shouldBe emptyList()
    }

    // Feature: everflow-phase1-llm-tools, Property 8: ToolParameters DSL 构建正确性
    test("Property 8: ToolParameters DSL 构建正确性") {
        val types = listOf("string", "integer", "boolean", "number")
        val typeArb = Arb.element(types)
        val nameArb = arbitrary { rs ->
            val s = Arb.string(1..20).bind()
            if (s.isBlank()) "param-${rs.random.nextInt()}" else s
        }

        checkAll(100, Arb.int(1..5)) { paramCount ->
            val builder = ToolParametersBuilder()
            val expectedNames = mutableListOf<String>()
            val expectedRequired = mutableListOf<String>()

            repeat(paramCount) { i ->
                val name = "param_$i"
                expectedNames.add(name)
                val isReq = i % 2 == 0
                if (isReq) expectedRequired.add(name)
                builder.string(name, "desc $i") { if (isReq) required() }
            }

            val params = builder.build()
            params.properties.size shouldBe paramCount
            expectedNames.forEach { params.properties shouldContainKey it }
            params.required shouldBe expectedRequired
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 9: ToolParameters 转换为 ToolDefinition
    test("Property 9: ToolParameters 转换为 ToolDefinition") {
        checkAll(100, Arb.int(0..5)) { paramCount ->
            val builder = ToolParametersBuilder()
            repeat(paramCount) { i ->
                builder.string("p_$i", "desc $i")
            }
            val params = builder.build()
            val td = params.toToolDefinition("tool_test", "test tool")
            td.name shouldBe "tool_test"
            td.description shouldBe "test tool"
            td.parameters.properties.size shouldBe paramCount
            repeat(paramCount) { i ->
                td.parameters.properties shouldContainKey "p_$i"
                td.parameters.properties["p_$i"]!!.type shouldBe "string"
            }
        }
    }
})
