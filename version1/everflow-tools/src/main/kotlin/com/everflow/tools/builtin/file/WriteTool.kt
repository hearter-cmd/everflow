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
 * 文件写入工具 — 内置工具
 *
 * 创建或覆盖指定路径的文件内容，自动创建父目录。
 */
class WriteTool : Tool {

    override val name: String = "write"

    override val description: String = "创建或覆盖指定路径的文件内容，自动创建父目录"

    override val category: ToolCategory = ToolCategory.FILE

    override val parameters: ToolParameters = toolParameters {
        string("path", "文件路径") { required() }
        string("content", "文件内容") { required() }
    }

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        val path = arguments["path"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: path", "VALIDATION_ERROR")
        val content = arguments["content"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: content", "VALIDATION_ERROR")

        return try {
            val filePath = Paths.get(path)
            filePath.parent?.let { Files.createDirectories(it) }
            Files.writeString(filePath, content)
            ToolResult.Success("Successfully wrote to $path", mapOf("bytes" to "${content.length}"))
        } catch (e: Exception) {
            ToolResult.Error("Failed to write file: ${e.message}", "WRITE_ERROR")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult =
        ParameterValidator.validate(parameters, arguments)
}
