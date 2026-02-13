package com.everflow.core.util

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class TestData(val name: String, val value: Int)

class JsonUtilsTest : FunSpec({

    // ===== Requirement 3.1: toJson 产生有效的紧凑 JSON 字符串 =====

    test("toJson — 序列化对象为紧凑 JSON 字符串") {
        val data = TestData(name = "hello", value = 42)
        val json = JsonUtils.toJson(data)
        json shouldBe """{"name":"hello","value":42}"""
    }

    test("toJson — 包含特殊字符的字符串正确转义") {
        val data = TestData(name = "he\"llo", value = 1)
        val json = JsonUtils.toJson(data)
        json shouldContain "he\\\"llo"
    }

    // ===== Requirement 3.2: fromJson 反序列化有效 JSON 字符串为正确对象 =====

    test("fromJson — 反序列化有效 JSON 字符串为对象") {
        val json = """{"name":"world","value":99}"""
        val data = JsonUtils.fromJson<TestData>(json)
        data shouldBe TestData(name = "world", value = 99)
    }

    test("toJson 然后 fromJson — round-trip 产生等价对象") {
        val original = TestData(name = "roundtrip", value = 7)
        val json = JsonUtils.toJson(original)
        val restored = JsonUtils.fromJson<TestData>(json)
        restored shouldBe original
    }

    // ===== Requirement 3.4: toPrettyJson 产生格式化 JSON =====

    test("toPrettyJson — 产生带缩进的格式化 JSON") {
        val data = TestData(name = "pretty", value = 5)
        val prettyJson = JsonUtils.toPrettyJson(data)
        prettyJson shouldContain "\n"
        prettyJson shouldContain "  "
        prettyJson shouldContain "\"name\": \"pretty\""
        prettyJson shouldContain "\"value\": 5"
    }

    // ===== Requirement 3.5: parseToElement 返回 JsonElement =====

    test("parseToElement — 解析有效 JSON 字符串返回 JsonElement") {
        val json = """{"name":"elem","value":10}"""
        val element = JsonUtils.parseToElement(json)
        element.shouldBeInstanceOf<JsonElement>()
    }

    test("parseToElement — 解析数组 JSON 返回 JsonElement") {
        val json = """[1, 2, 3]"""
        val element = JsonUtils.parseToElement(json)
        element.shouldBeInstanceOf<JsonElement>()
    }

    // ===== Requirement 3.6: parseToObject 返回 JsonObject =====

    test("parseToObject — 解析有效 JSON 对象字符串返回 JsonObject") {
        val json = """{"name":"obj","value":20}"""
        val obj = JsonUtils.parseToObject(json)
        obj.shouldBeInstanceOf<JsonObject>()
        obj.containsKey("name") shouldBe true
        obj.containsKey("value") shouldBe true
    }

    // ===== Requirement 3.7: lenient 模式忽略未知键 =====

    test("fromJson lenient 模式 — 忽略未知键并成功反序列化") {
        val json = """{"name":"lenient","value":3,"unknownKey":"ignored","extra":999}"""
        val data = JsonUtils.fromJson<TestData>(json)
        data shouldBe TestData(name = "lenient", value = 3)
    }

    // ===== Requirement 3.8: 无效 JSON 抛出序列化异常 =====

    test("fromJson — 无效 JSON 字符串抛出 SerializationException") {
        shouldThrow<SerializationException> {
            JsonUtils.fromJson<TestData>("not a json")
        }
    }

    test("fromJson — 缺少必需字段抛出 SerializationException") {
        shouldThrow<SerializationException> {
            JsonUtils.fromJson<TestData>("""{"name":"missing value"}""")
        }
    }

    test("parseToElement — 无效 JSON 字符串抛出 SerializationException") {
        shouldThrow<SerializationException> {
            JsonUtils.parseToElement("{{invalid}}")
        }
    }

    // ===== Feature: everflow-phase0-completion, Property 7: JSON 序列化/反序列化 round-trip =====
    // **Validates: Requirements 3.3**

    test("属性测试 — JSON 序列化/反序列化 round-trip") {
        checkAll(
            PropTestConfig(iterations = 200),
            Arb.string(),
            Arb.int(),
        ) { name, value ->
            val original = TestData(name, value)
            val json = JsonUtils.toJson(original)
            val restored = JsonUtils.fromJson<TestData>(json)
            restored shouldBe original
        }
    }
})
