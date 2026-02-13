package com.everflow.tools.builtin.file

import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ToolResult
import com.everflow.tools.model.ValidationResult
import com.everflow.tools.model.toolParameters
import com.everflow.tools.schema.ParameterValidator
import java.nio.file.FileSystems
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

/**
 * 文件 Glob 搜索工具 — 内置工具
 *
 * 使用 [java.nio.file.PathMatcher] 按 glob 模式搜索文件路径。
 */
class GlobTool : Tool {

    override val name: String = "glob"

    override val description: String = "按 glob 模式搜索文件路径"

    override val category: ToolCategory = ToolCategory.FILE

    override val parameters: ToolParameters = toolParameters {
        string("pattern", "Glob 模式") { required() }
        string("path", "搜索根目录")
    }

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        val pattern = arguments["pattern"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: pattern", "VALIDATION_ERROR")
        val rootPath = arguments["path"]?.toString() ?: "."

        val root = Paths.get(rootPath)
        if (!Files.exists(root)) {
            return ToolResult.Error("Directory not found: $rootPath", "DIR_NOT_FOUND")
        }

        return try {
            val matcher = FileSystems.getDefault().getPathMatcher("glob:$pattern")
            val matches = mutableListOf<String>()

            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    val relativePath = root.relativize(file)
                    if (matcher.matches(relativePath) || matcher.matches(file)) {
                        matches.add(file.toString())
                    }
                    return FileVisitResult.CONTINUE
                }
            })

            matches.sort()
            ToolResult.Success(
                matches.joinToString("\n"),
                mapOf("count" to "${matches.size}"),
            )
        } catch (e: Exception) {
            ToolResult.Error("Glob search failed: ${e.message}", "GLOB_ERROR")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult =
        ParameterValidator.validate(parameters, arguments)
}
