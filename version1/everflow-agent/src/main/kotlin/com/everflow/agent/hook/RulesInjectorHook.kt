package com.everflow.agent.hook

import com.everflow.core.hook.AbstractHook
import com.everflow.core.hook.HookContext
import com.everflow.core.hook.HookResult
import com.everflow.core.hook.HookTrigger
import org.slf4j.LoggerFactory
import java.io.File
import java.nio.file.FileSystems

/**
 * 规则注入 Hook
 *
 * 在 POST_TOOL_USE 触发，根据当前操作的文件路径匹配 rules 目录下的 *.md 规则文件。
 * 规则文件通过 YAML frontmatter 中的 globs 字段定义匹配模式。
 * 匹配的规则内容追加到 HookContext 的 metadata 中，供后续处理使用。
 * 无匹配规则时跳过注入，返回 Continue。
 *
 * Requirements: 18.1, 18.2, 18.3, 18.4
 */
class RulesInjectorHook(
    private val rulesDirectory: String,
    override val enabled: Boolean = true,
) : AbstractHook(
    name = "rules-injector",
    trigger = HookTrigger.POST_TOOL_USE,
    priority = 40,
    enabled = enabled,
) {
    private val logger = LoggerFactory.getLogger(RulesInjectorHook::class.java)

    override suspend fun doExecute(context: HookContext): HookResult {
        val filePath = extractFilePath(context)
        if (filePath == null) {
            logger.debug("RulesInjectorHook: 无法获取文件路径，跳过注入")
            return HookResult.Continue
        }

        val matchedRules = findMatchingRules(filePath)
        if (matchedRules.isEmpty()) {
            logger.debug("RulesInjectorHook: 无匹配规则文件，跳过注入")
            return HookResult.Continue
        }

        return try {
            val rulesContent = matchedRules.joinToString("\n\n") { it.readText() }
            val modifiedContext = context.copy(
                metadata = context.metadata.with("rules" to rulesContent),
            )
            logger.debug(
                "RulesInjectorHook: 已注入 {} 个规则文件内容 ({}字符)",
                matchedRules.size, rulesContent.length,
            )
            HookResult.Modify(modifiedContext)
        } catch (e: Exception) {
            logger.warn("RulesInjectorHook: 读取规则文件失败: {}", e.message)
            HookResult.Continue
        }
    }

    /**
     * 从 HookContext 中提取文件路径
     *
     * 优先从 metadata["filePath"] 获取，其次从 toolCall.argumentsJson 中提取。
     */
    internal fun extractFilePath(context: HookContext): String? {
        // 优先从 metadata 获取
        context.metadata["filePath"]?.let { return it }

        // 从 toolCall 的 argumentsJson 中提取
        val argsJson = context.toolCall?.argumentsJson ?: return null
        return extractPathFromJson(argsJson)
    }

    /**
     * 从 JSON 字符串中提取文件路径
     *
     * 支持常见的参数名: path, filePath, file, file_path
     */
    internal fun extractPathFromJson(json: String): String? {
        val pathPatterns = listOf(
            Regex(""""(?:path|filePath|file|file_path)"\s*:\s*"([^"]+)""""),
        )
        for (pattern in pathPatterns) {
            val match = pattern.find(json)
            if (match != null) return match.groupValues[1]
        }
        return null
    }

    /**
     * 查找匹配指定文件路径的规则文件
     *
     * @param filePath 当前操作的文件路径
     * @return 匹配的规则文件列表
     */
    internal fun findMatchingRules(filePath: String): List<File> {
        val rulesDir = File(rulesDirectory)
        if (!rulesDir.exists() || !rulesDir.isDirectory) return emptyList()
        return rulesDir.listFiles { f -> f.extension == "md" }
            ?.filter { ruleFile -> matchesGlob(ruleFile, filePath) }
            ?: emptyList()
    }

    /**
     * 检查规则文件的 glob 模式是否匹配指定文件路径
     *
     * 对于不含路径分隔符的模式（如 "*.kt"），同时匹配文件名部分。
     * 对于含路径分隔符的模式（如 "src/**"），匹配完整路径。
     *
     * @param ruleFile 规则文件
     * @param filePath 待匹配的文件路径
     * @return 是否匹配
     */
    internal fun matchesGlob(ruleFile: File, filePath: String): Boolean {
        return try {
            val content = ruleFile.readText()
            val globPatterns = extractGlobs(content)
            val path = java.nio.file.Path.of(filePath)
            globPatterns.any { pattern ->
                val matcher = FileSystems.getDefault().getPathMatcher("glob:$pattern")
                // 匹配完整路径
                if (matcher.matches(path)) return@any true
                // 对于不含路径分隔符的简单模式，也匹配文件名部分
                if (!pattern.contains('/') && !pattern.contains('\\')) {
                    matcher.matches(path.fileName)
                } else {
                    false
                }
            }
        } catch (e: Exception) {
            logger.warn("RulesInjectorHook: 解析规则文件 {} 失败: {}", ruleFile.name, e.message)
            false
        }
    }

    /**
     * 从规则文件内容的 YAML frontmatter 中提取 globs 模式列表
     *
     * 支持格式:
     * ```
     * ---
     * globs: ["*.kt", "src/**/*.java"]
     * ---
     * ```
     *
     * @param content 规则文件内容
     * @return glob 模式列表
     */
    internal fun extractGlobs(content: String): List<String> {
        val frontmatterRegex = Regex("---\\s*\\n(.*?)\\n---", RegexOption.DOT_MATCHES_ALL)
        val match = frontmatterRegex.find(content) ?: return emptyList()
        val globsRegex = Regex("globs:\\s*\\[(.+?)]")
        val globsMatch = globsRegex.find(match.groupValues[1]) ?: return emptyList()
        return globsMatch.groupValues[1].split(",").map { it.trim().trim('"', '\'') }
    }
}
