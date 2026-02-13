package com.everflow.tools.schema

import com.everflow.tools.model.ParameterDef
import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ValidationResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.*
import io.kotest.property.checkAll

// Feature: everflow-phase1-completion, Property 33: ParameterValidator 校验正确性
class ParameterValidatorTest : FunSpec({

    // 生成合法的参数名称
    val paramNameArb = Arb.string(2..15, Codepoint.alphanumeric()).filter { it.isNotBlank() }

    // 生成枚举值列表（2-5 个不重复值）
    val enumValuesArb = Arb.list(
        Arb.string(2..10, Codepoint.alphanumeric()).filter { it.isNotBlank() },
        2..5,
    ).map { it.distinct() }.filter { it.size >= 2 }

    // **Validates: Requirements 10.2, 10.3, 10.4**
    test("Property 33: 必需参数缺失时返回 Invalid") {
        checkAll(100, Arb.list(paramNameArb, 1..5).map { it.distinct() }.filter { it.isNotEmpty() }) { requiredNames ->
            val properties = requiredNames.associateWith {
                ParameterDef(type = "string", description = "参数 $it")
            }
            val params = ToolParameters(properties = properties, required = requiredNames)

            // 传入空参数映射 — 所有必需参数都缺失
            val result = ParameterValidator.validate(params, emptyMap())
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
            // 每个缺失的必需参数都应有对应错误
            val invalid = result as ValidationResult.Invalid
            for (name in requiredNames) {
                invalid.errors.any { it.contains(name) } shouldBe true
            }
        }
    }

    // **Validates: Requirements 10.2, 10.3, 10.4**
    test("Property 33: 必需参数为 null 时返回 Invalid") {
        checkAll(100, paramNameArb) { name ->
            val params = ToolParameters(
                properties = mapOf(name to ParameterDef(type = "string", description = "desc")),
                required = listOf(name),
            )
            val result = ParameterValidator.validate(params, mapOf(name to null))
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    // **Validates: Requirements 10.2, 10.3, 10.4**
    test("Property 33: 枚举值不合法时返回 Invalid") {
        checkAll(100, paramNameArb, enumValuesArb) { name, enumValues ->
            val params = ToolParameters(
                properties = mapOf(name to ParameterDef(type = "string", description = "desc", enum = enumValues)),
                required = emptyList(),
            )
            // 生成一个不在枚举列表中的值
            val invalidValue = "INVALID_" + enumValues.joinToString("_")
            val result = ParameterValidator.validate(params, mapOf(name to invalidValue))
            result.shouldBeInstanceOf<ValidationResult.Invalid>()
        }
    }

    // **Validates: Requirements 10.2, 10.3, 10.4**
    test("Property 33: 所有参数合法时返回 Valid") {
        checkAll(
            100,
            Arb.list(paramNameArb, 1..5).map { it.distinct() }.filter { it.isNotEmpty() },
            enumValuesArb,
        ) { names, enumValues ->
            // 构建参数定义：第一个参数有枚举约束且必需，其余为普通必需参数
            val properties = names.mapIndexed { index, name ->
                name to if (index == 0) {
                    ParameterDef(type = "string", description = "desc", enum = enumValues)
                } else {
                    ParameterDef(type = "string", description = "desc")
                }
            }.toMap()
            val params = ToolParameters(properties = properties, required = names)

            // 构建合法参数映射：枚举参数使用合法值，其余使用任意非空值
            val args = names.mapIndexed { index, name ->
                name to if (index == 0) enumValues.first() else "value_$name"
            }.toMap()

            val result = ParameterValidator.validate(params, args)
            result shouldBe ValidationResult.Valid
        }
    }

    // **Validates: Requirements 10.2, 10.3, 10.4**
    test("Property 33: 综合属性 — 缺失必需参数或非法枚举值返回 Invalid，全部合法返回 Valid") {
        checkAll(
            100,
            paramNameArb,
            paramNameArb.filter { it.length > 3 },
            enumValuesArb,
            Arb.boolean(),
            Arb.boolean(),
        ) { reqName, enumName, enumValues, missingRequired, badEnum ->
            // 确保两个参数名不同
            val actualEnumName = if (enumName == reqName) enumName + "x" else enumName

            val properties = mapOf(
                reqName to ParameterDef(type = "string", description = "required param"),
                actualEnumName to ParameterDef(type = "string", description = "enum param", enum = enumValues),
            )
            val params = ToolParameters(properties = properties, required = listOf(reqName))

            val args = mutableMapOf<String, Any?>()
            if (!missingRequired) {
                args[reqName] = "valid_value"
            }
            if (badEnum) {
                args[actualEnumName] = "DEFINITELY_NOT_IN_ENUM_" + enumValues.hashCode()
            } else {
                args[actualEnumName] = enumValues.first()
            }

            val result = ParameterValidator.validate(params, args)

            if (missingRequired || badEnum) {
                result.shouldBeInstanceOf<ValidationResult.Invalid>()
            } else {
                result shouldBe ValidationResult.Valid
            }
        }
    }
})
