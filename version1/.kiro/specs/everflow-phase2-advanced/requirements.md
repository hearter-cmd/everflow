# 需求文档

## 简介

Everflow Phase 2 高级特性，在已完成的 Phase 2 基础实现（everflow-task、everflow-agent）之上，补充四大功能组：
- **A 组**：everflow-agent 模块增强（流式执行、响应解析、上下文注入、配置、会话事件、Spec 加载、工厂增强、工具过滤）
- **B 组**：everflow-task 取消传播增强（优雅/强制取消、批量取消、CancellableTask、CompositeTask、TaskHierarchy、CascadingCanceller、CleanupManager、ResourceGuard、TimeoutManager、可取消 LLM 调用、取消事件）
- **C 组**：技能系统与 LSP 工具（LSP 集成、AST-Grep、上下文注入、会话工具、交互式终端）
- **D 组**：分布式 Agent 通信（主节点规划、跨机器通信、群组管理、主节点选举、多模型调度、后台任务、会话高级操作）

## 术语表

- **CancellableTask**: 可取消任务抽象类，基于模板方法模式，封装取消检查、清理和生命周期回调
- **CompositeTask**: 复合任务，继承 CancellableTask，支持创建和管理子任务
- **TaskHierarchy**: 父子任务层级管理器，维护 parent-child 关系映射
- **CascadingCanceller**: 级联取消执行器，自底向上取消所有后代任务
- **CleanupManager**: 清理回调管理器，按注册逆序执行清理操作
- **ResourceGuard**: 资源保护器，封装 Closeable 资源确保释放
- **TimeoutManager**: 超时管理器，管理任务、LLM 请求和工具执行的超时配置
- **AgentConfig**: Agent 模块配置类，集中管理 Agent 相关配置参数
- **AgentSpecLoader**: AgentSpec YAML/JSON 加载器
- **AgentSpecPrinter**: AgentSpec 格式化输出器
- **ResponseParser**: LLM 响应解析器，从文本中提取工具调用和结构化内容
- **ContextInjectorHook**: 上下文注入 Hook，读取文件时自动注入 AGENTS.md 内容
- **RulesInjectorHook**: 规则注入 Hook，根据文件路径匹配规则文件注入
- **SessionTool**: 会话工具，提供会话列表、读取、搜索和信息查询功能
- **LspClient**: LSP 客户端接口，封装语言服务器协议操作
- **LanguageServerConnection**: 语言服务器连接管理
- **AstGrepTool**: AST-Grep 工具，基于语法树的代码搜索和替换
- **DirectoryAgentsInjector**: 目录 AGENTS.md 注入器，从文件目录向上遍历查找 AGENTS.md
- **RulesInjector**: 规则注入器，按 glob 模式匹配规则文件
- **TmuxTool**: 交互式终端工具，通过 tmux 执行长时间运行的命令
- **MasterPlanner**: 主节点规划器，将目标分解为分布式执行计划
- **TaskDispatcher**: 任务分发器，根据能力标签和负载均衡分配任务
- **ProgressAggregator**: 进度聚合器，收集和汇总全局任务进度
- **AgentMessenger**: Agent 消息通信接口，支持点对点、群组和广播通信
- **GroupManager**: 群组管理器，管理任务组和主题组
- **MasterElection**: 主节点选举接口，实现领导者选举协议
- **ModelSelectionStrategy**: 模型选择策略，按任务类型选择最优 LLM 模型
- **BackgroundTaskManager**: 后台任务管理器，管理后台运行的长时间任务
- **EventBus**: 事件总线，模块解耦的核心基础设施（已实现）
- **AgentChunk**: Agent 流式输出的数据块
- **ToolPolicy**: 工具策略，定义工具的 allow/deny 访问控制

## 需求

### 需求 1: CancellableTask 抽象类

**用户故事:** 作为开发者，我希望有一个可取消任务的抽象基类，以便统一管理任务的取消检查、生命周期回调和资源清理。

#### 验收标准

1. WHEN CancellableTask 的 execute 方法被调用, THE CancellableTask SHALL 在 CancellationToken 的取消上下文中执行 doExecute 方法，并注册取消监听器调用 onCancellationRequested
2. WHEN CancellationToken 被取消且 doExecute 抛出 CancellationException, THE CancellableTask SHALL 调用 onCancelled 回调
3. WHEN CancellableTask 的 execute 方法执行完毕（无论成功或取消）, THE CancellableTask SHALL 在 finally 块中调用 cleanup 方法
4. WHEN checkCancellation 方法被调用且 CancellationToken 已取消, THE CancellableTask SHALL 抛出 TaskCancelledException

### 需求 2: CompositeTask 复合任务

**用户故事:** 作为开发者，我希望有一个复合任务类型，以便将大任务拆分为多个子任务并行或顺序执行。

#### 验收标准

1. WHEN CompositeTask 调用 createChild 方法, THE CompositeTask SHALL 创建一个子 CancellationToken 并返回子任务上下文
2. WHEN CompositeTask 调用 executeChildren 方法, THE CompositeTask SHALL 执行所有子任务并收集结果
3. WHEN CompositeTask 被取消, THE CompositeTask SHALL 级联取消所有子任务

### 需求 3: TaskHierarchy 父子任务层级管理

**用户故事:** 作为开发者，我希望有一个任务层级管理器，以便追踪和管理父子任务之间的关系。

#### 验收标准

1. WHEN registerChild 方法被调用, THE TaskHierarchy SHALL 在 children 映射中记录 parentId → childId 关系，并在 parents 映射中记录 childId → parentId 关系
2. WHEN unregister 方法被调用, THE TaskHierarchy SHALL 移除该任务的所有父子关系记录
3. WHEN getAllDescendants 方法被调用, THE TaskHierarchy SHALL 返回指定任务的所有后代任务 ID 集合（递归遍历）
4. WHEN getAncestors 方法被调用, THE TaskHierarchy SHALL 返回指定任务的所有祖先任务 ID 的有序列表（从直接父级到根）
5. THE TaskHierarchy SHALL 使用 ConcurrentHashMap 保证线程安全

### 需求 4: CascadingCanceller 级联取消

**用户故事:** 作为开发者，我希望取消一个父任务时能自动取消所有后代任务，以便避免资源浪费。

#### 验收标准

1. WHEN CascadingCanceller 执行级联取消, THE CascadingCanceller SHALL 使用 TaskHierarchy 获取所有后代任务，并按自底向上顺序（先叶子后父级）逐一取消
2. IF 某个后代任务取消失败, THEN THE CascadingCanceller SHALL 记录错误日志并继续取消其余任务
3. WHEN 级联取消完成, THE CascadingCanceller SHALL 发布 TaskCancelledEvent 事件

### 需求 5: CleanupManager 清理回调管理

**用户故事:** 作为开发者，我希望有一个清理回调管理器，以便确保任务结束时所有注册的清理操作按正确顺序执行。

#### 验收标准

1. WHEN registerCleanup 方法被调用, THE CleanupManager SHALL 将清理回调与指定 taskId 关联存储
2. WHEN cleanup 方法被调用, THE CleanupManager SHALL 按注册逆序执行该 taskId 的所有清理回调
3. WHEN 清理回调执行时, THE CleanupManager SHALL 在不可取消的协程上下文中执行每个回调
4. IF 某个清理回调抛出异常, THEN THE CleanupManager SHALL 记录错误日志并继续执行剩余回调

### 需求 6: ResourceGuard 资源保护器

**用户故事:** 作为开发者，我希望有一个资源保护器，以便确保 Closeable 资源在任务结束时被正确释放。

#### 验收标准

1. WHEN ResourceGuard 被创建, THE ResourceGuard SHALL 自动向 CleanupManager 注册资源关闭回调
2. WHEN get 方法被调用, THE ResourceGuard SHALL 返回被保护的资源实例
3. WHEN close 方法被调用, THE ResourceGuard SHALL 关闭被保护的资源
4. IF ResourceGuard 关联的任务被清理, THEN THE ResourceGuard SHALL 通过 CleanupManager 自动关闭资源

### 需求 7: TaskManager 取消增强

**用户故事:** 作为开发者，我希望 TaskManager 支持优雅取消、强制取消、批量取消和按 Agent 取消，以便灵活管理任务生命周期。

#### 验收标准

1. WHEN gracefulCancel 方法被调用, THE TaskManager SHALL 发送取消请求并等待最多 30 秒让任务自行完成清理
2. WHEN forceCancel 方法被调用, THE TaskManager SHALL 立即取消任务并跳过清理等待
3. WHEN cancelTasks 方法被调用并传入任务 ID 列表, THE TaskManager SHALL 批量取消所有指定任务
4. WHEN cancelAgentTasks 方法被调用并传入 agentId, THE TaskManager SHALL 取消该 Agent 关联的所有任务

### 需求 8: TimeoutManager 超时管理

**用户故事:** 作为开发者，我希望有一个超时管理器，以便为任务、LLM 请求和工具执行配置独立的超时时间，超时后自动取消。

#### 验收标准

1. THE TimeoutManager SHALL 支持配置任务超时（默认 30 分钟）、LLM 请求超时（默认 2 分钟）和工具执行超时（默认 5 分钟）
2. WHEN 任务执行时间超过配置的超时时间, THE TimeoutManager SHALL 使用 CancellationReason.Timeout 自动取消该任务
3. WHEN 超时配置被更新, THE TimeoutManager SHALL 对后续新任务使用更新后的配置

### 需求 9: 取消事件

**用户故事:** 作为开发者，我希望取消操作产生详细的事件，以便监控和审计取消流程。

#### 验收标准

1. WHEN 取消请求被发起, THE EventBus SHALL 发布 CancellationRequestedEvent，包含 taskId、reason、requestedBy 和 timestamp
2. WHEN 任务取消完成, THE EventBus SHALL 发布 TaskCancelledEvent，包含 taskId、reason、graceful 标志、cleanupSuccessful 标志和 timestamp
3. IF 取消过程中发生错误, THEN THE EventBus SHALL 发布 CancellationFailedEvent，包含 taskId、reason、error 和 timestamp

### 需求 10: 可取消的 LLM 调用

**用户故事:** 作为开发者，我希望 AgentLoop 中的 LLM 调用支持取消检查，以便在任务被取消时及时中断 LLM 请求。

#### 验收标准

1. WHEN AgentLoop 执行 LLM 调用前, THE AgentLoop SHALL 检查 CancellationToken 状态
2. WHEN AgentLoop 执行工具调用前, THE AgentLoop SHALL 检查 CancellationToken 状态
3. WHEN CancellationToken 在 LLM 调用期间被取消, THE AgentLoop SHALL 在下一个检查点中断执行并返回取消结果

### 需求 11: Agent 流式执行

**用户故事:** 作为开发者，我希望 Agent 支持流式执行，以便实时获取 Agent 的输出进度。

#### 验收标准

1. WHEN Agent 的 executeStream 方法被调用, THE Agent SHALL 返回 Flow<AgentChunk> 流式输出
2. WHEN LLM 返回流式响应, THE AgentLoop SHALL 将每个 CompletionChunk 转换为 AgentChunk 并发射到 Flow 中
3. WHEN 流式执行被取消, THE Agent SHALL 停止发射新的 AgentChunk 并关闭 Flow

### 需求 12: ResponseParser LLM 响应解析

**用户故事:** 作为开发者，我希望有一个 LLM 响应解析器，以便从 LLM 的文本响应中提取结构化内容（工具调用、思考过程等）。

#### 验收标准

1. WHEN LLM 响应包含工具调用标记, THE ResponseParser SHALL 正确提取工具名称和参数
2. WHEN LLM 响应为纯文本, THE ResponseParser SHALL 返回文本内容作为结果
3. IF LLM 响应格式异常, THEN THE ResponseParser SHALL 返回包含原始文本的降级结果而非抛出异常
4. THE ResponseParserPrinter SHALL 将 ParsedResponse 对象格式化输出为有效的文本字符串
5. FOR ALL 有效的 ParsedResponse 对象, 先格式化为文本再解析回 ParsedResponse SHALL 产生等价的对象（往返一致性）

### 需求 13: AgentConfig 配置类

**用户故事:** 作为开发者，我希望有一个 Agent 模块配置类，以便集中管理 Agent 相关的配置参数。

#### 验收标准

1. THE AgentConfig SHALL 提供 Agent 模块的默认配置值（最大并发会话数、默认超时、默认模型等）
2. WHEN AgentConfig 被创建, THE AgentConfig SHALL 验证所有配置参数的合法性（正数、非空等）

### 需求 14: AgentSpec YAML/JSON 加载

**用户故事:** 作为开发者，我希望从 YAML 或 JSON 文件加载 AgentSpec，以便通过配置文件定义 Agent 规格。

#### 验收标准

1. WHEN 一个有效的 YAML 文件被提供, THE AgentSpecLoader SHALL 解析该文件并返回对应的 AgentSpec 对象
2. WHEN 一个有效的 JSON 文件被提供, THE AgentSpecLoader SHALL 解析该文件并返回对应的 AgentSpec 对象
3. IF 文件格式无效或缺少必填字段, THEN THE AgentSpecLoader SHALL 返回包含描述性错误信息的失败结果
4. THE AgentSpecPrinter SHALL 将 AgentSpec 对象格式化输出为有效的 YAML 字符串
5. FOR ALL 有效的 AgentSpec 对象, 先打印为 YAML 再解析回 AgentSpec SHALL 产生等价的对象（往返一致性）

### 需求 15: AgentFactory 依赖注入增强

**用户故事:** 作为开发者，我希望 AgentFactory 在创建 Agent 时注入 LlmProvider、ToolRegistry、MemoryStore 和 HookManager，并根据 ToolPolicy 过滤可用工具集。

#### 验收标准

1. WHEN AgentFactory 创建 Agent, THE AgentFactory SHALL 注入 LlmProvider、ToolRegistry、MemoryStore 和 HookManager 依赖
2. WHEN Agent 的 ToolPolicy 包含 allowedTools 列表, THE AgentFactory SHALL 仅提供 allowedTools 列表中的工具
3. WHEN Agent 的 ToolPolicy 包含 deniedTools 列表, THE AgentFactory SHALL 排除 deniedTools 列表中的工具
4. WHEN Agent 的 ToolPolicy 同时包含 allowedTools 和 deniedTools, THE AgentFactory SHALL 先应用 allowedTools 过滤再排除 deniedTools

### 需求 16: 会话事件

**用户故事:** 作为开发者，我希望会话生命周期产生事件，以便监控和响应会话状态变化。

#### 验收标准

1. WHEN 会话被创建, THE DefaultSessionManager SHALL 发布 SessionCreatedEvent，包含 sessionId 和 agentName
2. WHEN 会话开始执行, THE DefaultSessionManager SHALL 发布 SessionStartedEvent，包含 sessionId
3. WHEN 会话成功完成, THE DefaultSessionManager SHALL 发布 SessionCompletedEvent，包含 sessionId 和 result
4. WHEN 会话执行失败, THE DefaultSessionManager SHALL 发布 SessionFailedEvent，包含 sessionId 和 error

### 需求 17: ContextInjectorHook

**用户故事:** 作为开发者，我希望在 Agent 使用文件工具时自动注入 AGENTS.md 的内容，以便 Agent 了解团队中其他 Agent 的能力。

#### 验收标准

1. WHEN Agent 使用文件读取工具且工作目录中存在 AGENTS.md 文件, THE ContextInjectorHook SHALL 在工具结果中追加 AGENTS.md 的内容
2. WHEN 工作目录中不存在 AGENTS.md 文件, THE ContextInjectorHook SHALL 跳过注入并返回 Continue
3. THE ContextInjectorHook SHALL 在 POST_TOOL_USE 触发点执行

### 需求 18: RulesInjectorHook

**用户故事:** 作为开发者，我希望根据文件路径自动匹配并注入相关规则文件的内容，以便 Agent 遵循项目特定的编码规范。

#### 验收标准

1. WHEN Agent 读取或编辑文件且存在匹配该文件路径的规则文件, THE RulesInjectorHook SHALL 在工具结果中追加匹配的规则内容
2. WHEN 没有规则文件匹配当前文件路径, THE RulesInjectorHook SHALL 跳过注入并返回 Continue
3. THE RulesInjectorHook SHALL 在 POST_TOOL_USE 触发点执行
4. THE RulesInjectorHook SHALL 支持 glob 模式匹配文件路径

### 需求 19: LSP 工具集成

**用户故事:** 作为开发者，我希望 Agent 能通过 LSP 协议与语言服务器交互，以便获取代码诊断、重命名、跳转定义等 IDE 级别的代码操作能力。

#### 验收标准

1. WHEN lsp_diagnostics 工具被调用并传入文件路径, THE LspClient SHALL 返回该文件的诊断信息列表
2. WHEN lsp_rename 工具被调用并传入文件路径、位置和新名称, THE LspClient SHALL 执行重命名操作并返回受影响的文件列表
3. WHEN lsp_goto_definition 工具被调用并传入文件路径和位置, THE LspClient SHALL 返回符号定义的位置信息
4. WHEN lsp_find_references 工具被调用并传入文件路径和位置, THE LspClient SHALL 返回所有引用该符号的位置列表
5. WHEN lsp_symbols 工具被调用并传入文件路径, THE LspClient SHALL 返回该文件中所有符号的列表
6. WHEN lsp_code_action 工具被调用并传入文件路径和范围, THE LspClient SHALL 返回可用的代码操作列表
7. WHEN lsp_prepare_rename 工具被调用并传入文件路径和位置, THE LspClient SHALL 返回该位置是否可重命名及当前名称
8. IF 语言服务器未启动或连接失败, THEN THE LspClient SHALL 返回描述性错误信息

### 需求 20: AST-Grep 工具集成

**用户故事:** 作为开发者，我希望 Agent 能使用 AST-Grep 进行基于语法树的代码搜索和替换，以便精确匹配代码模式。

#### 验收标准

1. WHEN ast_grep_search 工具被调用并传入模式, THE AstGrepTool SHALL 返回所有匹配该模式的代码位置和内容
2. WHEN ast_grep_replace 工具被调用并传入模式和替换内容, THE AstGrepTool SHALL 执行替换并返回受影响的文件列表
3. WHEN ast_grep_replace 工具以 dryRun 模式调用, THE AstGrepTool SHALL 返回预览结果而不实际修改文件
4. IF 模式语法无效, THEN THE AstGrepTool SHALL 返回描述性错误信息

### 需求 21: 会话工具

**用户故事:** 作为开发者，我希望有一组会话管理工具，以便 Agent 能够查询和搜索其他 Agent 的会话信息。

#### 验收标准

1. WHEN session_list 工具被调用, THE SessionTool SHALL 返回所有活跃会话的列表，包含 sessionId、agentName 和状态
2. WHEN session_read 工具被调用并传入 sessionId, THE SessionTool SHALL 返回该会话的消息历史
3. WHEN session_search 工具被调用并传入搜索关键词, THE SessionTool SHALL 返回包含该关键词的会话消息列表
4. WHEN session_info 工具被调用并传入 sessionId, THE SessionTool SHALL 返回该会话的元数据和统计信息（消息数、持续时间等）
5. IF 指定的 sessionId 不存在, THEN THE SessionTool SHALL 返回描述性错误信息

### 需求 22: 交互式终端工具

**用户故事:** 作为开发者，我希望 Agent 能通过 tmux 执行长时间运行的交互式命令，以便处理需要持续运行的开发任务。

#### 验收标准

1. WHEN TmuxTool 被调用并传入命令, THE TmuxTool SHALL 在 tmux 会话中执行该命令并返回输出
2. WHEN TmuxTool 执行的命令超时, THE TmuxTool SHALL 返回已收集的部分输出和超时提示
3. IF tmux 未安装或不可用, THEN THE TmuxTool SHALL 返回描述性错误信息

### 需求 23: 主节点规划架构

**用户故事:** 作为开发者，我希望有一个主节点规划器，以便将复杂目标分解为可分布式执行的任务计划。

#### 验收标准

1. WHEN MasterPlanner 的 plan 方法被调用并传入目标描述, THE MasterPlanner SHALL 返回包含任务列表和依赖关系的 DistributedPlan
2. WHEN MasterPlanner 的 replan 方法被调用并传入反馈, THE MasterPlanner SHALL 根据反馈调整现有计划
3. WHEN TaskDispatcher 分发任务, THE TaskDispatcher SHALL 根据节点能力标签和当前负载选择最优节点
4. WHEN ProgressAggregator 收集进度更新, THE ProgressAggregator SHALL 汇总全局进度并检测阻塞或超时的任务

### 需求 24: 跨机器 Agent 通信

**用户故事:** 作为开发者，我希望 Agent 之间能跨机器通信，以便实现分布式协作。

#### 验收标准

1. WHEN AgentMessenger 的 sendTo 方法被调用, THE AgentMessenger SHALL 将消息发送到指定 Agent
2. WHEN AgentMessenger 的 broadcast 方法被调用, THE AgentMessenger SHALL 将消息广播到所有已注册 Agent
3. WHEN AgentMessenger 的 request 方法被调用, THE AgentMessenger SHALL 发送请求并等待响应（请求-响应模式）
4. WHEN AgentMessenger 的 subscribe 方法被调用, THE AgentMessenger SHALL 注册消息处理器接收指定类型的消息

### 需求 25: 群组管理

**用户故事:** 作为开发者，我希望能创建和管理 Agent 群组，以便按任务或主题组织 Agent 协作。

#### 验收标准

1. WHEN GroupManager 的 createTaskGroup 方法被调用, THE GroupManager SHALL 创建一个与特定任务关联的群组
2. WHEN GroupManager 的 createTopicGroup 方法被调用, THE GroupManager SHALL 创建一个基于主题的群组
3. WHEN Agent 加入群组, THE GroupManager SHALL 将该 Agent 添加到群组成员列表
4. WHEN broadcastToGroup 方法被调用, THE GroupManager SHALL 将消息发送给群组内所有成员

### 需求 26: 主节点选举与高可用

**用户故事:** 作为开发者，我希望有一个主节点选举机制，以便在主节点故障时自动选举新的主节点。

#### 验收标准

1. WHEN MasterElection 的 campaign 方法被调用, THE MasterElection SHALL 参与领导者选举并返回选举结果
2. WHEN 当前主节点失联, THE MasterElection SHALL 触发新一轮选举
3. WHEN onMasterLost 回调被注册, THE MasterElection SHALL 在主节点丢失时调用该回调

### 需求 27: 多模型智能调度

**用户故事:** 作为开发者，我希望系统能根据任务类型自动选择最优的 LLM 模型，以便平衡成本和质量。

#### 验收标准

1. WHEN ModelSelectionStrategy 的 select 方法被调用并传入任务类型, THE ModelSelectionStrategy SHALL 返回最适合该任务类型的模型标识
2. THE ModelSelectionStrategy SHALL 支持按任务复杂度映射模型（简单任务用轻量模型，复杂任务用高级模型）
3. WHEN 新的模型映射规则被注册, THE ModelSelectionStrategy SHALL 在后续选择中使用更新后的规则

### 需求 28: 后台任务管理

**用户故事:** 作为开发者，我希望能将当前任务转为后台运行并管理后台任务，以便同时处理多个任务。

#### 验收标准

1. WHEN BackgroundTaskManager 的 backgroundCurrentTask 方法被调用, THE BackgroundTaskManager SHALL 将当前任务转为后台运行
2. WHEN BackgroundTaskManager 的 listTasks 方法被调用, THE BackgroundTaskManager SHALL 返回所有后台任务的状态列表
3. WHEN 后台任务完成, THE BackgroundTaskManager SHALL 调用 onTaskComplete 回调通知调用方

### 需求 29: 会话高级操作

**用户故事:** 作为开发者，我希望 SessionManager 支持会话恢复、分叉、重命名、标签和上下文压缩等高级操作。

#### 验收标准

1. WHEN SessionManager 的 resume 方法被调用并传入 sessionId, THE SessionManager SHALL 恢复该会话的执行状态
2. WHEN SessionManager 的 fork 方法被调用并传入 sessionId, THE SessionManager SHALL 创建该会话的副本并返回新的 sessionId
3. WHEN SessionManager 的 rename 方法被调用, THE SessionManager SHALL 更新会话的显示名称
4. WHEN SessionManager 的 tag 方法被调用, THE SessionManager SHALL 为会话添加标签用于分类检索
5. WHEN SessionManager 的 compact 方法被调用, THE SessionManager SHALL 压缩会话的上下文历史以减少 token 使用
6. WHEN SessionManager 的 contextUsage 方法被调用, THE SessionManager SHALL 返回会话当前的 token 使用统计
