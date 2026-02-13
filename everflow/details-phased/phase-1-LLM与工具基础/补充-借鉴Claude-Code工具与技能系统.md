# 补充 - 借鉴 Claude Code 工具与技能系统

> 深度研究 [Claude Code](https://github.com/anthropics/claude-code) 后提炼的工具/技能/MCP 设计优秀实践
> 聚焦：工具权限语法、技能热重载、MCP 延迟发现、工具输出管理

---

## 1. 工具权限语法系统（通配符模式）

Claude Code 最出色的设计之一是**通配符权限语法**，允许精细控制每个工具的使用范围：

### 1.1 权限规则语法

```
规则格式：ToolName(ArgumentPattern)

示例：
  Bash(npm install)        ← 只允许 npm install
  Bash(npm *)              ← 允许所有 npm 命令
  Bash(git * main)         ← 允许包含 main 的 git 命令
  Bash(* --force)          ← 允许任何带 --force 的命令
  Write(*.md)              ← 只允许写 Markdown 文件
  Write(docs/*)            ← 只允许写 docs 目录
  Read(src/*)              ← 只允许读 src 目录
  mcp__server__*           ← 允许某 MCP 服务的所有工具
  Task(code-reviewer)      ← 允许特定 Agent 委托
```

### 1.2 三级权限决策

```kotlin
/**
 * 借鉴 Claude Code 的三级权限模型
 * 增强 Everflow 的 ToolPolicy
 */
enum class PermissionDecision {
    /** 允许执行，无需确认 */
    ALLOW,
    
    /** 需要用户确认 */
    ASK,
    
    /** 拒绝执行 */
    DENY
}

/**
 * 通配符权限规则
 */
data class PermissionRule(
    /** 工具名称，如 "Bash", "Write", "Read" */
    val toolName: String,
    
    /** 参数模式，支持 * 通配符 */
    val argumentPattern: String? = null,
    
    /** 权限决策 */
    val decision: PermissionDecision
) {
    /**
     * 匹配检查
     * 亮点：支持通配符在任意位置
     */
    fun matches(tool: String, argument: String?): Boolean {
        if (tool != toolName) return false
        if (argumentPattern == null) return true
        if (argument == null) return false
        
        return globMatch(argumentPattern, argument)
    }
}

/**
 * 复合命令安全检查
 * Claude Code 会阻止 &&、||、;、| 等命令注入
 */
class CompoundCommandBlocker {
    private val dangerousOperators = setOf("&&", "||", ";", "|")
    
    fun check(command: String): PermissionDecision {
        // Shell glob 模式保留：ls *.txt、for f in *.png
        // 但阻止命令链接
        if (dangerousOperators.any { command.contains(it) }) {
            return PermissionDecision.DENY
        }
        return PermissionDecision.ALLOW
    }
}
```

### 1.3 对 Everflow 的增强建议

| 当前 Everflow | Claude Code 做法 | 建议 |
|--------------|-----------------|------|
| `ToolPolicy` 黑白名单 | `ToolName(Pattern)` 通配符语法 | 增加参数级通配符权限 |
| 手动审批 | allow/ask/deny 三级 + "永远允许"建议 | 增加 ASK 级别和记忆功能 |
| 无命令注入防护 | 阻止 `&&` `\|\|` `;` `\|` | 增加复合命令检测 |
| Agent 级策略 | 权限目标选择器（项目/全局/团队/会话） | 增加权限作用域 |

---

## 2. 技能系统（Frontmatter 驱动 + 热重载）

Claude Code 的技能系统通过 **Frontmatter 元数据 + Markdown 内容** 定义，支持热重载：

### 2.1 技能文件格式

```yaml
# ~/.claude/skills/code-review/SKILL.md
---
# === Frontmatter 配置 ===
context: fork              # 在独立子 Agent 中执行（不污染主线程）
agent: haiku               # 使用的模型
allowed-tools:             # 工具限制
  - Read
  - Write
  - Bash(npm test)         # 只允许 npm test
skills:                    # 依赖的其他技能
  - helper-skill
hooks:                     # 生命周期钩子
  - type: PreToolUse
    tool: Bash
    command: ./validate.sh  # 执行前先验证
---

# Code Review 技能

你是一个代码审查专家。请按以下标准审查代码...
```

### 2.2 技能发现与热重载

```kotlin
/**
 * 借鉴 Claude Code 的技能发现机制
 * 三级技能发现 + 热重载
 */
class SkillDiscoveryService {
    
    /**
     * 技能发现路径（自动递归子目录）
     */
    private val discoveryPaths = listOf(
        "~/.everflow/skills/",      // 用户全局技能
        ".everflow/skills/",        // 项目技能
        // 嵌套目录自动发现
    )
    
    /**
     * 文件监听 — 热重载
     * Claude Code 亮点：技能文件修改后立即可用，无需重启
     */
    private val watcher = FileWatcher(discoveryPaths) { event ->
        when (event.type) {
            CREATED, MODIFIED -> reloadSkill(event.path)
            DELETED -> unloadSkill(event.path)
        }
    }
    
    /**
     * 解析技能文件
     * Frontmatter + Markdown body
     */
    fun parseSkill(path: Path): Skill {
        val content = path.readText()
        val (frontmatter, body) = parseFrontmatter(content)
        
        return Skill(
            name = path.nameWithoutExtension,
            context = frontmatter.context ?: "main",  // main 或 fork
            agent = frontmatter.agent,                 // 模型覆盖
            allowedTools = frontmatter.allowedTools,    // 工具限制
            hooks = frontmatter.hooks,                 // 钩子配置
            dependencies = frontmatter.skills,          // 依赖技能
            content = body                              // Markdown 内容
        )
    }
}
```

### 2.3 技能执行上下文

```
关键设计：context: fork
┌───────────────────────┐
│    Main Agent Thread   │
│  （主对话线程）          │
│                        │
│  用户: "审查这段代码"    │
│    │                   │
│    ├─→ 检测到匹配技能    │
│    │   context: fork   │
│    │                   │
│    │   ┌──────────────────────┐
│    │   │  Forked Subagent     │
│    │   │  • 独立上下文窗口     │
│    │   │  • 工具限制生效       │
│    │   │  • 使用 haiku 模型   │
│    │   │  • 执行完毕返回结果   │
│    │   └──────────────────────┘
│    │                   │
│    ←── 收到审查结果      │
└───────────────────────┘
```

**核心价值**：`context: fork` 确保技能在隔离环境中执行，避免探索性/实验性任务污染主线程上下文。

---

## 3. MCP 延迟发现机制（MCPSearch）

Claude Code 最创新的设计之一是 **MCP 工具的延迟发现**（Deferred Discovery）：

### 3.1 问题与解决

```
问题：
当接入多个 MCP 服务器时，所有工具描述会占用大量上下文窗口
例如：20 个 MCP 服务器 × 平均 5 个工具 = 100 个工具描述
可能占用 10%+ 的上下文窗口

Claude Code 的解决方案：
┌─────────────────────────────────────────────┐
│  启动时评估每个 MCP 服务器的工具描述大小        │
│                                              │
│  if (描述大小 < 上下文窗口的 10%) {            │
│    → Upfront Discovery（预加载所有工具描述）    │
│  } else {                                    │
│    → Deferred Discovery（延迟发现）            │
│    → 只注册 MCPSearch 工具                     │
│    → 需要时通过搜索查询按需加载                 │
│  }                                           │
│                                              │
│  支持 auto:N 语法手动设置阈值                   │
│  例如 auto:5 = 超过 5% 上下文时延迟            │
└─────────────────────────────────────────────┘
```

### 3.2 实现参考

```kotlin
/**
 * 借鉴 Claude Code 的 MCP 延迟发现机制
 * 适用于 Everflow 的外部工具集成
 */
class DeferredToolDiscovery(
    private val contextWindowSize: Int,
    private val autoThresholdPercent: Int = 10
) {
    
    sealed class DiscoveryMode {
        /** 预加载所有工具描述到上下文 */
        object Upfront : DiscoveryMode()
        
        /** 延迟发现 — 通过搜索按需加载 */
        data class Deferred(val searchTool: ToolDefinition) : DiscoveryMode()
    }
    
    /**
     * 决定工具发现模式
     */
    fun determineMode(tools: List<ToolDefinition>): DiscoveryMode {
        val totalDescriptionTokens = tools.sumOf { estimateTokens(it.description) }
        val threshold = contextWindowSize * autoThresholdPercent / 100
        
        return if (totalDescriptionTokens < threshold) {
            DiscoveryMode.Upfront
        } else {
            // 创建搜索工具，代替直接暴露所有工具
            val searchTool = ToolDefinition(
                name = "ToolSearch",
                description = "Search for available external tools by keyword",
                parameters = mapOf("query" to "Search query for tool discovery")
            )
            DiscoveryMode.Deferred(searchTool)
        }
    }
    
    /**
     * 按需搜索工具
     */
    fun searchTools(query: String, allTools: List<ToolDefinition>): List<ToolDefinition> {
        return allTools.filter { tool ->
            tool.name.contains(query, ignoreCase = true) ||
            tool.description.contains(query, ignoreCase = true)
        }
    }
}
```

### 3.3 `list_changed` 动态更新

```kotlin
/**
 * MCP 服务器可动态更新工具列表
 * 无需重新连接，通过通知机制实现
 */
interface McpServerListener {
    /** 工具列表变更通知 */
    fun onListChanged(server: McpServer, updatedTools: List<ToolDefinition>)
    
    /** 提示模板变更 */
    fun onPromptsChanged(server: McpServer, updatedPrompts: List<PromptTemplate>)
    
    /** 资源变更 */
    fun onResourcesChanged(server: McpServer, updatedResources: List<Resource>)
}
```

---

## 4. 工具输出管理（智能截断与持久化）

Claude Code 对工具输出有精细的管理策略：

### 4.1 输出截断策略

```kotlin
/**
 * 借鉴 Claude Code 的工具输出管理
 * 基于上下文窗口动态截断
 */
class ToolOutputManager(
    private val contextTracker: ContextWindowTracker
) {
    
    /**
     * 智能截断策略
     * Claude Code 规则：
     * - grep 输出：保持 50% 余量，上限 50k token
     * - 大文件输出：保存到磁盘，返回文件引用
     * - 工具输出按类型分级截断
     */
    fun processOutput(toolName: String, output: String): ProcessedOutput {
        val contextRemaining = contextTracker.remainingTokens()
        val maxTokens = minOf(
            contextRemaining / 2,  // 保持 50% 余量
            50_000                 // 上限 50k
        )
        
        val outputTokens = estimateTokens(output)
        
        return when {
            // 输出在限制内 — 直接返回
            outputTokens <= maxTokens -> ProcessedOutput.Inline(output)
            
            // 超出限制 — 保存到磁盘，返回引用
            outputTokens > maxTokens * 2 -> {
                val filePath = saveToTemp(output)
                ProcessedOutput.FileReference(
                    summary = truncate(output, maxTokens / 2),
                    filePath = filePath,
                    totalTokens = outputTokens
                )
            }
            
            // 中等大小 — 智能截断
            else -> ProcessedOutput.Truncated(
                content = truncate(output, maxTokens),
                truncatedTokens = outputTokens - maxTokens
            )
        }
    }
}
```

---

## 5. 内置工具集（丰富且专业化）

Claude Code 的内置工具集设计值得参考：

| 工具名 | 功能 | 亮点设计 |
|--------|------|---------|
| **Read** | 文件/PDF 读取 | 支持 `pages: "1-5"` 分页读取 PDF |
| **Write** | 文件创建/修改 | 修改前显示 diff 预览 |
| **Edit** | 内联文件编辑 | 精确的行级替换 |
| **Bash** | Shell 命令执行 | 沙箱模式 + 权限通配符 |
| **Glob** | 文件模式搜索 | 基于 glob 模式的快速搜索 |
| **Grep** | 内容搜索 | 基于 ripgrep 的高性能搜索 |
| **LSP** | 代码智能 | go-to-definition、find-references、hover |
| **Task** | 子 Agent 生成 | 独立上下文、模型/工具限制 |
| **TaskUpdate** | 状态报告 | 子 Agent 向主线程报告进度 |
| **TaskOutputTool** | 结果交付 | 子 Agent 返回最终结果 |
| **TaskStop** | 终止子 Agent | 取消后台任务 |
| **AskUserQuestion** | 用户交互 | 多步骤问题流 + 多选 |
| **MCPSearch** | MCP 工具搜索 | 延迟发现，按需加载 |

### 5.1 对 Everflow 的启示

```kotlin
/**
 * 借鉴 Claude Code 增强 Everflow 的内置工具
 */

// 1. TaskUpdate — 子 Agent 实时状态报告
// Everflow 当前缺少子 Agent 的进度反馈机制
interface TaskUpdateTool {
    fun reportProgress(taskId: String, status: String, progress: Double)
}

// 2. MCPSearch — 延迟工具发现
// Everflow 可在 ToolRegistry 中增加搜索能力
interface ToolSearchTool {
    fun search(query: String): List<ToolDefinition>
}

// 3. AskUserQuestion — 结构化用户交互
// Everflow 可增加多步骤问题工具
interface AskUserTool {
    fun ask(question: String, options: List<String>? = null): String
    fun askMultiSelect(question: String, options: List<String>): List<String>
}
```

---

## 6. 总结：Phase 1 可借鉴的核心优秀点

| # | Claude Code 优秀设计 | 重要程度 | Everflow 行动建议 |
|---|---------------------|---------|------------------|
| 1 | 通配符权限语法 `ToolName(Pattern)` | ⭐⭐⭐⭐⭐ | 增强 ToolPolicy 支持参数级通配符 |
| 2 | 技能热重载 + Frontmatter 驱动 | ⭐⭐⭐⭐⭐ | 已有类似设计，增加文件监听热重载 |
| 3 | MCP 延迟发现（MCPSearch） | ⭐⭐⭐⭐ | 增加 DeferredToolDiscovery 机制 |
| 4 | `context: fork` 隔离执行 | ⭐⭐⭐⭐⭐ | 技能/任务支持 fork 独立上下文 |
| 5 | 基于上下文窗口的输出截断 | ⭐⭐⭐⭐ | ToolOutputManager 动态截断策略 |
| 6 | 工具输出磁盘持久化 | ⭐⭐⭐ | 大输出保存文件 + 返回引用 |
| 7 | TaskUpdate/TaskOutput 工具 | ⭐⭐⭐⭐ | 增加子 Agent 状态报告工具 |
| 8 | 复合命令注入防护 | ⭐⭐⭐⭐ | Bash 工具增加 `&&` `||` `;` 检测 |

---

> 数据来源：[Claude Code GitHub](https://github.com/anthropics/claude-code) 深度分析，DeepWiki Core Systems 文档
