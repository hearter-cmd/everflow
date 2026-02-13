package com.everflow.tools.builtin.shell

import com.everflow.tools.api.Tool
import com.everflow.tools.model.ToolCategory
import com.everflow.tools.model.ToolParameters
import com.everflow.tools.model.ToolResult
import com.everflow.tools.model.ValidationResult
import com.everflow.tools.model.toolParameters
import com.everflow.tools.schema.ParameterValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * Shell 命令执行工具 — 内置工具
 *
 * 执行 Shell 命令并返回输出。内置危险命令模式检测，可配置 allowDangerous。
 * 超时通过 [withTimeoutOrNull] 控制。
 *
 * @param dangerousPatterns 危险命令正则模式列表
 * @param allowDangerous 是否允许执行危险命令
 * @param defaultTimeoutMs 默认超时毫秒数
 */
class BashTool(
    private val dangerousPatterns: List<Regex> = DEFAULT_DANGEROUS_PATTERNS,
    private val allowDangerous: Boolean = false,
    private val defaultTimeoutMs: Long = 30_000,
) : Tool {

    override val name: String = "bash"

    override val description: String = "执行 Shell 命令并返回输出"

    override val category: ToolCategory = ToolCategory.SHELL

    override val parameters: ToolParameters = toolParameters {
        string("command", "Shell 命令") { required() }
        string("working_directory", "工作目录")
        integer("timeout_ms", "超时毫秒数")
    }

    override suspend fun execute(arguments: Map<String, Any?>): ToolResult {
        val command = arguments["command"]?.toString()
            ?: return ToolResult.Error("Missing required parameter: command", "VALIDATION_ERROR")
        val workingDirectory = arguments["working_directory"]?.toString()
        val timeoutMs = (arguments["timeout_ms"] as? Number)?.toLong() ?: defaultTimeoutMs

        // 危险命令检测
        if (!allowDangerous && isDangerous(command)) {
            return ToolResult.Error(
                "Dangerous command detected and blocked: $command",
                "DANGEROUS_COMMAND",
            )
        }

        return try {
            val result = withTimeoutOrNull(timeoutMs) {
                withContext(Dispatchers.IO) {
                    executeCommand(command, workingDirectory)
                }
            }

            if (result == null) {
                ToolResult.Error("Command timed out after ${timeoutMs}ms", "TIMEOUT")
            } else {
                result
            }
        } catch (e: Exception) {
            ToolResult.Error("Command execution failed: ${e.message}", "EXECUTION_ERROR")
        }
    }

    override fun validate(arguments: Map<String, Any?>): ValidationResult =
        ParameterValidator.validate(parameters, arguments)

    private fun isDangerous(command: String): Boolean =
        dangerousPatterns.any { it.containsMatchIn(command) }

    private fun executeCommand(command: String, workingDirectory: String?): ToolResult {
        val processBuilder = ProcessBuilder("sh", "-c", command)
            .redirectErrorStream(true)

        workingDirectory?.let { processBuilder.directory(File(it)) }

        val process = processBuilder.start()
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()

        return if (exitCode == 0) {
            ToolResult.Success(output, mapOf("exitCode" to "$exitCode"))
        } else {
            ToolResult.Error(
                "Command exited with code $exitCode:\n$output",
                "NON_ZERO_EXIT",
            )
        }
    }

    companion object {
        /** 默认危险命令模式 */
        val DEFAULT_DANGEROUS_PATTERNS: List<Regex> = listOf(
            Regex("""rm\s+-rf\s+/"""),
            Regex("""mkfs"""),
            Regex(""":\(\)\{.*\|.*&\s*\}"""),  // fork bomb
            Regex("""dd\s+.*of=/dev/"""),
            Regex("""chmod\s+-R\s+777\s+/"""),
        )
    }
}
