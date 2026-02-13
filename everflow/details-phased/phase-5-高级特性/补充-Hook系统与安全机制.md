# 补充 - Hook 系统与安全机制

> 参考 OpenClaw 和 Oh-My-OpenCode 的安全设计

## 1. 完善的 Hook 系统

### 1.1 Hook 事件类型

```kotlin
/**
 * Hook 触发事件
 */
enum class HookTrigger {
    // 用户交互
    USER_PROMPT_SUBMIT,     // 用户提交提示词时
    
    // LLM 调用
    PRE_LLM_CALL,          // LLM 调用前
    POST_LLM_CALL,         // LLM 调用后
    
    // 工具使用
    PRE_TOOL_USE,          // 工具执行前
    POST_TOOL_USE,         // 工具执行后
    
    // 会话生命周期
    SESSION_START,         // 会话开始
    SESSION_STOP,          // 会话停止/空闲
    SESSION_COMPACT,       // 会话压缩时
    
    // Agent 委托
    PRE_DELEGATE,          // 委托前
    POST_DELEGATE          // 委托后
}

/**
 * Hook 结果
 */
sealed class HookResult {
    object Continue : HookResult()
    data class Modify(val context: HookContext) : HookResult()
    data class Abort(val reason: String) : HookResult()
    data class Inject(val messages: List<Message>) : HookResult()
}
```

### 1.2 内置 Hook 列表

```kotlin
/**
 * Hook 注册表
 */
object BuiltinHooks {
    
    // ========== 上下文与注入 ==========
    
    /**
     * 目录 AGENTS.md 注入器
     */
    val DIRECTORY_AGENTS_INJECTOR = Hook(
        name = "directory-agents-injector",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "读取文件时自动注入 AGENTS.md",
        executor = DirectoryAgentsInjectorExecutor()
    )
    
    /**
     * 目录 README.md 注入器
     */
    val DIRECTORY_README_INJECTOR = Hook(
        name = "directory-readme-injector",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "提供目录上下文的 README.md 注入",
        executor = DirectoryReadmeInjectorExecutor()
    )
    
    /**
     * 规则注入器
     */
    val RULES_INJECTOR = Hook(
        name = "rules-injector",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "从 .claude/rules/ 注入匹配的规则",
        executor = RulesInjectorExecutor()
    )
    
    /**
     * 压缩上下文注入器
     */
    val COMPACTION_CONTEXT_INJECTOR = Hook(
        name = "compaction-context-injector",
        trigger = HookTrigger.SESSION_COMPACT,
        description = "会话压缩时保留关键上下文",
        executor = CompactionContextInjectorExecutor()
    )
    
    // ========== 生产力与控制 ==========
    
    /**
     * 关键词检测器
     */
    val KEYWORD_DETECTOR = Hook(
        name = "keyword-detector",
        trigger = HookTrigger.USER_PROMPT_SUBMIT,
        description = "检测关键词并激活模式：ultrawork、search、analyze",
        executor = KeywordDetectorExecutor()
    )
    
    /**
     * 思考模式
     */
    val THINK_MODE = Hook(
        name = "think-mode",
        trigger = HookTrigger.USER_PROMPT_SUBMIT,
        description = "自动检测需要扩展思考的场景",
        executor = ThinkModeExecutor()
    )
    
    /**
     * TODO 延续强制
     */
    val TODO_CONTINUATION = Hook(
        name = "todo-continuation",
        trigger = HookTrigger.SESSION_STOP,
        description = "强制 Agent 继续未完成的 TODO",
        executor = TodoContinuationExecutor()
    )
    
    /**
     * Ralph Loop
     */
    val RALPH_LOOP = Hook(
        name = "ralph-loop",
        trigger = HookTrigger.SESSION_STOP,
        description = "管理自引用循环延续",
        executor = RalphLoopExecutor()
    )
    
    // ========== 质量与安全 ==========
    
    /**
     * 注释检查器
     */
    val COMMENT_CHECKER = Hook(
        name = "comment-checker",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "提醒 Agent 减少过多注释。智能忽略 BDD、指令、文档字符串",
        executor = CommentCheckerExecutor()
    )
    
    /**
     * 思考块验证器
     */
    val THINKING_BLOCK_VALIDATOR = Hook(
        name = "thinking-block-validator",
        trigger = HookTrigger.PRE_LLM_CALL,
        description = "验证思考块以防止 API 错误",
        executor = ThinkingBlockValidatorExecutor()
    )
    
    /**
     * 空消息清理器
     */
    val EMPTY_MESSAGE_SANITIZER = Hook(
        name = "empty-message-sanitizer",
        trigger = HookTrigger.PRE_LLM_CALL,
        description = "防止空聊天消息导致的 API 错误",
        executor = EmptyMessageSanitizerExecutor()
    )
    
    /**
     * 安全检查 Hook
     */
    val SAFETY_CHECK = Hook(
        name = "safety-check",
        trigger = HookTrigger.PRE_TOOL_USE,
        description = "检查危险命令和敏感文件访问",
        executor = SafetyCheckExecutor()
    )
    
    // ========== 恢复与稳定性 ==========
    
    /**
     * 会话恢复
     */
    val SESSION_RECOVERY = Hook(
        name = "session-recovery",
        trigger = HookTrigger.SESSION_STOP,
        description = "从会话错误恢复：缺失工具结果、思考块问题、空消息",
        executor = SessionRecoveryExecutor()
    )
    
    /**
     * 上下文窗口限制恢复
     */
    val CONTEXT_WINDOW_LIMIT_RECOVERY = Hook(
        name = "context-window-limit-recovery",
        trigger = HookTrigger.SESSION_STOP,
        description = "优雅处理上下文窗口限制",
        executor = ContextWindowLimitRecoveryExecutor()
    )
    
    /**
     * 后台压缩
     */
    val BACKGROUND_COMPACTION = Hook(
        name = "background-compaction",
        trigger = HookTrigger.SESSION_STOP,
        description = "会话达到 Token 限制时自动压缩",
        executor = BackgroundCompactionExecutor()
    )
    
    /**
     * 编辑错误恢复
     */
    val EDIT_ERROR_RECOVERY = Hook(
        name = "edit-error-recovery",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "从编辑工具失败中恢复",
        executor = EditErrorRecoveryExecutor()
    )
    
    // ========== 截断与上下文管理 ==========
    
    /**
     * Grep 输出截断器
     */
    val GREP_OUTPUT_TRUNCATOR = Hook(
        name = "grep-output-truncator",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "基于上下文窗口动态截断 grep 输出。保持 50% 余量，上限 50k token",
        executor = GrepOutputTruncatorExecutor()
    )
    
    /**
     * 工具输出截断器
     */
    val TOOL_OUTPUT_TRUNCATOR = Hook(
        name = "tool-output-truncator",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "截断 Grep、Glob、LSP、AST-grep 工具的输出",
        executor = ToolOutputTruncatorExecutor()
    )
    
    // ========== 通知与用户体验 ==========
    
    /**
     * 后台通知
     */
    val BACKGROUND_NOTIFICATION = Hook(
        name = "background-notification",
        trigger = HookTrigger.SESSION_STOP,
        description = "后台 Agent 任务完成时通知",
        executor = BackgroundNotificationExecutor()
    )
    
    /**
     * 会话通知
     */
    val SESSION_NOTIFICATION = Hook(
        name = "session-notification",
        trigger = HookTrigger.SESSION_STOP,
        description = "Agent 空闲时发送系统通知。支持 macOS、Linux、Windows",
        executor = SessionNotificationExecutor()
    )
    
    /**
     * Agent 使用提醒
     */
    val AGENT_USAGE_REMINDER = Hook(
        name = "agent-usage-reminder",
        trigger = HookTrigger.POST_TOOL_USE,
        description = "提醒使用专业 Agent 以获得更好结果",
        executor = AgentUsageReminderExecutor()
    )
}
```

---

## 2. 安全机制

### 2.1 沙箱模式

> **⏸️ 暂缓实现**
> 
> 沙箱模式暂时搁置，计划在后续版本中实现。当前阶段：
> - 使用 `DangerousOperationsConfig`（见模块-工具.md）控制危险操作
> - 通过 `ToolPolicy` 进行权限控制
> - 依赖操作系统级别的用户权限隔离
> 
> 未来沙箱实现将考虑：Docker 容器隔离、WebAssembly 沙箱、GraalVM 沙箱等方案。

以下为未来沙箱实现的设计草案（暂不实现）：

```kotlin
/**
 * 沙箱配置（未来实现）
 * @deprecated 暂缓实现，使用 DangerousOperationsConfig 替代
 */
data class SandboxConfig(
    val mode: SandboxMode = SandboxMode.NONE,
    val dockerImage: String = "everflow-sandbox:latest",
    val timeout: Duration = Duration.ofMinutes(30),
    val memoryLimit: String = "4g",
    val cpuLimit: String = "2",
    val networkMode: NetworkMode = NetworkMode.NONE,
    val mountPaths: List<MountPath> = emptyList()
)

enum class SandboxMode {
    NONE,       // 无沙箱（主会话）
    NON_MAIN,   // 非主会话使用沙箱
    ALWAYS      // 始终使用沙箱
}

enum class NetworkMode {
    NONE,       // 无网络
    HOST,       // 主机网络
    BRIDGE      // 桥接网络
}

data class MountPath(
    val hostPath: String,
    val containerPath: String,
    val readOnly: Boolean = true
)

/**
 * 沙箱执行器
 */
class SandboxExecutor(
    private val config: SandboxConfig
) {
    
    /**
     * 在沙箱中执行命令
     */
    suspend fun execute(
        command: String,
        workDir: String = "/workspace"
    ): SandboxResult {
        if (config.mode == SandboxMode.NONE) {
            // 直接执行
            return executeDirectly(command, workDir)
        }
        
        val dockerCommand = buildDockerCommand(command, workDir)
        
        return withTimeout(config.timeout) {
            val process = ProcessBuilder("bash", "-c", dockerCommand)
                .redirectErrorStream(true)
                .start()
            
            val output = process.inputStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            
            SandboxResult(
                exitCode = exitCode,
                output = output,
                executedInSandbox = true
            )
        }
    }
    
    private fun buildDockerCommand(command: String, workDir: String): String {
        return buildString {
            append("docker run --rm")
            append(" --memory=${config.memoryLimit}")
            append(" --cpus=${config.cpuLimit}")
            
            when (config.networkMode) {
                NetworkMode.NONE -> append(" --network=none")
                NetworkMode.HOST -> append(" --network=host")
                NetworkMode.BRIDGE -> { /* default */ }
            }
            
            for (mount in config.mountPaths) {
                val ro = if (mount.readOnly) ":ro" else ""
                append(" -v ${mount.hostPath}:${mount.containerPath}$ro")
            }
            
            append(" -w $workDir")
            append(" ${config.dockerImage}")
            append(" bash -c \"$command\"")
        }
    }
}

data class SandboxResult(
    val exitCode: Int,
    val output: String,
    val executedInSandbox: Boolean
)
```

### 2.2 工具策略执行

```kotlin
/**
 * 工具策略执行器
 */
class ToolPolicyEnforcer(
    private val defaultPolicy: ToolPolicy,
    private val agentPolicies: Map<String, ToolPolicy>
) {
    
    /**
     * 检查工具是否允许
     */
    fun checkPermission(
        agentName: String,
        toolName: String,
        params: Map<String, Any?>
    ): PermissionResult {
        val policy = agentPolicies[agentName] ?: defaultPolicy
        
        // 1. 检查黑名单
        if (toolName in policy.deny) {
            return PermissionResult.Denied("Tool '$toolName' is denied for agent '$agentName'")
        }
        
        // 2. 检查是否需要审批
        if (toolName in policy.requireApproval) {
            return PermissionResult.RequiresApproval(
                "Tool '$toolName' requires approval"
            )
        }
        
        // 3. 检查白名单（如果定义了）
        if (policy.allow.isNotEmpty() && toolName !in policy.allow) {
            return PermissionResult.Denied(
                "Tool '$toolName' is not in allowlist for agent '$agentName'"
            )
        }
        
        // 4. 检查路径限制
        if (policy.pathRestrictions.enabled) {
            val pathResult = checkPathRestrictions(toolName, params, policy.pathRestrictions)
            if (pathResult !is PermissionResult.Allowed) {
                return pathResult
            }
        }
        
        // 5. 检查命令限制
        if (toolName in setOf("bash", "shell", "exec")) {
            val cmdResult = checkCommandRestrictions(params, policy.commandRestrictions)
            if (cmdResult !is PermissionResult.Allowed) {
                return cmdResult
            }
        }
        
        return PermissionResult.Allowed
    }
    
    private fun checkPathRestrictions(
        toolName: String,
        params: Map<String, Any?>,
        restrictions: PathRestrictions
    ): PermissionResult {
        val path = params["path"] as? String ?: return PermissionResult.Allowed
        
        // 检查绝对路径是否在允许范围内
        if (restrictions.allowedRoots.isNotEmpty()) {
            val absolutePath = Path.of(path).toAbsolutePath()
            val allowed = restrictions.allowedRoots.any { root ->
                absolutePath.startsWith(Path.of(root).toAbsolutePath())
            }
            if (!allowed) {
                return PermissionResult.Denied(
                    "Path '$path' is outside allowed roots"
                )
            }
        }
        
        // 检查禁止的路径模式
        for (pattern in restrictions.deniedPatterns) {
            if (path.matches(Regex(pattern))) {
                return PermissionResult.Denied(
                    "Path '$path' matches denied pattern '$pattern'"
                )
            }
        }
        
        return PermissionResult.Allowed
    }
    
    private fun checkCommandRestrictions(
        params: Map<String, Any?>,
        restrictions: CommandRestrictions
    ): PermissionResult {
        val command = params["command"] as? String ?: return PermissionResult.Allowed
        
        // 检查危险命令
        for (pattern in restrictions.deniedPatterns) {
            if (command.contains(Regex(pattern, RegexOption.IGNORE_CASE))) {
                return PermissionResult.Denied(
                    "Command contains dangerous pattern: '$pattern'"
                )
            }
        }
        
        return PermissionResult.Allowed
    }
}

/**
 * 权限检查结果
 */
sealed class PermissionResult {
    object Allowed : PermissionResult()
    data class Denied(val reason: String) : PermissionResult()
    data class RequiresApproval(val reason: String) : PermissionResult()
}

/**
 * 路径限制
 */
data class PathRestrictions(
    val enabled: Boolean = true,
    val allowedRoots: List<String> = listOf("."),
    val deniedPatterns: List<String> = listOf(
        ".*\\.env.*",
        ".*credentials.*",
        ".*\\.ssh.*",
        ".*\\.aws.*"
    )
)

/**
 * 命令限制
 */
data class CommandRestrictions(
    val deniedPatterns: List<String> = listOf(
        "rm\\s+-rf\\s+/",
        "sudo\\s+rm",
        "mkfs",
        "dd\\s+if=",
        ":(){ :|:& };:",
        "curl.*\\|\\s*bash",
        "wget.*\\|\\s*sh"
    )
)
```

### 2.3 安全检查 Hook

```kotlin
/**
 * 安全检查 Hook 执行器
 */
class SafetyCheckExecutor : HookExecutor {
    
    private val dangerousPatterns = listOf(
        // 文件系统危险操作
        DangerousPattern(
            pattern = Regex("""rm\s+(-[rf]+\s+)+/(?!tmp)"""),
            description = "Recursive deletion of root paths"
        ),
        DangerousPattern(
            pattern = Regex("""chmod\s+777"""),
            description = "Setting world-writable permissions"
        ),
        DangerousPattern(
            pattern = Regex("""chown\s+.*:.*\s+/"""),
            description = "Changing ownership of root paths"
        ),
        
        // 网络危险操作
        DangerousPattern(
            pattern = Regex("""curl.*\|\s*(bash|sh)"""),
            description = "Executing downloaded scripts"
        ),
        DangerousPattern(
            pattern = Regex("""nc\s+-[el]"""),
            description = "Opening network listeners"
        ),
        
        // 敏感文件访问
        DangerousPattern(
            pattern = Regex("""/etc/(passwd|shadow|sudoers)"""),
            description = "Accessing system authentication files"
        ),
        DangerousPattern(
            pattern = Regex("""~?/\.ssh/(id_rsa|id_ed25519|known_hosts)"""),
            description = "Accessing SSH keys"
        )
    )
    
    private val sensitiveEnvVars = setOf(
        "API_KEY", "SECRET", "PASSWORD", "TOKEN",
        "PRIVATE_KEY", "AWS_", "ANTHROPIC_", "OPENAI_"
    )
    
    override suspend fun execute(context: HookContext): HookResult {
        val toolName = context.toolName ?: return HookResult.Continue
        val params = context.params ?: return HookResult.Continue
        
        // 检查命令类工具
        if (toolName in setOf("bash", "shell", "exec")) {
            val command = params["command"] as? String ?: return HookResult.Continue
            
            for (pattern in dangerousPatterns) {
                if (pattern.pattern.containsMatchIn(command)) {
                    return HookResult.Abort(
                        "⚠️ 安全警告: 检测到危险操作\n" +
                        "类型: ${pattern.description}\n" +
                        "命令: $command\n\n" +
                        "此操作已被阻止。如果确实需要执行，请获取用户明确授权。"
                    )
                }
            }
            
            // 检查环境变量泄露
            for (envVar in sensitiveEnvVars) {
                if (command.contains("\$$envVar") || command.contains("\${$envVar}")) {
                    return HookResult.Modify(context.with(
                        "warning" to "警告: 命令中包含敏感环境变量 $envVar"
                    ))
                }
            }
        }
        
        // 检查文件访问工具
        if (toolName in setOf("read", "write", "edit")) {
            val path = params["path"] as? String ?: return HookResult.Continue
            
            for (pattern in dangerousPatterns) {
                if (pattern.pattern.containsMatchIn(path)) {
                    return HookResult.Abort(
                        "⚠️ 安全警告: 尝试访问敏感文件\n" +
                        "类型: ${pattern.description}\n" +
                        "路径: $path"
                    )
                }
            }
        }
        
        return HookResult.Continue
    }
    
    data class DangerousPattern(
        val pattern: Regex,
        val description: String
    )
}
```

---

## 3. Elevated 模式

### 3.1 提权管理

```kotlin
/**
 * 提权模式管理
 * 参考 OpenClaw 的 elevated bash 设计
 */
class ElevatedModeManager(
    private val config: ElevatedConfig
) {
    
    data class ElevatedConfig(
        val enabled: Boolean = false,
        val allowlist: Set<String> = emptySet(),  // 允许使用提权的用户/会话
        val timeout: Duration = Duration.ofMinutes(30)
    )
    
    private val elevatedSessions = ConcurrentHashMap<String, ElevatedSession>()
    
    data class ElevatedSession(
        val sessionId: String,
        val enabledAt: Instant,
        val expiresAt: Instant
    )
    
    /**
     * 开启提权模式
     */
    fun enable(sessionId: String): Boolean {
        if (!config.enabled) return false
        if (sessionId !in config.allowlist) return false
        
        elevatedSessions[sessionId] = ElevatedSession(
            sessionId = sessionId,
            enabledAt = Instant.now(),
            expiresAt = Instant.now().plus(config.timeout)
        )
        
        return true
    }
    
    /**
     * 关闭提权模式
     */
    fun disable(sessionId: String) {
        elevatedSessions.remove(sessionId)
    }
    
    /**
     * 检查是否处于提权模式
     */
    fun isElevated(sessionId: String): Boolean {
        val session = elevatedSessions[sessionId] ?: return false
        
        if (Instant.now().isAfter(session.expiresAt)) {
            elevatedSessions.remove(sessionId)
            return false
        }
        
        return true
    }
    
    /**
     * 聊天命令处理
     */
    fun handleCommand(sessionId: String, command: String): String? {
        return when (command.lowercase()) {
            "/elevated on" -> {
                if (enable(sessionId)) {
                    "✅ Elevated mode enabled for ${config.timeout.toMinutes()} minutes"
                } else {
                    "❌ Elevated mode is not available for this session"
                }
            }
            "/elevated off" -> {
                disable(sessionId)
                "✅ Elevated mode disabled"
            }
            "/elevated status" -> {
                if (isElevated(sessionId)) {
                    val session = elevatedSessions[sessionId]!!
                    val remaining = Duration.between(Instant.now(), session.expiresAt)
                    "🔓 Elevated mode is ON (expires in ${remaining.toMinutes()} minutes)"
                } else {
                    "🔒 Elevated mode is OFF"
                }
            }
            else -> null
        }
    }
}
```

---

## 4. 审计日志

### 4.1 审计日志系统

```kotlin
/**
 * 审计日志
 */
class AuditLogger(
    private val logDir: Path,
    private val config: AuditConfig = AuditConfig()
) {
    
    data class AuditConfig(
        val enabled: Boolean = true,
        val logToolCalls: Boolean = true,
        val logLlmCalls: Boolean = true,
        val logDelegations: Boolean = true,
        val retentionDays: Int = 30
    )
    
    @Serializable
    data class AuditEvent(
        val timestamp: Long,
        val eventType: String,
        val sessionId: String,
        val agentName: String,
        val details: Map<String, String>,
        val outcome: String  // success, failure, blocked
    )
    
    private val logFile: Path = logDir.resolve("audit.jsonl")
    
    /**
     * 记录工具调用
     */
    fun logToolCall(
        sessionId: String,
        agentName: String,
        toolName: String,
        params: Map<String, Any?>,
        result: ToolResult
    ) {
        if (!config.enabled || !config.logToolCalls) return
        
        val event = AuditEvent(
            timestamp = System.currentTimeMillis(),
            eventType = "TOOL_CALL",
            sessionId = sessionId,
            agentName = agentName,
            details = mapOf(
                "tool" to toolName,
                "params" to Json.encodeToString(params),
                "resultType" to result::class.simpleName.orEmpty()
            ),
            outcome = when (result) {
                is ToolResult.Success -> "success"
                is ToolResult.Error -> "failure"
            }
        )
        
        appendLog(event)
    }
    
    /**
     * 记录安全事件
     */
    fun logSecurityEvent(
        sessionId: String,
        agentName: String,
        eventType: String,
        details: Map<String, String>,
        blocked: Boolean
    ) {
        val event = AuditEvent(
            timestamp = System.currentTimeMillis(),
            eventType = "SECURITY_$eventType",
            sessionId = sessionId,
            agentName = agentName,
            details = details,
            outcome = if (blocked) "blocked" else "allowed"
        )
        
        appendLog(event)
    }
    
    /**
     * 记录委托事件
     */
    fun logDelegation(
        sessionId: String,
        fromAgent: String,
        toAgent: String,
        task: String
    ) {
        if (!config.enabled || !config.logDelegations) return
        
        val event = AuditEvent(
            timestamp = System.currentTimeMillis(),
            eventType = "DELEGATION",
            sessionId = sessionId,
            agentName = fromAgent,
            details = mapOf(
                "toAgent" to toAgent,
                "task" to task.take(500)  // 截断长任务
            ),
            outcome = "success"
        )
        
        appendLog(event)
    }
    
    private fun appendLog(event: AuditEvent) {
        val line = Json.encodeToString(event)
        logFile.appendText(line + "\n")
    }
    
    /**
     * 清理过期日志
     */
    fun cleanup() {
        val cutoff = System.currentTimeMillis() - 
            (config.retentionDays * 24 * 60 * 60 * 1000L)
        
        // 读取所有行，过滤掉过期的
        val lines = logFile.readLines()
        val validLines = lines.filter { line ->
            try {
                val event = Json.decodeFromString<AuditEvent>(line)
                event.timestamp >= cutoff
            } catch (e: Exception) {
                false
            }
        }
        
        logFile.writeText(validLines.joinToString("\n"))
    }
}
```

---

## 5. 医生诊断工具

### 5.1 系统诊断

```kotlin
/**
 * 系统诊断工具
 * 参考 OpenClaw 的 doctor 命令
 */
class Doctor(
    private val config: OpusConfig,
    private val channelManager: ChannelManager,
    private val sessionManager: SessionManager
) {
    
    /**
     * 运行所有诊断
     */
    suspend fun diagnose(): DiagnosisReport {
        val checks = mutableListOf<DiagnosisCheck>()
        
        // 配置检查
        checks.addAll(checkConfig())
        
        // 渠道检查
        checks.addAll(checkChannels())
        
        // 安全检查
        checks.addAll(checkSecurity())
        
        // 依赖检查
        checks.addAll(checkDependencies())
        
        // 迁移检查
        checks.addAll(checkMigrations())
        
        return DiagnosisReport(
            timestamp = Instant.now(),
            checks = checks,
            overallStatus = if (checks.any { it.status == CheckStatus.ERROR }) {
                CheckStatus.ERROR
            } else if (checks.any { it.status == CheckStatus.WARNING }) {
                CheckStatus.WARNING
            } else {
                CheckStatus.OK
            }
        )
    }
    
    private fun checkConfig(): List<DiagnosisCheck> {
        val checks = mutableListOf<DiagnosisCheck>()
        
        // 检查 API Key
        if (config.llm.defaultProvider == "anthropic" && config.llm.anthropicApiKey.isNullOrEmpty()) {
            checks.add(DiagnosisCheck(
                name = "Anthropic API Key",
                status = CheckStatus.ERROR,
                message = "ANTHROPIC_API_KEY not set",
                suggestion = "Set ANTHROPIC_API_KEY environment variable or configure in everflow.yaml"
            ))
        } else {
            checks.add(DiagnosisCheck(
                name = "Anthropic API Key",
                status = CheckStatus.OK,
                message = "API key configured"
            ))
        }
        
        return checks
    }
    
    private suspend fun checkChannels(): List<DiagnosisCheck> {
        val checks = mutableListOf<DiagnosisCheck>()
        
        for ((name, channel) in channelManager.getAll()) {
            val status = channel.healthCheck()
            checks.add(DiagnosisCheck(
                name = "Channel: $name",
                status = if (status.healthy) CheckStatus.OK else CheckStatus.ERROR,
                message = status.message
            ))
        }
        
        return checks
    }
    
    private fun checkSecurity(): List<DiagnosisCheck> {
        val checks = mutableListOf<DiagnosisCheck>()
        
        // 检查 DM 策略
        config.channels.forEach { (name, channelConfig) ->
            if (channelConfig.dm.policy == DmPolicy.OPEN) {
                checks.add(DiagnosisCheck(
                    name = "DM Policy: $name",
                    status = CheckStatus.WARNING,
                    message = "DM policy is set to 'open'",
                    suggestion = "Consider using 'pairing' or 'allowlist' for better security"
                ))
            }
        }
        
        // 检查 elevated 模式
        if (config.elevated.enabled && config.elevated.allowlist.isEmpty()) {
            checks.add(DiagnosisCheck(
                name = "Elevated Mode",
                status = CheckStatus.WARNING,
                message = "Elevated mode enabled but allowlist is empty",
                suggestion = "Add specific sessions/users to the allowlist"
            ))
        }
        
        return checks
    }
    
    private fun checkDependencies(): List<DiagnosisCheck> {
        val checks = mutableListOf<DiagnosisCheck>()
        
        // 检查必要的外部工具
        val requiredTools = mapOf(
            "git" to "Version control",
            "docker" to "Sandbox execution (optional)"
        )
        
        for ((tool, description) in requiredTools) {
            val process = try {
                ProcessBuilder("which", tool).start()
            } catch (e: Exception) {
                null
            }
            
            if (process?.waitFor() == 0) {
                checks.add(DiagnosisCheck(
                    name = "Tool: $tool",
                    status = CheckStatus.OK,
                    message = "$description - available"
                ))
            } else {
                checks.add(DiagnosisCheck(
                    name = "Tool: $tool",
                    status = if (tool == "docker") CheckStatus.WARNING else CheckStatus.ERROR,
                    message = "$description - not found",
                    suggestion = "Install $tool for full functionality"
                ))
            }
        }
        
        return checks
    }
    
    private fun checkMigrations(): List<DiagnosisCheck> {
        // 检查是否有待处理的迁移
        return emptyList()
    }
}

/**
 * 诊断检查结果
 */
data class DiagnosisCheck(
    val name: String,
    val status: CheckStatus,
    val message: String,
    val suggestion: String? = null
)

enum class CheckStatus {
    OK,
    WARNING,
    ERROR
}

data class DiagnosisReport(
    val timestamp: Instant,
    val checks: List<DiagnosisCheck>,
    val overallStatus: CheckStatus
)
```

---

这部分补充了完整的 Hook 系统、安全机制（沙箱、策略执行、安全检查）、提权管理、审计日志和诊断工具，确保系统的安全性和可维护性。
