package com.everflow.tools.schema

import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ValidationResult

/**
 * 参数校验器 — 根据 [ToolParameters] schema 校验工具输入参数
 *
 * 校验规则：
 * 1. 必需参数必须存在且非 null
 * 2. 枚举约束的参数值必须在允许列表中
 */
object ParameterValidator {

    /**
     * 校验输入参数是否符合 [ToolParameters] 定义的 schema。
     *
     * @param params 工具参数 schema 定义
     * @param args 实际输入参数
     * @return [ValidationResult.Valid] 当所有参数合法；[ValidationResult.Invalid] 当存在校验错误
     */
    fun validate(params: ToolParameters, args: Map<String, Any?>): ValidationResult {
        val errors = mutableListOf<String>()

        // 检查必需参数存在性
        for (name in params.required) {
            if (!args.containsKey(name) || args[name] == null) {
                errors.add("Missing required parameter: $name")
            }
        }

        // 检查枚举值合法性
        for ((name, def) in params.properties) {
            val value = args[name] ?: continue
            if (def.enum != null && value.toString() !in def.enum) {
                errors.add("Invalid enum value for $name: $value. Allowed: ${def.enum}")
            }
        }

        return if (errors.isEmpty()) ValidationResult.Valid else ValidationResult.Invalid(errors)
    }
}
