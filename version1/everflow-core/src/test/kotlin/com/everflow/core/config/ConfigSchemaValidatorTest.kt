package com.everflow.core.config

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

class ConfigSchemaValidatorTest : FunSpec({

    val testSchema = """
        {
          "type": "object",
          "required": ["name", "version"],
          "properties": {
            "name": { "type": "string", "minLength": 1 },
            "version": { "type": "string" },
            "port": { "type": "integer", "minimum": 1, "maximum": 65535 }
          }
        }
    """.trimIndent()

    test("有效配置返回 Valid") {
        val config = """
            {
              "name": "everflow",
              "version": "1.0.0",
              "port": 8080
            }
        """.trimIndent()

        val result = ConfigSchemaValidator.validate(config, testSchema)

        result.shouldBeInstanceOf<SchemaValidationResult.Valid>()
    }

    test("无效配置返回 Invalid 并包含正确的 path 和 message") {
        val config = """
            {
              "name": 123,
              "version": "1.0.0"
            }
        """.trimIndent()

        val result = ConfigSchemaValidator.validate(config, testSchema)

        result.shouldBeInstanceOf<SchemaValidationResult.Invalid>()
        result.errors shouldHaveSize 1
        val error = result.errors.first()
        error.path shouldBe "$.name"
        error.keyword shouldBe "type"
    }

    test("多个校验错误同时返回") {
        val config = """
            {
              "port": 99999
            }
        """.trimIndent()

        val result = ConfigSchemaValidator.validate(config, testSchema)

        result.shouldBeInstanceOf<SchemaValidationResult.Invalid>()
        // Missing "name" (required), missing "version" (required), port > 65535 (maximum)
        val errorKeywords = result.errors.map { it.keyword }.toSet()
        (errorKeywords.contains("required") || result.errors.size >= 2) shouldBe true
        // At least 2 errors: required fields + port maximum
        (result.errors.size >= 2) shouldBe true
    }
})
