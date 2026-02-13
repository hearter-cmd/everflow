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
 * 文件编辑工具 — 内置工具
 *
 * 在文件中执行精确字符串替换。
 * - old_string 不存在 → [ToolResult.Error]
 * - old_string 出现多次且 replace_all 为 false → [ToolResult.Error]
 */
class EditTool : Tool {

    override val name: String = "edit"

    override val description: String = "在文件中执行精确字符串替换"

    override val category: ToolCategory = ToolCategory.FILE

    override val parameters: ToolParameters = toolParameters {
        string("path", "文件路径") { required() }
        string("old_string", "要替换的字符串") { required() }
        string("new_string", "替换后的字符串") { required() }
        boolean("replace_all", "是否替换所有匹配")
    }

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        val path = arguments["path"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: path", "VALIDATION_ERROR")
        val oldString = arguments["old_string"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: old_string", "VALIDATION_ERROR")
        val newString = arguments["new_string"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: new_string", "VALIDATION_ERROR")
        val replaceAll = arguments["replace_all"] as? Boolean ?: false

        val filePath = Paths.get(path)
        if (!Files.exists(filePath)) {
            return ToolResult.Error("File not found: $path", "FILE_NOT_FOUND")
        }

        return try {
            val content = Files.readString(filePath)
            val occurrences = countOccurrences(content, oldString)

            when {
                occurrences == 0 ->
                    ToolResult.Error("old_string not found in file: $path", "NOT_FOUND")
                occurrences > 1 && !replaceAll ->
                    ToolResult.Error(
                        "old_string found $occurrences times in file. Use replace_all=true to replace all occurrences.",
                        "AMBIGUOUS_MATCH",
                    )
                else -> {
                    val newContent = if (replaceAll) {
                        content.replace(oldString, newString)
                    } else {
                        content.replaceFirst(oldString, newString)
                    }
                    Files.writeString(filePath, newContent)
                    ToolResult.Success(
                        "Successfully edited $path",
                        mapOf("replacements" to if (replaceAll) "$occurrences" else "1"),
                    )
                }
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to edit file: ${e.message}", "EDIT_ERROR")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult =
        ParameterValidator.validate(parameters, arguments)

    private fun countOccurrences(content: String, target: String): Int {
        var count = 0
        var index = 0
        while (true) {
            index = content.indexOf(target, index)
            if (index < 0) break
            count++
            index += target.length
        }
        return count
    }
}
