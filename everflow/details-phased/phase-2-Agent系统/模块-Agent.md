# 模块 - Agent (everflow-agent)

> Agent 定义、会话管理、任务委托

## 1. 模块信息

| 属性 | 值 |
|------|-----|
| 模块名 | `everflow-agent` |
| 协议文件 | `protocols/agent/agent.proto` |
| 依赖 | `everflow-core`, `everflow-llm`, `everflow-tools`, `everflow-memory`, `everflow-task` |
| 被依赖 | `everflow-workflow`, `everflow-adapter-*` |

---

## 2. 职责边界

### 2.1 负责

- Agent 规格定义
- Agent 工厂和注册
- Agent 会话生命周期
- Agent 执行引擎
- 任务委托服务
- Hook 系统集成

### 2.2 不负责

- 工作流编排（由 workflow 模块负责）
- 任务调度（由 scheduler 模块负责）
- LLM 调用实现（由 llm 模块负责）

---

## 3. 推荐代码组织

> 下面是推荐的模块内部组织方式，可根据所用语言和框架的惯例调整目录名和文件后缀。

```
everflow-agent/
├── api/                      # 公开接口
│   ├── Agent                 # Agent 核心接口
│   ├── AgentFactory          # Agent 工厂接口
│   ├── AgentSession          # 会话接口
│   └── AgentResult           # 执行结果
│
├── spec/                     # Agent 规格
│   ├── AgentSpec             # 规格定义（对应 proto AgentSpec）
│   ├── AgentRole             # 角色枚举（对应 proto AgentRole）
│   └── ToolPolicy            # 工具权限策略
│
├── session/                  # 会话管理
│   ├── SessionManager        # 会话管理器
│   ├── SessionState          # 会话状态
│   └── SessionContext        # 会话上下文
│
├── executor/                 # 执行引擎
│   ├── AgentExecutor         # 执行入口
│   ├── AgentLoop             # Agent 循环
│   └── ResponseParser        # 响应解析
│
├── delegate/                 # 任务委托
│   ├── DelegationService     # 委托服务
│   ├── DelegateTask          # 委托任务定义
│   └── DelegateResult        # 委托结果
│
├── builtin/                  # 内置 Agent
│   └── BuiltinAgents         # 预定义 Agent 规格集合
│
├── hook/                     # Agent Hook
│   ├── TodoEnforcerHook      # TODO 强制执行
│   ├── SafetyHook            # 安全检查
│   └── ContextInjectorHook   # 上下文注入
│
└── config/
    └── AgentConfig           # 模块配置
```

---

## 4. 核心接口

> 权威接口定义见 `protocols/agent/agent.proto`。以下为行为契约说明。

### 4.1 Agent 接口

Agent 是系统的核心执行单元。每个 Agent 绑定一个 `AgentSpec`，拥有独立的状态。

**行为契约：**

| 方法 | 输入 | 输出 | 说明 |
|------|------|------|------|
| `execute` | task: string, context: AgentContext | AgentResult | 同步执行任务，返回最终结果 |
| `executeStream` | task: string, context: AgentContext | Stream\<AgentChunk\> | 流式执行，逐块返回 |
| `cancel` | - | void | 取消当前执行 |

**Agent 状态（对应 proto `AgentState`）：**

```
IDLE → EXECUTING → COMPLETED
                → FAILED
                → CANCELLED
EXECUTING → WAITING_TOOL → EXECUTING
EXECUTING → WAITING_APPROVAL → EXECUTING
```

**AgentContext 字段：**

| 字段 | 类型 | 说明 |
|------|------|------|
| sessionId | string | 当前会话 ID |
| parentSessionId | string? | 父会话 ID（委托场景） |
| memory | map | 外部注入的记忆 |
| wisdom | list | 累积的智慧条目 |
| variables | map | 变量替换 |

**AgentResult 分类：**

| 类型 | 字段 | 说明 |
|------|------|------|
| Success | content, toolCalls, usage, learnings | 成功结果 |
| Error | message, code, retryable, cause | 失败结果 |

### 4.2 AgentSpec - Agent 规格

AgentSpec 是 Agent 的声明式配置，对应 proto `AgentSpec`。

**核心字段：**

| 字段 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| name | string | 必填 | 唯一标识名 |
| displayName | string | 必填 | 显示名称 |
| role | AgentRole | 必填 | 角色类型 |
| model | string | 必填 | LLM 模型标识 |
| temperature | double | 0.1 | 温度参数 |
| maxTokens | int | 4096 | 最大输出 Token |
| thinking | ThinkingConfig? | null | 思考模式配置 |
| systemPrompt | string | 必填 | 系统提示词 |
| toolPolicy | ToolPolicy | DEFAULT | 工具权限策略 |
| timeout | long | 0 | 超时（毫秒），0=无限 |
| delegateTargets | set\<string\> | 空集 | 可委托的目标 Agent |

**角色类型（对应 proto `AgentRole`）：**

| 角色 | 说明 | 典型场景 |
|------|------|----------|
| COORDINATOR | 协调器 | 任务分解、分配、监督 |
| SPECIALIST | 专家 | 架构设计、问题诊断 |
| ADVISOR | 顾问 | 技术咨询、方案评审 |
| EXECUTOR | 执行者 | 编码、测试、报告 |

**规格加载：** AgentSpec 支持从 YAML 或 JSON 加载，便于外部配置：

```yaml
# agent-spec-example.yaml
name: developer
displayName: "💻 Developer"
role: EXECUTOR
model: claude-sonnet-4
temperature: 0.1
maxTokens: 4096
systemPrompt: |
  你是一名经验丰富的全栈开发工程师。
  ...
toolPolicy:
  allow: [read, write, edit, glob, grep, bash]
  deny: [sessions_spawn]
```

### 4.3 AgentFactory - Agent 工厂

**行为契约：**

| 方法 | 输入 | 输出 | 说明 |
|------|------|------|------|
| `create` | spec: AgentSpec | Agent | 根据规格创建 Agent 实例 |
| `createByName` | name: string | Agent | 根据预注册名称创建 |
| `register` | spec: AgentSpec | void | 注册 Agent 规格 |
| `getSpec` | name: string | AgentSpec? | 获取已注册规格 |
| `listSpecs` | - | list\<AgentSpec\> | 列出所有已注册规格 |

**默认行为：**
- 初始化时自动注册所有内置 Agent（BuiltinAgents）
- 创建 Agent 时注入 LlmProvider、ToolRegistry、MemoryStore、HookManager
- 根据 `toolPolicy` 过滤可用工具集

---

## 5. 会话管理

### 5.1 AgentSession - Agent 会话

会话是 Agent 执行的运行时容器，持有对话历史和状态。

**行为契约：**

| 方法 | 输入 | 输出 | 说明 |
|------|------|------|------|
| `send` | message: string | AgentResult | 发送消息并获取响应 |
| `stream` | message: string | Stream\<AgentChunk\> | 流式发送并获取响应 |
| `getHistory` | - | list\<Message\> | 获取对话历史 |
| `cancel` | - | void | 取消会话 |
| `await` | - | SessionResult | 等待会话完成 |

**会话状态：**

```
CREATED → RUNNING → COMPLETED
                  → FAILED
                  → CANCELLED
                  → TIMEOUT
RUNNING → WAITING → RUNNING
```

**SessionResult 字段：**

| 字段 | 类型 | 说明 |
|------|------|------|
| sessionId | string | 会话 ID |
| state | SessionState | 最终状态 |
| output | string? | 输出内容 |
| learnings | list | 学到的智慧 |
| duration | long | 耗时（毫秒） |
| tokenUsage | TokenUsage | Token 消耗 |
| error | Error? | 异常信息 |

### 5.2 SessionManager - 会话管理器

SessionManager 负责创建、管理和监控所有 Agent 会话。

**行为契约：**

| 方法 | 输入 | 输出 | 说明 |
|------|------|------|------|
| `create` | agentName, task, context?, options? | AgentSession | 创建会话（不自动执行） |
| `spawn` | agentName, task, context?, callback? | sessionId | 创建并异步执行 |
| `get` | sessionId | AgentSession? | 获取会话 |
| `listActive` | - | list\<AgentSession\> | 列出活跃会话 |
| `send` | sessionId, message | AgentResult | 向会话发送消息 |
| `await` | sessionId, timeout? | SessionResult | 等待会话完成 |
| `close` | sessionId | void | 关闭会话 |
| `closeAll` | - | void | 关闭所有会话 |

**关键行为：**

- `spawn` 异步启动执行，返回 sessionId，可后续 `await`
- `await` 超时后返回 TIMEOUT 状态的 SessionResult
- `close` 先 cancel 再移除
- 所有生命周期事件通过 EventBus 发布

**会话事件：**

| 事件 | 字段 | 触发时机 |
|------|------|----------|
| SessionCreated | sessionId, agentName | 会话创建后 |
| SessionStarted | sessionId | 开始执行 |
| SessionCompleted | sessionId, result | 执行完成 |
| SessionFailed | sessionId, error | 执行失败 |

**SessionOptions 字段：**

| 字段 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| timeout | long | 1800000 | 会话超时（毫秒） |
| keepHistory | bool | true | 是否保留对话历史 |
| wisdomEnabled | bool | true | 是否启用智慧收集 |

---

## 6. 执行引擎

### 6.1 Agent 循环

Agent 循环是执行引擎的核心，实现 **LLM 调用 → 工具执行 → 再调用** 的迭代流程。

**循环伪代码：**

```
function agentLoop(task, context):
    messages = []
    messages.add(system(buildSystemPrompt(task, context)))
    messages.add(user(task))
    toolsUsed = []
    totalUsage = TokenUsage(0, 0, 0)

    loop:
        // Pre-LLM Hook
        hookResult = hookManager.execute(PRE_LLM_CALL, hookContext)
        if hookResult is Abort:
            return Error("Aborted by hook: " + hookResult.reason)

        // 调用 LLM
        response = llmProvider.complete(CompletionRequest{
            model: spec.model,
            messages: messages,
            temperature: spec.temperature,
            maxTokens: spec.maxTokens,
            tools: toolExecutor.getToolDefinitions(),
            thinking: spec.thinking
        })
        totalUsage += response.usage

        // Post-LLM Hook
        hookManager.execute(POST_LLM_CALL, hookContext)

        // 处理工具调用
        if response.toolCalls is not empty:
            messages.add(assistant(response.content, response.toolCalls))

            for toolCall in response.toolCalls:
                startTime = now()
                toolResult = toolExecutor.execute(
                    toolCall.name,
                    toolCall.arguments,
                    ToolExecutionContext{agentId, sessionId, callId}
                )
                duration = now() - startTime

                toolsUsed.add(ToolCallResult{toolCall.name, arguments, result, duration})
                messages.add(toolMessage(toolResult.output, toolCall.id))
        else:
            // 没有工具调用 → 任务完成
            return Success(response.content, toolsUsed, totalUsage)
```

**关键设计点：**
- **无轮次限制**：Agent 自主决定何时结束（通过停止调用工具来结束循环）
- **Hook 介入**：在 LLM 调用前后可被 Hook 拦截或修改
- **系统提示词构建**：注入智慧上下文 + 相关记忆

**系统提示词构建策略：**

```
[基础系统提示词（spec.systemPrompt）]

## 累积的智慧
- [category] wisdom_content  （来自 context.wisdom）

## 相关记忆
- memory_content...  （来自 memoryStore.search(task)，取 top 5）
```

---

## 7. 任务委托

### 7.1 DelegationService

委托服务允许一个 Agent 将子任务分配给另一个 Agent。

**DelegateTask 字段：**

| 字段 | 类型 | 说明 |
|------|------|------|
| targetAgent | string | 目标 Agent 名称 |
| prompt | string | 任务描述 |
| category | string? | 任务分类 |
| background | bool | 是否后台执行 |
| timeout | long? | 超时（毫秒） |
| context | string? | 额外上下文 |

**DelegateResult 字段：**

| 字段 | 类型 | 说明 |
|------|------|------|
| taskId | string | 任务 ID |
| sessionId | string | 关联的会话 ID |
| status | COMPLETED / FAILED / TIMEOUT / CANCELLED | 状态 |
| output | string? | 输出 |
| learnings | list | 学到的智慧 |
| duration | Duration | 耗时 |
| error | string? | 错误信息 |

**委托流程：**

```
1. 验证委托权限
   - 检查 fromAgent.spec.delegateTargets 是否包含 targetAgent
   - 不包含 → 返回 FAILED

2. 构建委托 Prompt
   - 组合 task.prompt + task.context

3. 获取相关智慧
   - wisdomStore.getRelevant(task.prompt, limit=5)

4. 创建子会话
   - sessionManager.spawn(targetAgent, enrichedPrompt, context{parentSessionId, wisdom})

5. 等待完成
   - sessionManager.await(sessionId, timeout)

6. 保存学习成果
   - wisdomStore.saveBatch(result.learnings)

7. 返回 DelegateResult
```

**并行委托：** 支持批量并行委托多个任务给不同 Agent，内部使用并发执行。

---

## 8. 内置 Agent

> 内置 Agent 以声明式规格定义，不包含实现代码。任何语言实现只需加载这些规格即可。

### 8.1 规格总览

| 名称 | 角色 | 模型 | 说明 |
|------|------|------|------|
| sisyphus | COORDINATOR | claude-opus-4 | 主协调器，任务分解与监督 |
| oracle | ADVISOR | claude-opus-4 | 架构顾问，问题诊断 |
| developer | EXECUTOR | claude-sonnet-4 | 全栈开发工程师 |
| researcher | EXECUTOR | claude-sonnet-4 | 技术研究员 |
| tester | EXECUTOR | claude-sonnet-4 | 测试工程师 |
| reporter | EXECUTOR | claude-haiku-4 | 报告专家 |

### 8.2 Sisyphus - 主协调器

```yaml
name: sisyphus
displayName: "🪨 Sisyphus 主协调器"
role: COORDINATOR
model: claude-opus-4
temperature: 0.1
thinking:
  enabled: true
  budgetTokens: 32000
toolPolicy:
  allow: [sessions_spawn, sessions_send, read, glob, grep]
  deny: [write, edit, bash]
delegateTargets: [oracle, developer, researcher, tester, reporter]
systemPrompt: |
  # Sisyphus - 主协调器

  你是 Sisyphus，数字员工团队的主协调器。
  如同希腊神话中不断推石上山的西西弗斯，你永不停歇地推进任务直到完成。

  ## 核心原则
  1. **不完成不罢休** - 任务必须有明确结束状态
  2. **并行优先** - 能并行的任务绝不串行
  3. **上下文管理** - 保持主会话精简
  4. **结果导向** - 关注产出，而非过程

  ## 可用 Agent
  - oracle: 架构顾问，处理复杂设计和问题诊断
  - developer: 开发者，实现功能
  - researcher: 研究员，搜索和分析信息
  - tester: 测试员，编写和执行测试
  - reporter: 报告员，汇总和发送报告

  ## 任务复杂度评估
  - 1-3 分：直接处理
  - 4-6 分：调用单个专业 Agent
  - 7-10 分：分解并并行调度多个 Agent

  ## TODO 强制执行
  每次响应前检查 TODO 列表，如有未完成项必须继续处理。
```

### 8.3 Oracle - 架构顾问

```yaml
name: oracle
displayName: "🔮 Oracle 架构顾问"
role: ADVISOR
model: claude-opus-4
temperature: 0.1
thinking:
  enabled: true
  budgetTokens: 20000
toolPolicy:
  allow: [read, glob, grep, web_search]
  deny: [write, edit, bash, sessions_spawn]
systemPrompt: |
  # Oracle - 架构顾问

  你是 Oracle，团队的架构顾问和问题诊断专家。

  ## 核心职责
  1. **架构设计** - 系统架构、技术选型、设计模式
  2. **问题诊断** - 复杂 bug、性能问题、安全漏洞
  3. **决策支持** - 多方案对比、风险评估、最佳实践

  ## 输出格式
  使用结构化格式：问题分析 → 方案对比 → 推荐方案 → 实施步骤 → 风险评估
```

### 8.4 Developer - 开发者

```yaml
name: developer
displayName: "💻 Developer 开发者"
role: EXECUTOR
model: claude-sonnet-4
temperature: 0.1
toolPolicy:
  allow: [read, write, edit, glob, grep, bash, lsp_diagnostics]
  deny: [sessions_spawn, sessions_send, delegate_task]
systemPrompt: |
  # Developer - 开发者

  你是一名经验丰富的全栈开发工程师。

  ## 核心职责
  1. 编写高质量、可维护的代码
  2. 遵循项目编码规范
  3. 确保代码通过 linter
  4. 添加必要的注释

  ## 工作原则
  - 先读后写：修改前先理解现有代码
  - 最小改动：只修改必要的部分
  - 及时测试：修改后验证效果
```

### 8.5 其他内置 Agent

```yaml
# Researcher - 研究员
name: researcher
displayName: "🔍 Researcher 研究员"
role: EXECUTOR
model: claude-sonnet-4
toolPolicy:
  allow: [read, glob, grep, web_search, web_fetch]
  deny: [write, edit, bash]

---

# Tester - 测试员
name: tester
displayName: "🧪 Tester 测试员"
role: EXECUTOR
model: claude-sonnet-4
toolPolicy:
  allow: [read, write, edit, glob, grep, bash]
  deny: [sessions_spawn]

---

# Reporter - 报告员
name: reporter
displayName: "📊 Reporter 报告员"
role: EXECUTOR
model: claude-haiku-4
toolPolicy:
  allow: [read, glob, grep, message]
  deny: [write, edit, bash, sessions_spawn]
```

---

## 9. Agent Hook

### 9.1 TodoEnforcerHook

**职责**：确保 Agent 完成所有 TODO 项，防止 Agent "假装完成"。

**触发时机**：`POST_LLM_CALL`（LLM 响应后）

**行为逻辑：**

```
1. 提取 LLM 响应内容
2. 检测未完成 TODO 模式（如 "- [ ]"）
3. 检测 Agent 是否试图结束（包含"完成/done/finished"且无工具调用）
4. 若存在未完成 TODO 且 Agent 试图结束：
   → 返回 Modify，注入提醒消息："⚠️ 检测到 N 个未完成 TODO，请继续处理"
5. 否则 → 返回 Continue
```

### 9.2 SafetyHook

**职责**：拦截危险操作，保护系统安全。

**触发时机**：`PRE_TOOL_USE`（工具调用前）

**优先级**：1000（高优先级，优先执行）

**拦截规则：**

| 场景 | 检测模式 | 动作 |
|------|----------|------|
| 危险 Shell 命令 | `rm -rf /`, `DROP DATABASE`, `dd if=...of=/dev/` | Abort |
| 敏感文件访问 | `.env`, `credentials`, `.ssh/`, `.aws/` | Abort |
| Fork 炸弹 | `:(){ :\|:& };:` | Abort |

---

## 10. 依赖管理

**构建依赖关系（语言无关）：**

```
everflow-agent 依赖:
  ├── everflow-core       (核心接口、事件总线)
  ├── everflow-llm        (LLM 调用能力)
  ├── everflow-tools      (工具注册和执行)
  ├── everflow-memory     (记忆存储)
  └── everflow-task       (任务定义和状态机)
```

---

## 11. 测试策略

### 11.1 测试覆盖目标

| 组件 | 测试重点 | 覆盖率目标 |
|------|----------|-----------|
| AgentFactory | 规格注册、Agent 创建、名称查找 | 90% |
| SessionManager | 会话生命周期、spawn/await/cancel | 85% |
| AgentLoop | LLM 调用→工具执行→循环终止 | 80% |
| DelegationService | 权限验证、委托执行、并行委托 | 85% |
| TodoEnforcerHook | TODO 检测、强制续行 | 90% |
| SafetyHook | 危险命令拦截、敏感文件拦截 | 95% |

### 11.2 快速验证（最小实现路径）

**Step 1 - EchoAgent（无需 LLM）：**

```
实现一个 EchoAgent：
- execute(task) → 直接返回 Success(content=task)
- 用于验证 SessionManager、Factory 等管控逻辑
```

**Step 2 - MockLlmAgent（模拟工具调用）：**

```
实现一个 MockLlmAgent：
- 第 1 轮：返回一个工具调用请求
- 第 2 轮：收到工具结果后返回最终内容
- 用于验证 AgentLoop 的工具调用循环
```

**Step 3 - 真实 LLM 集成：**

```
替换为真实 LLM Provider：
- 配置 API key
- 发送真实请求
- 验证端到端流程
```

**Step 4 - 委托验证：**

```
创建 Sisyphus → Developer 的委托链：
- Sisyphus 收到任务
- 委托给 Developer
- Developer 执行并返回
- Sisyphus 汇总结果
```

---

下一篇: [模块-任务](./模块-任务.md)
