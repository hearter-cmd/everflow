# 补充 - CLI 设计

> Everflow 命令行接口设计规范

## 1. 概述

Everflow CLI 是系统的主要交互入口之一，提供：
- 引擎启停和状态管理
- 任务提交和查询
- Agent 会话交互
- 配置管理
- 开发调试工具

---

## 2. 命令结构

### 2.1 总体设计

```
everflow <command> [subcommand] [options] [arguments]

全局选项：
  --config, -c    配置文件路径（默认 ./everflow.yaml）
  --profile, -p   环境配置（dev/test/prod）
  --verbose, -v   详细输出
  --quiet, -q     静默模式
  --json          JSON 格式输出
  --no-color      禁用彩色输出
  --lang          语言设置（zh-CN/en-US/ja-JP）
  --help, -h      帮助信息
  --version       版本信息
```

### 2.2 命令分类

```
everflow/
├── start          # 启动引擎
├── stop           # 停止引擎
├── status         # 查看状态
├── run            # 一次性执行任务
│
├── agent/         # Agent 管理
│   ├── list       # 列出 Agent
│   ├── info       # Agent 详情
│   └── chat       # 交互式对话
│
├── task/          # 任务管理
│   ├── submit     # 提交任务
│   ├── list       # 列出任务
│   ├── status     # 任务状态
│   ├── cancel     # 取消任务
│   ├── retry      # 重试任务
│   └── logs       # 任务日志
│
├── session/       # 会话管理
│   ├── list       # 列出会话
│   ├── attach     # 附加到会话
│   ├── kill       # 终止会话
│   └── export     # 导出会话
│
├── workflow/      # 工作流管理
│   ├── list       # 列出工作流
│   ├── run        # 执行工作流
│   ├── status     # 工作流状态
│   └── cancel     # 取消工作流
│
├── cron/          # 定时任务
│   ├── list       # 列出定时任务
│   ├── add        # 添加定时任务
│   ├── remove     # 移除定时任务
│   ├── enable     # 启用
│   ├── disable    # 禁用
│   └── trigger    # 手动触发
│
├── memory/        # 记忆管理
│   ├── search     # 搜索记忆
│   ├── export     # 导出记忆
│   ├── import     # 导入记忆
│   └── cleanup    # 清理过期
│
├── config/        # 配置管理
│   ├── show       # 显示配置
│   ├── set        # 设置配置项
│   ├── get        # 获取配置项
│   └── validate   # 验证配置
│
├── tool/          # 工具管理
│   ├── list       # 列出工具
│   ├── info       # 工具详情
│   ├── test       # 测试工具
│   └── mcp        # MCP 服务器管理
│
├── docs/          # 文档生成
│   ├── api        # 生成 API 文档
│   ├── openapi    # 生成 OpenAPI Spec
│   └── serve      # 启动文档服务
│
├── dev/           # 开发工具
│   ├── repl       # 交互式 REPL
│   ├── debug      # 调试模式
│   ├── trace      # 链路追踪
│   └── profile    # 性能分析
│
└── plugin/        # 插件管理
    ├── list       # 列出插件
    ├── install    # 安装插件
    ├── uninstall  # 卸载插件
    └── update     # 更新插件
```

---

## 3. 核心命令详解

### 3.1 引擎启停

```bash
# 启动引擎（前台）
everflow start

# 启动引擎（后台守护进程）
everflow start --daemon
everflow start -d

# 启动时指定配置
everflow start --config /path/to/config.yaml
everflow start -c ./everflow.prod.yaml

# 指定端口
everflow start --port 8080

# 停止引擎
everflow stop

# 强制停止
everflow stop --force

# 优雅停止（等待任务完成）
everflow stop --graceful --timeout 60

# 查看状态
everflow status

# JSON 格式状态
everflow status --json
```

**状态输出示例：**
```
Everflow Engine Status
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
  Status:      Running ✓
  PID:         12345
  Uptime:      2d 5h 30m
  Version:     1.0.0

  Agents:      5 registered, 3 active
  Tasks:       12 pending, 3 running, 156 completed
  Sessions:    3 active
  Memory:      256 MB used

  LLM:
    Provider:  anthropic (claude-sonnet-4)
    Calls:     1,234 today
    Tokens:    45,678 in / 23,456 out

  Scheduler:   Enabled (12 jobs)
  Next Run:    in 5 minutes (daily-report)
━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━
```

### 3.2 一次性任务执行

```bash
# 简单任务
everflow run "分析这个代码库的架构"

# 指定 Agent
everflow run --agent developer "修复 src/main.kt 中的 bug"

# 指定模型
everflow run --model claude-opus-4 "设计一个缓存系统"

# 从文件读取任务
everflow run --file task.md

# 带上下文
everflow run --context "项目是一个电商系统" "添加购物车功能"

# 超时设置
everflow run --timeout 30m "执行长任务"

# 输出到文件
everflow run "生成报告" --output report.md

# 流式输出
everflow run --stream "实时分析日志"
```

### 3.3 Agent 交互

```bash
# 列出所有 Agent
everflow agent list

# Agent 详情
everflow agent info developer

# 交互式对话
everflow agent chat developer
everflow agent chat sisyphus --context "项目背景..."

# 对话选项
everflow agent chat developer \
  --system "你是一个 Kotlin 专家" \
  --temperature 0.7 \
  --max-tokens 4096
```

**交互式对话界面：**
```
┌─────────────────────────────────────────────────────────────┐
│  Everflow Chat - Developer Agent                            │
│  Model: claude-sonnet-4  |  Session: sess_abc123            │
├─────────────────────────────────────────────────────────────┤
│                                                             │
│  You: 帮我分析这段代码的性能问题                              │
│                                                             │
│  Developer: 好的，请提供代码或文件路径...                     │
│                                                             │
│  You: @src/service/UserService.kt                           │
│                                                             │
│  Developer: 我发现以下性能问题：                              │
│  1. N+1 查询问题在第 45 行...                                │
│  2. 缺少缓存在第 67 行...                                    │
│                                                             │
├─────────────────────────────────────────────────────────────┤
│  Commands: /exit /clear /save /tools /model /help           │
│  Input: █                                                   │
└─────────────────────────────────────────────────────────────┘
```

### 3.4 任务管理

```bash
# 提交任务
everflow task submit "实现用户认证模块"
everflow task submit --agent developer --priority high "紧急修复"

# 列出任务
everflow task list
everflow task list --status running
everflow task list --agent developer --limit 20

# 任务状态
everflow task status task_abc123

# 取消任务
everflow task cancel task_abc123
everflow task cancel --all-pending  # 取消所有待执行

# 重试任务
everflow task retry task_abc123

# 查看日志
everflow task logs task_abc123
everflow task logs task_abc123 --follow  # 实时跟踪
everflow task logs task_abc123 --tail 100
```

### 3.5 定时任务

```bash
# 列出定时任务
everflow cron list

# 添加定时任务 - 执行命令
everflow cron add "daily-backup" \
  --schedule "0 2 * * *" \
  --command "tar -czf backup.tar.gz ./data"

# 添加定时任务 - LLM 任务（核心特性）
everflow cron add "daily-report" \
  --schedule "0 9 * * *" \
  --agent reporter \
  --task "生成昨日工作报告，总结完成的任务和遇到的问题" \
  --output "./reports/{{date}}.md"

# 添加定时任务 - 工作流
everflow cron add "weekly-review" \
  --schedule "0 10 * * 1" \
  --workflow code-review \
  --params '{"scope": "src/"}'

# 添加定时任务 - Webhook
everflow cron add "health-check" \
  --schedule "*/5 * * * *" \
  --webhook "https://api.example.com/health"

# 手动触发
everflow cron trigger daily-report

# 启用/禁用
everflow cron disable daily-report
everflow cron enable daily-report

# 删除
everflow cron remove daily-report

# 查看执行历史
everflow cron history daily-report --limit 10
```

### 3.6 记忆管理

```bash
# 搜索记忆
everflow memory search "用户认证"
everflow memory search "bug fix" --type task_result --limit 10

# 导出记忆
everflow memory export --output backup/memory.json
everflow memory export --from 2024-01-01 --to 2024-12-31

# 导入记忆
everflow memory import backup/memory.json

# 清理过期记忆
everflow memory cleanup --older-than 90d
everflow memory cleanup --dry-run  # 预览
```

### 3.7 文档生成

```bash
# 生成 OpenAPI 文档
everflow docs openapi --output openapi.json
everflow docs openapi --output openapi.yaml --format yaml

# 生成 API 文档（HTML）
everflow docs api --output ./docs/api

# 启动文档服务器
everflow docs serve --port 8081
everflow docs serve --watch  # 文件变更自动刷新

# 生成 Markdown 文档
everflow docs markdown --output ./docs/
```

### 3.8 开发工具

```bash
# 交互式 REPL
everflow dev repl

# 调试模式启动
everflow start --debug

# 链路追踪
everflow dev trace task_abc123
everflow dev trace --session sess_xyz789

# 性能分析
everflow dev profile --duration 60s --output profile.json

# 工具测试
everflow tool test read --args '{"path": "/tmp/test.txt"}'
```

---

## 4. 配置文件格式

### 4.1 CLI 配置

```yaml
# ~/.everflow/config.yaml
cli:
  # 默认输出格式
  output_format: text  # text | json | table
  
  # 颜色设置
  color: auto  # auto | always | never
  
  # 默认语言
  lang: zh-CN
  
  # 分页器
  pager: less
  
  # 编辑器
  editor: vim
  
  # 超时设置
  timeout: 30s
  
  # 默认 Agent
  default_agent: sisyphus
  
  # 别名
  aliases:
    r: run
    t: task
    a: agent
    s: status
```

### 4.2 Shell 补全

```bash
# Bash
everflow completion bash > /etc/bash_completion.d/everflow

# Zsh
everflow completion zsh > ~/.zsh/completions/_everflow

# Fish
everflow completion fish > ~/.config/fish/completions/everflow.fish

# PowerShell
everflow completion powershell > everflow.ps1
```

---

## 5. 输出格式

### 5.1 表格输出（默认）

```
everflow task list

ID            STATUS    AGENT       CREATED             DESCRIPTION
────────────────────────────────────────────────────────────────────────
task_abc123   running   developer   2024-02-05 10:30    修复登录 bug
task_def456   pending   researcher  2024-02-05 10:35    调研缓存方案
task_ghi789   completed sisyphus    2024-02-05 09:00    代码审查
```

### 5.2 JSON 输出

```bash
everflow task list --json
```

```json
{
  "tasks": [
    {
      "id": "task_abc123",
      "status": "running",
      "agent": "developer",
      "created_at": "2024-02-05T10:30:00Z",
      "description": "修复登录 bug"
    }
  ],
  "total": 3,
  "page": 1
}
```

### 5.3 进度显示

```
everflow run "执行长任务"

⠋ 正在执行任务...
  ├─ [1/3] 分析代码结构 ✓
  ├─ [2/3] 生成修改方案 ⠙
  └─ [3/3] 应用修改

[████████████░░░░░░░░] 60% | ETA: 2m 30s
```

---

## 6. 错误处理

### 6.1 退出码

| 退出码 | 含义 |
|--------|------|
| 0 | 成功 |
| 1 | 通用错误 |
| 2 | 参数错误 |
| 3 | 配置错误 |
| 4 | 连接错误 |
| 5 | 认证错误 |
| 6 | 权限错误 |
| 7 | 资源不存在 |
| 8 | 超时 |
| 130 | 用户中断 (Ctrl+C) |

### 6.2 错误输出

```bash
everflow task status invalid_id

Error: Task not found: invalid_id
  
  Hint: Use 'everflow task list' to see available tasks.
  
  Exit code: 7
```

---

## 7. 国际化支持

```bash
# 设置语言
everflow --lang zh-CN task list
everflow --lang en-US task list
everflow --lang ja-JP task list

# 通过环境变量
export EVERFLOW_LANG=zh-CN
```

**多语言输出示例：**

```
# 中文
任务 task_abc123 已成功提交。

# English
Task task_abc123 has been submitted successfully.

# 日本語
タスク task_abc123 が正常に送信されました。
```

---

## 8. 技术实现要点

### 8.1 推荐库

```kotlin
// CLI 解析
"com.github.ajalt.clikt:clikt:4.2.0"

// 终端输出美化
"com.github.ajalt.mordant:mordant:2.2.0"

// 进度条
"me.tongfei:progressbar:0.10.0"

// YAML 解析
"com.charleskorn.kaml:kaml:0.55.0"

// JSON 输出
"org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.2"
```

### 8.2 架构设计

```
┌─────────────────────────────────────────────────────────────┐
│                      CLI Application                         │
├─────────────────────────────────────────────────────────────┤
│  Command Parser (Clikt)                                      │
│  ├─ Global Options                                           │
│  ├─ Subcommands                                              │
│  └─ Argument Validation                                      │
├─────────────────────────────────────────────────────────────┤
│  Output Formatter                                            │
│  ├─ Text Formatter                                           │
│  ├─ JSON Formatter                                           │
│  ├─ Table Formatter                                          │
│  └─ Progress Renderer                                        │
├─────────────────────────────────────────────────────────────┤
│  I18n Manager                                                │
│  ├─ Message Bundles                                          │
│  └─ Locale Detection                                         │
├─────────────────────────────────────────────────────────────┤
│  Client Layer                                                │
│  ├─ Local Engine Client (in-process)                         │
│  └─ Remote Engine Client (HTTP/gRPC)                         │
└─────────────────────────────────────────────────────────────┘
```

---

## 9. 与其他组件的集成

### 9.1 与引擎的通信

```
CLI <─────> Engine

两种模式：
1. In-Process：CLI 直接嵌入引擎（开发/单机模式）
2. Remote：CLI 通过 HTTP/gRPC 连接引擎（生产/分布式模式）
```

### 9.2 配置优先级

```
命令行参数 > 环境变量 > 配置文件 > 默认值
```

---

下一篇: [补充-接口文档设计](./补充-接口文档设计.md)
