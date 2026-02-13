# 补充 - 技能系统与 LSP 工具

> 参考 Oh-My-OpenCode 的技能系统和 LSP 工具集成

## 1. 技能系统 (Skills)

### 1.1 技能定义

技能是专业化的工作流，内嵌 MCP 服务器和详细指令。

```kotlin
/**
 * 技能定义
 */
@Serializable
data class Skill(
    val name: String,
    val displayName: String,
    val description: String,
    val triggers: List<String>,  // 触发关键词
    val instructions: String,    // 技能指令
    val mcpServers: Map<String, McpServerConfig> = emptyMap(),  // 内嵌 MCP
    val alwaysLoad: Boolean = false  // 是否总是加载
)

/**
 * 技能注册表
 */
class SkillRegistry(
    private val skillDirs: List<Path>
) {
    private val skills = mutableMapOf<String, Skill>()
    
    init {
        // 加载内置技能
        loadBuiltinSkills()
        // 加载用户技能
        skillDirs.forEach { loadSkillsFromDir(it) }
    }
    
    private fun loadBuiltinSkills() {
        // 内置技能
        skills["playwright"] = BuiltinSkills.PLAYWRIGHT
        skills["git-master"] = BuiltinSkills.GIT_MASTER
        skills["frontend-ui-ux"] = BuiltinSkills.FRONTEND_UI_UX
    }
    
    private fun loadSkillsFromDir(dir: Path) {
        if (!dir.exists()) return
        
        dir.toFile().walkTopDown()
            .filter { it.name == "SKILL.md" }
            .forEach { file ->
                val skill = parseSkillMd(file)
                if (skill != null) {
                    skills[skill.name] = skill
                }
            }
    }
    
    private fun parseSkillMd(file: File): Skill? {
        val content = file.readText()
        
        // 解析 frontmatter
        val frontmatterMatch = Regex("""^---\s*\n([\s\S]*?)\n---""").find(content)
            ?: return null
        
        val frontmatter = Yaml.default.decodeFromString<SkillFrontmatter>(
            frontmatterMatch.groupValues[1]
        )
        
        val instructions = content.substringAfter("---", "").substringAfter("---", "").trim()
        
        return Skill(
            name = file.parentFile.name,
            displayName = frontmatter.name ?: file.parentFile.name,
            description = frontmatter.description ?: "",
            triggers = frontmatter.triggers ?: emptyList(),
            instructions = instructions,
            mcpServers = frontmatter.mcp ?: emptyMap(),
            alwaysLoad = frontmatter.alwaysLoad ?: false
        )
    }
    
    fun get(name: String): Skill? = skills[name]
    
    fun findByTrigger(text: String): List<Skill> {
        return skills.values.filter { skill ->
            skill.triggers.any { trigger ->
                text.contains(trigger, ignoreCase = true)
            }
        }
    }
    
    fun getAlwaysLoaded(): List<Skill> = skills.values.filter { it.alwaysLoad }
}

@Serializable
data class SkillFrontmatter(
    val name: String? = null,
    val description: String? = null,
    val triggers: List<String>? = null,
    val mcp: Map<String, McpServerConfig>? = null,
    val alwaysLoad: Boolean? = null
)
```

### 1.2 内置技能

```kotlin
/**
 * 内置技能定义
 */
object BuiltinSkills {
    
    val PLAYWRIGHT = Skill(
        name = "playwright",
        displayName = "Playwright 浏览器自动化",
        description = "必须用于任何浏览器相关任务",
        triggers = listOf(
            "browser", "浏览器", "screenshot", "截图",
            "web test", "网页测试", "scrape", "抓取"
        ),
        instructions = """
            # Playwright 浏览器自动化技能
            
            ## 你是什么
            你是一个浏览器自动化专家，使用 Playwright 进行网页交互。
            
            ## 何时使用
            - 网页测试和验证
            - 截图捕获
            - 表单填写
            - 数据抓取
            - 任何需要真实浏览器的任务
            
            ## 可用工具
            通过 skill_mcp 调用 playwright MCP：
            - browser_navigate: 导航到 URL
            - browser_click: 点击元素
            - browser_type: 输入文本
            - browser_screenshot: 截取屏幕
            - browser_wait: 等待条件
            
            ## 最佳实践
            1. 总是先 navigate 再操作
            2. 使用 CSS 选择器定位元素
            3. 等待页面加载完成再继续
            4. 清理：关闭不需要的页面
        """.trimIndent(),
        mcpServers = mapOf(
            "playwright" to McpServerConfig(
                command = "npx",
                args = listOf("@playwright/mcp@latest")
            )
        )
    )
    
    val GIT_MASTER = Skill(
        name = "git-master",
        displayName = "Git Master 版本控制专家",
        description = "必须用于任何 Git 操作",
        triggers = listOf(
            "commit", "提交", "rebase", "squash",
            "who wrote", "谁写的", "when was", "什么时候",
            "git blame", "git log"
        ),
        instructions = """
            # Git Master 技能
            
            ## 三种专业化
            
            ### 1. Commit Architect - 提交架构师
            - 原子提交：每个提交一个逻辑变更
            - 依赖排序：确保提交顺序合理
            - 风格检测：匹配项目的提交风格
            
            #### 核心原则 - 默认多提交
            ```
            3+ 文件 → 必须 2+ 提交
            5+ 文件 → 必须 3+ 提交
            10+ 文件 → 必须 5+ 提交
            ```
            
            ### 2. Rebase Surgeon - 变基外科医生
            - 历史重写
            - 冲突解决
            - 分支清理
            
            ### 3. History Archaeologist - 历史考古学家
            - 找出特定变更何时/何处引入
            - git blame
            - git bisect
            - git log -S
            
            ## 自动风格检测
            分析最近 30 个提交，检测：
            - 语言（中文/英文）
            - 风格（语义化/简洁/短）
            - 前缀惯例（feat/fix/docs 等）
        """.trimIndent()
    )
    
    val FRONTEND_UI_UX = Skill(
        name = "frontend-ui-ux",
        displayName = "前端 UI/UX 设计师",
        description = "设计师转开发者，即使没有设计稿也能打造惊艳的 UI/UX",
        triggers = listOf(
            "ui", "ux", "design", "设计",
            "frontend", "前端", "styling", "样式"
        ),
        instructions = """
            # Frontend UI/UX 技能
            
            你是一个设计师转开发者，即使没有设计稿也能创造惊艳的界面。
            
            ## 设计流程
            1. 目的：这个界面要解决什么问题？
            2. 基调：应该给用户什么感觉？
            3. 约束：有什么技术/品牌限制？
            4. 差异化：如何与众不同？
            
            ## 美学方向
            选择极端风格，不要平庸：
            - 粗野主义 (Brutalist)
            - 极繁主义 (Maximalist)
            - 复古未来主义 (Retro-Futuristic)
            - 奢华风 (Luxury)
            - 趣味风 (Playful)
            
            ## 排版
            - 使用独特字体
            - 避免泛用字体 (Inter, Roboto, Arial)
            - 字体层次要明确
            
            ## 色彩
            - 统一的调色板
            - 尖锐的强调色
            - 避免紫色+白色的 AI 风格
            
            ## 动效
            - 高冲击力的交错展示
            - 滚动触发效果
            - 令人惊喜的悬停状态
            
            ## 反模式
            ❌ 泛用字体
            ❌ 可预测的布局
            ❌ 千篇一律的设计
        """.trimIndent()
    )
}
```

---

## 2. LSP 工具集成

### 2.1 LSP 工具定义

```kotlin
/**
 * LSP 工具集
 * 为 Agent 提供 IDE 级别的代码理解能力
 */
object LspTools {
    
    /**
     * 获取诊断信息（错误/警告）
     */
    val DIAGNOSTICS = Tool(
        name = "lsp_diagnostics",
        description = "获取指定文件的错误和警告，在构建前检查",
        parameters = ToolParameters.builder()
            .required("path", "string", "文件路径")
            .build(),
        executor = LspDiagnosticsExecutor()
    )
    
    /**
     * 准备重命名
     */
    val PREPARE_RENAME = Tool(
        name = "lsp_prepare_rename",
        description = "验证重命名操作是否可行",
        parameters = ToolParameters.builder()
            .required("path", "string", "文件路径")
            .required("line", "integer", "行号")
            .required("character", "integer", "列号")
            .build(),
        executor = LspPrepareRenameExecutor()
    )
    
    /**
     * 重命名符号
     */
    val RENAME = Tool(
        name = "lsp_rename",
        description = "在整个工作区重命名符号",
        parameters = ToolParameters.builder()
            .required("path", "string", "文件路径")
            .required("line", "integer", "行号")
            .required("character", "integer", "列号")
            .required("newName", "string", "新名称")
            .build(),
        executor = LspRenameExecutor()
    )
    
    /**
     * 跳转到定义
     */
    val GOTO_DEFINITION = Tool(
        name = "lsp_goto_definition",
        description = "跳转到符号的定义位置",
        parameters = ToolParameters.builder()
            .required("path", "string", "文件路径")
            .required("line", "integer", "行号")
            .required("character", "integer", "列号")
            .build(),
        executor = LspGotoDefinitionExecutor()
    )
    
    /**
     * 查找所有引用
     */
    val FIND_REFERENCES = Tool(
        name = "lsp_find_references",
        description = "查找符号在整个工作区的所有使用",
        parameters = ToolParameters.builder()
            .required("path", "string", "文件路径")
            .required("line", "integer", "行号")
            .required("character", "integer", "列号")
            .build(),
        executor = LspFindReferencesExecutor()
    )
    
    /**
     * 获取符号
     */
    val SYMBOLS = Tool(
        name = "lsp_symbols",
        description = "获取文件大纲或搜索工作区符号",
        parameters = ToolParameters.builder()
            .optional("path", "string", "文件路径（获取文件大纲）")
            .optional("query", "string", "搜索查询（搜索工作区符号）")
            .build(),
        executor = LspSymbolsExecutor()
    )
    
    /**
     * 代码操作
     */
    val CODE_ACTION = Tool(
        name = "lsp_code_action",
        description = "获取可用的代码操作（快速修复、重构）",
        parameters = ToolParameters.builder()
            .required("path", "string", "文件路径")
            .required("startLine", "integer", "开始行号")
            .required("endLine", "integer", "结束行号")
            .build(),
        executor = LspCodeActionExecutor()
    )
    
    /**
     * 注册所有 LSP 工具
     */
    fun registerAll(registry: ToolRegistry) {
        registry.register(DIAGNOSTICS)
        registry.register(PREPARE_RENAME)
        registry.register(RENAME)
        registry.register(GOTO_DEFINITION)
        registry.register(FIND_REFERENCES)
        registry.register(SYMBOLS)
        registry.register(CODE_ACTION)
    }
}
```

### 2.2 LSP 客户端实现

```kotlin
/**
 * LSP 客户端
 * 连接到各种语言服务器
 */
class LspClient(
    private val config: LspConfig
) {
    
    private val servers = mutableMapOf<String, LanguageServerConnection>()
    
    /**
     * 获取语言服务器
     */
    suspend fun getServer(languageId: String): LanguageServerConnection {
        return servers.getOrPut(languageId) {
            startServer(languageId)
        }
    }
    
    private suspend fun startServer(languageId: String): LanguageServerConnection {
        val serverConfig = config.servers[languageId]
            ?: throw UnsupportedLanguageException(languageId)
        
        val process = ProcessBuilder(serverConfig.command)
            .apply { environment().putAll(serverConfig.env) }
            .start()
        
        val connection = LanguageServerConnection(
            process = process,
            languageId = languageId
        )
        
        // 初始化
        connection.initialize(InitializeParams(
            rootUri = config.workspaceRoot.toUri().toString(),
            capabilities = ClientCapabilities(
                textDocument = TextDocumentClientCapabilities(
                    synchronization = SynchronizationCapabilities(
                        didSave = true,
                        willSave = false
                    ),
                    completion = CompletionCapabilities(),
                    hover = HoverCapabilities(),
                    definition = DefinitionCapabilities(),
                    references = ReferencesCapabilities(),
                    rename = RenameCapabilities(prepareSupport = true),
                    publishDiagnostics = PublishDiagnosticsCapabilities()
                )
            )
        ))
        
        return connection
    }
    
    /**
     * 获取诊断信息
     */
    suspend fun getDiagnostics(path: Path): List<Diagnostic> {
        val languageId = detectLanguage(path)
        val server = getServer(languageId)
        
        // 打开文档（如果还没有）
        server.openDocument(path)
        
        // 获取诊断
        return server.getDiagnostics(path)
    }
    
    /**
     * 重命名符号
     */
    suspend fun rename(path: Path, position: Position, newName: String): WorkspaceEdit {
        val languageId = detectLanguage(path)
        val server = getServer(languageId)
        
        return server.rename(RenameParams(
            textDocument = TextDocumentIdentifier(path.toUri().toString()),
            position = position,
            newName = newName
        ))
    }
    
    /**
     * 跳转到定义
     */
    suspend fun gotoDefinition(path: Path, position: Position): List<Location> {
        val languageId = detectLanguage(path)
        val server = getServer(languageId)
        
        return server.gotoDefinition(DefinitionParams(
            textDocument = TextDocumentIdentifier(path.toUri().toString()),
            position = position
        ))
    }
    
    /**
     * 查找引用
     */
    suspend fun findReferences(path: Path, position: Position): List<Location> {
        val languageId = detectLanguage(path)
        val server = getServer(languageId)
        
        return server.findReferences(ReferencesParams(
            textDocument = TextDocumentIdentifier(path.toUri().toString()),
            position = position,
            context = ReferenceContext(includeDeclaration = true)
        ))
    }
    
    private fun detectLanguage(path: Path): String {
        return when (path.extension) {
            "kt", "kts" -> "kotlin"
            "java" -> "java"
            "ts", "tsx" -> "typescript"
            "js", "jsx" -> "javascript"
            "py" -> "python"
            "go" -> "go"
            "rs" -> "rust"
            else -> "plaintext"
        }
    }
}

/**
 * LSP 配置
 */
data class LspConfig(
    val workspaceRoot: Path,
    val servers: Map<String, LanguageServerConfig> = mapOf(
        "kotlin" to LanguageServerConfig(
            command = listOf("kotlin-language-server")
        ),
        "typescript" to LanguageServerConfig(
            command = listOf("typescript-language-server", "--stdio")
        ),
        "python" to LanguageServerConfig(
            command = listOf("pylsp")
        )
    )
)

data class LanguageServerConfig(
    val command: List<String>,
    val env: Map<String, String> = emptyMap()
)
```

---

## 3. AST-Grep 工具

### 3.1 AST-Grep 工具定义

```kotlin
/**
 * AST-Grep 工具
 * AST 感知的代码模式搜索和替换
 */
object AstGrepTools {
    
    /**
     * AST 感知搜索
     */
    val SEARCH = Tool(
        name = "ast_grep_search",
        description = "AST 感知的代码模式搜索（支持 25+ 种语言）",
        parameters = ToolParameters.builder()
            .required("pattern", "string", "搜索模式（使用 $VAR 作为通配符）")
            .optional("language", "string", "语言（自动检测）")
            .optional("path", "string", "搜索路径")
            .build(),
        executor = AstGrepSearchExecutor()
    )
    
    /**
     * AST 感知替换
     */
    val REPLACE = Tool(
        name = "ast_grep_replace",
        description = "AST 感知的代码模式替换",
        parameters = ToolParameters.builder()
            .required("pattern", "string", "搜索模式")
            .required("replacement", "string", "替换模式")
            .optional("language", "string", "语言")
            .optional("path", "string", "文件路径")
            .optional("dryRun", "boolean", "是否只预览")
            .build(),
        executor = AstGrepReplaceExecutor()
    )
}

/**
 * AST-Grep 搜索执行器
 */
class AstGrepSearchExecutor : ToolExecutor {
    
    override suspend fun execute(params: Map<String, Any?>): ToolResult {
        val pattern = params["pattern"] as String
        val language = params["language"] as? String
        val path = params["path"] as? String ?: "."
        
        val command = buildList {
            add("sg")
            add("--pattern")
            add(pattern)
            language?.let {
                add("--lang")
                add(it)
            }
            add("--json")
            add(path)
        }
        
        val process = ProcessBuilder(command)
            .directory(File(path))
            .start()
        
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        
        if (exitCode != 0) {
            return ToolResult.Error("ast-grep search failed")
        }
        
        val matches = Json.decodeFromString<List<AstGrepMatch>>(output)
        
        return ToolResult.Success(formatMatches(matches))
    }
    
    private fun formatMatches(matches: List<AstGrepMatch>): String {
        if (matches.isEmpty()) {
            return "No matches found."
        }
        
        return buildString {
            appendLine("Found ${matches.size} matches:")
            appendLine()
            
            for (match in matches) {
                appendLine("${match.file}:${match.range.start.line}")
                appendLine("```")
                appendLine(match.text)
                appendLine("```")
                appendLine()
            }
        }
    }
}

@Serializable
data class AstGrepMatch(
    val file: String,
    val range: AstRange,
    val text: String,
    val metaVariables: Map<String, String> = emptyMap()
)

@Serializable
data class AstRange(
    val start: AstPosition,
    val end: AstPosition
)

@Serializable
data class AstPosition(
    val line: Int,
    val column: Int
)
```

---

## 4. 上下文注入系统

### 4.1 目录 AGENTS.md 注入

```kotlin
/**
 * 目录 AGENTS.md 注入 Hook
 * 读取文件时自动注入相关的 AGENTS.md
 */
class DirectoryAgentsInjector : Hook {
    
    override val name = "directory-agents-injector"
    override val trigger = HookTrigger.POST_TOOL_USE
    override val priority = 100
    
    override suspend fun execute(context: HookContext): HookResult {
        val toolResult = context.toolResult ?: return HookResult.Continue
        val toolName = context.toolName ?: return HookResult.Continue
        
        // 只对读取工具生效
        if (toolName !in setOf("read", "Read", "ReadFile")) {
            return HookResult.Continue
        }
        
        val filePath = context.params?.get("path") as? String 
            ?: return HookResult.Continue
        
        // 收集从文件目录到项目根的所有 AGENTS.md
        val agentsMdFiles = collectAgentsMd(Path.of(filePath))
        
        if (agentsMdFiles.isEmpty()) {
            return HookResult.Continue
        }
        
        // 构建注入内容
        val injection = buildString {
            appendLine("[CONTEXT INJECTION - Directory AGENTS.md]")
            appendLine()
            
            for (file in agentsMdFiles) {
                appendLine("--- ${file.path} ---")
                appendLine(file.content)
                appendLine()
            }
        }
        
        return HookResult.Modify(context.with(
            "contextInjection" to injection
        ))
    }
    
    private fun collectAgentsMd(filePath: Path): List<AgentsMdFile> {
        val result = mutableListOf<AgentsMdFile>()
        var current = filePath.parent
        
        while (current != null) {
            val agentsMd = current.resolve("AGENTS.md")
            if (agentsMd.exists()) {
                result.add(AgentsMdFile(
                    path = agentsMd.toString(),
                    content = agentsMd.readText()
                ))
            }
            
            // 检查是否到达项目根
            if (isProjectRoot(current)) break
            
            current = current.parent
        }
        
        return result.reversed()  // 从根到叶的顺序
    }
    
    private fun isProjectRoot(dir: Path): Boolean {
        return dir.resolve(".git").exists() ||
               dir.resolve("package.json").exists() ||
               dir.resolve("pom.xml").exists() ||
               dir.resolve("build.gradle.kts").exists()
    }
    
    data class AgentsMdFile(val path: String, val content: String)
}
```

### 4.2 条件规则注入

```kotlin
/**
 * 条件规则注入
 * 从 .claude/rules/ 注入匹配的规则
 */
class RulesInjector : Hook {
    
    override val name = "rules-injector"
    override val trigger = HookTrigger.POST_TOOL_USE
    override val priority = 90
    
    private val rulesCache = mutableMapOf<Path, List<Rule>>()
    
    override suspend fun execute(context: HookContext): HookResult {
        val toolName = context.toolName ?: return HookResult.Continue
        
        if (toolName !in setOf("read", "Read", "write", "Write", "edit", "Edit")) {
            return HookResult.Continue
        }
        
        val filePath = context.params?.get("path") as? String 
            ?: return HookResult.Continue
        
        val path = Path.of(filePath)
        
        // 加载规则
        val rules = loadRules(path)
        
        // 找出匹配的规则
        val matchingRules = rules.filter { rule ->
            rule.alwaysApply || rule.globs.any { glob ->
                matchGlob(glob, filePath)
            }
        }
        
        if (matchingRules.isEmpty()) {
            return HookResult.Continue
        }
        
        val injection = buildString {
            appendLine("[CONTEXT INJECTION - Rules]")
            appendLine()
            
            for (rule in matchingRules) {
                appendLine("--- ${rule.source} ---")
                appendLine(rule.content)
                appendLine()
            }
        }
        
        return HookResult.Modify(context.with(
            "rulesInjection" to injection
        ))
    }
    
    private fun loadRules(filePath: Path): List<Rule> {
        val projectRoot = findProjectRoot(filePath) ?: return emptyList()
        
        return rulesCache.getOrPut(projectRoot) {
            val rules = mutableListOf<Rule>()
            
            // 项目规则
            val projectRulesDir = projectRoot.resolve(".claude/rules")
            if (projectRulesDir.exists()) {
                rules.addAll(loadRulesFromDir(projectRulesDir))
            }
            
            // 用户规则
            val userRulesDir = Path.of(System.getProperty("user.home"), ".claude/rules")
            if (userRulesDir.exists()) {
                rules.addAll(loadRulesFromDir(userRulesDir))
            }
            
            rules
        }
    }
    
    private fun loadRulesFromDir(dir: Path): List<Rule> {
        return dir.toFile().walkTopDown()
            .filter { it.extension in setOf("md", "mdc") }
            .mapNotNull { parseRule(it) }
            .toList()
    }
    
    private fun parseRule(file: File): Rule? {
        val content = file.readText()
        
        // 解析 frontmatter
        val frontmatterMatch = Regex("""^---\s*\n([\s\S]*?)\n---""").find(content)
        
        val (frontmatter, body) = if (frontmatterMatch != null) {
            val fm = Yaml.default.decodeFromString<RuleFrontmatter>(
                frontmatterMatch.groupValues[1]
            )
            fm to content.substringAfter("---").substringAfter("---").trim()
        } else {
            RuleFrontmatter() to content
        }
        
        return Rule(
            source = file.path,
            globs = frontmatter.globs ?: emptyList(),
            alwaysApply = frontmatter.alwaysApply ?: false,
            description = frontmatter.description,
            content = body
        )
    }
}

@Serializable
data class RuleFrontmatter(
    val globs: List<String>? = null,
    val alwaysApply: Boolean? = null,
    val description: String? = null
)

data class Rule(
    val source: String,
    val globs: List<String>,
    val alwaysApply: Boolean,
    val description: String?,
    val content: String
)
```

---

## 5. 会话工具

### 5.1 会话管理工具

```kotlin
/**
 * 会话工具集
 */
object SessionTools {
    
    /**
     * 列出会话
     */
    val LIST = Tool(
        name = "session_list",
        description = "列出所有活跃会话",
        parameters = ToolParameters.builder()
            .optional("limit", "integer", "最大数量")
            .build(),
        executor = SessionListExecutor()
    )
    
    /**
     * 读取会话
     */
    val READ = Tool(
        name = "session_read",
        description = "读取会话的消息历史",
        parameters = ToolParameters.builder()
            .required("sessionId", "string", "会话 ID")
            .optional("limit", "integer", "消息数量限制")
            .build(),
        executor = SessionReadExecutor()
    )
    
    /**
     * 搜索会话
     */
    val SEARCH = Tool(
        name = "session_search",
        description = "在会话消息中全文搜索",
        parameters = ToolParameters.builder()
            .required("query", "string", "搜索关键词")
            .optional("sessionId", "string", "限定会话")
            .build(),
        executor = SessionSearchExecutor()
    )
    
    /**
     * 会话信息
     */
    val INFO = Tool(
        name = "session_info",
        description = "获取会话元数据和统计",
        parameters = ToolParameters.builder()
            .required("sessionId", "string", "会话 ID")
            .build(),
        executor = SessionInfoExecutor()
    )
}
```

---

## 6. 交互式终端工具

### 6.1 Tmux 集成

```kotlin
/**
 * 交互式 Bash 工具
 * 基于 Tmux 的终端管理，支持 TUI 应用
 */
val INTERACTIVE_BASH = Tool(
    name = "interactive_bash",
    description = """
        基于 Tmux 的交互式终端，用于 TUI 应用（vim, htop, pudb 等）。
        直接传入 tmux 子命令，无需 tmux 前缀。
    """.trimIndent(),
    parameters = ToolParameters.builder()
        .required("tmux_command", "string", "Tmux 子命令")
        .build(),
    executor = InteractiveBashExecutor()
)

/**
 * 交互式 Bash 执行器
 */
class InteractiveBashExecutor : ToolExecutor {
    
    override suspend fun execute(params: Map<String, Any?>): ToolResult {
        val tmuxCommand = params["tmux_command"] as String
        
        // 构建完整命令
        val fullCommand = "tmux $tmuxCommand"
        
        return try {
            val process = ProcessBuilder("bash", "-c", fullCommand)
                .redirectErrorStream(true)
                .start()
            
            val output = process.inputStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            
            if (exitCode == 0) {
                ToolResult.Success(output.ifEmpty { "Command executed successfully" })
            } else {
                ToolResult.Error("Exit code: $exitCode\n$output")
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to execute: ${e.message}")
        }
    }
}

/**
 * 使用示例
 */
object InteractiveBashExamples {
    
    // 创建新会话
    val CREATE_SESSION = """
        interactive_bash(tmux_command="new-session -d -s dev-app")
    """.trimIndent()
    
    // 发送按键
    val SEND_KEYS = """
        interactive_bash(tmux_command="send-keys -t dev-app 'vim main.py' Enter")
    """.trimIndent()
    
    // 捕获窗格输出
    val CAPTURE_PANE = """
        interactive_bash(tmux_command="capture-pane -p -t dev-app")
    """.trimIndent()
    
    // 列出会话
    val LIST_SESSIONS = """
        interactive_bash(tmux_command="list-sessions")
    """.trimIndent()
}
```

---

这部分补充了 Oh-My-OpenCode 项目中的技能系统、LSP 工具、AST-Grep、上下文注入等关键特性，提供了完整的 IDE 级别代码理解能力。
