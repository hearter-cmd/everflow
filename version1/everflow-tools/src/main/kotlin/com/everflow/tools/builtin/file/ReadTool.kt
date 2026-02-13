package com.everflow.tools.builtin.file

import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ToolResult
import com.everflow.tools.model.ValidationResult
import com.everflow.tools.model.toolParameters
import com.everflow.tools.schema.ParameterValidator
import java.nio.file.Files
import java.nio.file.Paths

/**
 * 文件读取工具 — 内置工具
 *
 * 读取指定路径文件内容，支持 offset 和 limit 参数指定行范围，输出带行号前缀。
 * 文件不存在时返回 [ToolResult.Error]。
 */
class ReadTool : Tool {

    override val name: String = "read"

    override val description: String = "读取指定路径文件内容，支持行号范围"

    override val category: ToolCategory = ToolCategory.FILE

    override val parameters: ToolParameters = toolParameters {
        string("path", "文件路径") { required() }
        integer("offset", "起始行号（从1开始）")
        integer("limit", "读取行数")
    }

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        val path = arguments["path"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: path", "VALIDATION_ERROR")

        val filePath = Paths.get(path)
        if (!Files.exists(filePath)) {
            return ToolResult.Error("File not found: $path", "FILE_NOT_FOUND")
        }

        return try {
            val allLines = Files.readAllLines(filePath)
            val offset = (arguments["offset"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            val limit = (arguments["limit"] as? Number)?.toInt()

            val startIndex = offset - 1
            val endIndex = if (limit != null) {
                (startIndex + limit).coerceAtMost(allLines.size)
            } else {
                allLines.size
            }

            if (startIndex >= allLines.size) {
                return ToolResult.Success("", mapOf("lines" to "0"))
            }

            val result = allLines.subList(startIndex, endIndex)
                .mapIndexed { idx, line -> "${startIndex + idx + 1}: $line" }
                .joinToString("\n")

            ToolResult.Success(result, mapOf("lines" to "${endIndex - startIndex}"))
        } catch (e: Exception) {
            ToolResult.Error("Failed to read file: ${e.message}", "READ_ERROR")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult =
        ParameterValidator.validate(parameters, arguments)
}
