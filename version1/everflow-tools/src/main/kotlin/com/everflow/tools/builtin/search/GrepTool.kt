package com.everflow.tools.builtin.search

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
 * 文本正则搜索工具 — 内置工具
 *
 * 按正则表达式搜索文件内容，返回 file:line:content 格式的匹配结果。
 */
class GrepTool : Tool {

    override val name: String = "grep"

    override val description: String = "按正则表达式搜索文件内容"

    override val category: ToolCategory = ToolCategory.SEARCH

    override val parameters: ToolParameters = toolParameters {
        string("pattern", "正则表达式") { required() }
        string("path", "搜索目录")
        string("include", "文件名 glob 过滤")
    }

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        val pattern = arguments["pattern"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: pattern", "VALIDATION_ERROR")
        val rootPath = arguments["path"]?.toString() ?: "."
        val include = arguments["include"]?.toString()

        val root = Paths.get(rootPath)
        if (!Files.exists(root)) {
            return ToolResult.Error("Directory not found: $rootPath", "DIR_NOT_FOUND")
        }

        return try {
            val regex = Regex(pattern)
            val includeFilter = include?.let {
                FileSystems.getDefault().getPathMatcher("glob:$it")
            }
            val results = mutableListOf<String>()

            Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    if (includeFilter != null && !includeFilter.matches(file.fileName)) {
                        return FileVisitResult.CONTINUE
                    }
                    // Skip binary files
                    if (!isTextFile(file)) return FileVisitResult.CONTINUE

                    try {
                        Files.readAllLines(file).forEachIndexed { index, line ->
                            if (regex.containsMatchIn(line)) {
                                results.add("${file}:${index + 1}:$line")
                            }
                        }
                    } catch (_: Exception) {
                        // Skip files that can't be read as text
                    }
                    return FileVisitResult.CONTINUE
                }
            })

            ToolResult.Success(
                results.joinToString("\n"),
                mapOf("matches" to "${results.size}"),
            )
        } catch (e: java.util.regex.PatternSyntaxException) {
            ToolResult.Error("Invalid regex pattern: ${e.message}", "INVALID_PATTERN")
        } catch (e: Exception) {
            ToolResult.Error("Grep search failed: ${e.message}", "GREP_ERROR")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult =
        ParameterValidator.validate(parameters, arguments)

    private fun isTextFile(path: Path): Boolean {
        return try {
            val contentType = Files.probeContentType(path)
            contentType == null || contentType.startsWith("text/")
        } catch (_: Exception) {
            true
        }
    }
}
