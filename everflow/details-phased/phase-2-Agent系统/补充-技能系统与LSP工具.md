# 补充 - 技能系统与 LSP 工具

> Agent 技能标准、LSP 工具集成、AST-Grep、上下文注入

## 1. 技能系统 (Skills)

### 1.1 技能定义

技能是专业化的工作流，内嵌 MCP 服务器和详细指令。每个技能以目录形式存在，包含一个 `SKILL.md` 文件。

**Skill 数据模型：**

| 字段 | 类型 | 说明 |
|------|------|------|
| name | string | 技能名称（目录名） |
| displayName | string | 显示名称 |
| description | string | 技能描述 |
| triggers | list\<string\> | 触发关键词 |
| instructions | string | 技能指令（Markdown 正文） |
| mcpServers | map\<string, McpServerConfig\> | 内嵌 MCP 服务器配置 |
| alwaysLoad | bool | 是否始终加载 |

**SKILL.md 格式：**

```markdown
---
name: "Playwright 浏览器自动化"
description: "必须用于任何浏览器相关任务"
triggers:
  - browser
  - 浏览器
  - screenshot
  - 截图
mcp:
  playwright:
    command: npx
    args: ["@playwright/mcp@latest"]
alwaysLoad: false
---

# Playwright 浏览器自动化技能

## 你是什么
你是一个浏览器自动化专家...

## 可用工具
- browser_navigate: 导航到 URL
- browser_click: 点击元素
...
```

### 1.2 SkillRegistry - 技能注册表

**行为契约：**

| 方法 | 输入 | 输出 | 说明 |
|------|------|------|------|
| `get` | name | Skill? | 按名称获取 |
| `findByTrigger` | text | list\<Skill\> | 按触发词匹配 |
| `getAlwaysLoaded` | - | list\<Skill\> | 获取始终加载的技能 |

**加载优先级：**

```
1. 内置技能（hardcoded）
2. 用户技能目录（~/.everflow/skills/）
3. 项目技能目录（.everflow/skills/）
```

**SKILL.md 解析流程：**

```
function parseSkillMd(file):
    content = file.readText()
    frontmatter = extractYamlFrontmatter(content)
    instructions = extractBodyAfterFrontmatter(content)

    return Skill{
        name: file.parentDir.name,
        displayName: frontmatter.name,
        description: frontmatter.description,
        triggers: frontmatter.triggers,
        instructions: instructions,
        mcpServers: frontmatter.mcp,
        alwaysLoad: frontmatter.alwaysLoad
    }
```

### 1.3 内置技能

#### Playwright - 浏览器自动化

| 属性 | 值 |
|------|-----|
| 触发词 | browser, 浏览器, screenshot, 截图, web test, 网页测试, scrape, 抓取 |
| MCP | `npx @playwright/mcp@latest` |
| 用途 | 网页测试、截图、表单填写、数据抓取 |

#### Git Master - 版本控制专家

| 属性 | 值 |
|------|-----|
| 触发词 | commit, 提交, rebase, squash, git blame, git log |
| MCP | 无（使用内置 bash 工具） |

三种专业化模式：
- **Commit Architect** - 原子提交、依赖排序、风格检测
- **Rebase Surgeon** - 历史重写、冲突解决、分支清理
- **History Archaeologist** - blame、bisect、变更考古

默认多提交规则：
```
3+ 文件变更 → 至少 2 个提交
5+ 文件变更 → 至少 3 个提交
10+ 文件变更 → 至少 5 个提交
```

#### Frontend UI/UX - 前端设计师

| 属性 | 值 |
|------|-----|
| 触发词 | ui, ux, design, 设计, frontend, 前端, styling, 样式 |
| MCP | 无 |
| 用途 | 即使没有设计稿也能打造惊艳的 UI/UX |

---

## 2. LSP 工具集成

### 2.1 LSP 工具集

为 Agent 提供 IDE 级别的代码理解能力。

| 工具名 | 说明 | 核心参数 |
|--------|------|----------|
| `lsp_diagnostics` | 获取文件的错误和警告 | path |
| `lsp_prepare_rename` | 验证重命名是否可行 | path, line, character |
| `lsp_rename` | 在整个工作区重命名符号 | path, line, character, newName |
| `lsp_goto_definition` | 跳转到符号定义位置 | path, line, character |
| `lsp_find_references` | 查找符号在整个工作区的使用 | path, line, character |
| `lsp_symbols` | 获取文件大纲或搜索工作区符号 | path?, query? |
| `lsp_code_action` | 获取可用的快速修复/重构 | path, startLine, endLine |

### 2.2 LspClient 行为契约

| 方法 | 输入 | 输出 | 说明 |
|------|------|------|------|
| `getServer` | languageId | LanguageServerConnection | 获取/启动语言服务器 |
| `getDiagnostics` | path | list\<Diagnostic\> | 获取诊断信息 |
| `rename` | path, position, newName | WorkspaceEdit | 重命名 |
| `gotoDefinition` | path, position | list\<Location\> | 跳转定义 |
| `findReferences` | path, position | list\<Location\> | 查找引用 |

**语言检测（按文件扩展名）：**

| 扩展名 | 语言 ID | 推荐语言服务器 |
|--------|---------|---------------|
| .kt, .kts | kotlin | kotlin-language-server |
| .java | java | jdtls |
| .ts, .tsx | typescript | typescript-language-server |
| .js, .jsx | javascript | typescript-language-server |
| .py | python | pylsp / pyright |
| .go | go | gopls |
| .rs | rust | rust-analyzer |

**LSP 配置示例：**

```yaml
# everflow.yaml
lsp:
  workspaceRoot: /path/to/project
  servers:
    kotlin:
      command: ["kotlin-language-server"]
    typescript:
      command: ["typescript-language-server", "--stdio"]
    python:
      command: ["pylsp"]
```

> **实现提示**：LSP 协议本身是语言无关的（JSON-RPC over stdio）。可使用各语言的 LSP 客户端库：
> - **JVM** → Eclipse LSP4J
> - **Go** → go-lsp
> - **Node.js** → vscode-languageclient
> - **Python** → pygls
> - **Rust** → tower-lsp

---

## 3. AST-Grep 工具

AST 感知的代码模式搜索和替换，支持 25+ 种语言。

### 3.1 工具定义

| 工具名 | 说明 | 核心参数 |
|--------|------|----------|
| `ast_grep_search` | AST 感知搜索 | pattern, language?, path? |
| `ast_grep_replace` | AST 感知替换 | pattern, replacement, language?, path?, dryRun? |

### 3.2 搜索模式语法

AST-Grep 使用 `$VAR` 作为通配符匹配 AST 节点：

```
# 搜索所有 console.log 调用
pattern: "console.log($MSG)"

# 搜索所有 if-else 块
pattern: "if ($COND) { $BODY } else { $ELSE }"

# 搜索所有空 catch 块
pattern: "catch ($ERR) { }"
```

### 3.3 执行方式

底层调用 `sg`（ast-grep）CLI：

```
sg --pattern <pattern> [--lang <language>] [--json] <path>
```

**搜索结果格式：**

| 字段 | 类型 | 说明 |
|------|------|------|
| file | string | 文件路径 |
| range | {start: {line, column}, end: {line, column}} | 匹配范围 |
| text | string | 匹配的文本 |
| metaVariables | map | 通配符捕获的内容 |

---

## 4. 上下文注入系统

### 4.1 目录 AGENTS.md 注入

**Hook 名称**：`directory-agents-injector`
**触发时机**：`POST_TOOL_USE`（读取文件后）

**行为：** 当 Agent 读取文件时，自动注入从文件目录到项目根路径上所有 `AGENTS.md` 的内容。

**注入流程：**

```
function onFileRead(filePath):
    agentsMdFiles = []
    current = filePath.parentDir

    while current is not null:
        agentsMd = current / "AGENTS.md"
        if agentsMd exists:
            agentsMdFiles.add(agentsMd)
        if isProjectRoot(current):
            break
        current = current.parent

    // 从项目根到文件目录的顺序注入
    return reversed(agentsMdFiles)
```

**项目根判断**：存在 `.git/` 或 `package.json` 或 `pom.xml` 或 `build.gradle.kts` 或 `go.mod`。

### 4.2 条件规则注入

**Hook 名称**：`rules-injector`
**触发时机**：`POST_TOOL_USE`（读/写文件后）

**行为**：根据文件路径匹配规则文件（`.everflow/rules/` 下的 `.md` 文件），注入匹配的规则。

**规则格式（带 frontmatter 的 Markdown）：**

```markdown
---
globs: ["*.kt", "*.java"]
alwaysApply: false
description: "JVM 编码规范"
---

# JVM 编码规范
- 类名使用 PascalCase
- 方法名使用 camelCase
...
```

**匹配逻辑：**

```
function findMatchingRules(filePath):
    rules = loadAllRules()

    return rules.filter(rule →
        rule.alwaysApply OR
        rule.globs.any(glob → matchGlob(glob, filePath))
    )
```

**规则搜索路径：**

```
1. 项目规则: <projectRoot>/.everflow/rules/*.md
2. 用户规则: ~/.everflow/rules/*.md
```

---

## 5. 会话工具

为 Agent 提供会话管理能力的工具集。

| 工具名 | 说明 | 核心参数 |
|--------|------|----------|
| `session_list` | 列出所有活跃会话 | limit? |
| `session_read` | 读取会话消息历史 | sessionId, limit? |
| `session_search` | 在会话消息中全文搜索 | query, sessionId? |
| `session_info` | 获取会话元数据和统计 | sessionId |

---

## 6. 交互式终端工具

### 6.1 Tmux 集成

基于 Tmux 的交互式终端管理，支持 TUI 应用（vim、htop、pudb 等）。

| 工具名 | 说明 |
|--------|------|
| `interactive_bash` | 执行 tmux 子命令 |

**参数**：`tmux_command` - Tmux 子命令字符串（不含 `tmux` 前缀）

**常见用法：**

| 操作 | 命令 |
|------|------|
| 创建会话 | `new-session -d -s dev-app` |
| 发送按键 | `send-keys -t dev-app 'vim main.py' Enter` |
| 捕获输出 | `capture-pane -p -t dev-app` |
| 列出会话 | `list-sessions` |
| 关闭会话 | `kill-session -t dev-app` |

> **实现提示**：底层通过 `bash -c "tmux <command>"` 执行。tmux 是标准 Unix 工具，无语言依赖。

---

## 7. 快速验证

### 7.1 技能系统验证

```
Step 1 - SKILL.md 解析:
  创建一个测试 SKILL.md 文件
  解析 frontmatter → 验证所有字段正确提取
  提取 body → 验证 instructions 内容

Step 2 - 触发词匹配:
  注册 playwright 技能（触发词: browser, 截图）
  findByTrigger("帮我截图") → 返回 [playwright]
  findByTrigger("写代码") → 返回 []

Step 3 - MCP 服务器启动（可选）:
  加载 playwright 技能
  启动内嵌 MCP 服务器 → 验证进程存活
  发送一个 tool_call → 验证响应
```

### 7.2 LSP 工具验证

```
Step 1 - 无 LSP 验证（Mock）:
  Mock 一个 getDiagnostics 返回固定错误列表
  验证工具调用格式和输出格式

Step 2 - 真实 LSP 集成:
  启动 typescript-language-server（最容易安装）
  打开一个 .ts 文件 → getDiagnostics
  验证返回的错误与 IDE 中看到的一致
```

### 7.3 上下文注入验证

```
Step 1 - AGENTS.md 注入:
  创建目录结构:
    project/AGENTS.md          → "全局规则"
    project/src/AGENTS.md      → "src 规则"
    project/src/utils/main.ts  → 目标文件

  读取 main.ts → 验证注入内容包含两个 AGENTS.md

Step 2 - 规则匹配:
  创建规则文件（globs: ["*.kt"]）
  读取 Test.kt → 验证规则被注入
  读取 Test.py → 验证规则未被注入
```
