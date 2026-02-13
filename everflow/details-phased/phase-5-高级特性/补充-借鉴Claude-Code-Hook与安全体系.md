# 补充 - 借鉴 Claude Code Hook 与安全体系

> 深度研究 [Claude Code](https://github.com/anthropics/claude-code) 后提炼的 Hook/权限/安全/协作设计优秀实践
> 聚焦：8 类 Hook 事件、权限层级、PermissionRequest Hook、上下文管理、**跨节点安全通信与群组协作**

---

## 1. Hook 系统架构（8 类生命周期事件）

```
Hook 生命周期全景：

Session 生命周期：
  ┌─ Setup Hook ─────────────── --init / --maintenance 触发
  ├─ SessionStart Hook ──────── 会话开始，注入 additionalContext
  │  ┌─ PreToolUse Hook ──────── 工具执行前拦截（修改输入/权限决策/注入上下文）
  │  ├─ PostToolUse Hook ─────── 工具执行后处理（输出转换/日志/截断）
  │  └─ (Tool Execution Loop)
  ├─ Stop Hook ──────────────── Agent 停止时
  ├─ SubagentStart Hook ─────── 子 Agent 生成时配置
  ├─ SubagentStop Hook ──────── 子 Agent 结束（含 transcript_path）
  ├─ PermissionRequest Hook ──── 权限请求自动处理    ← 独创！
  └─ Notification Hook ──────── 后台任务事件通知
```

### 1.1 Hook 关键特性

```kotlin
// additionalContext 注入 — Hook 可向 AI 注入额外上下文
data class HookResult(
    val action: HookAction,
    val additionalContext: String? = null,
    val updatedInput: Map<String, Any>? = null
)

// once 标记 + background 执行
data class HookConfig(
    val type: HookType,
    val command: String? = null,
    val once: Boolean = false,           // 只执行一次
    val background: Boolean = false,     // 后台执行
    val timeoutMs: Long = 600_000        // 10 分钟超时
)
```

### 1.2 PermissionRequest Hook（最创新的 Hook 类型）

```kotlin
class PermissionRequestHook : Hook {
    override val trigger = HookTrigger.PERMISSION_REQUEST
    
    /**
     * 输出：ALLOW（自动批准）/ DENY（自动拒绝）/ ASK（弹出确认）/ UPDATE_RULES
     */
    override suspend fun execute(context: HookContext): HookResult {
        val toolName = context.metadata["toolName"] as String
        val args = context.metadata["arguments"] as Map<*, *>
        
        if (toolName == "Bash") {
            val command = args["command"] as? String ?: ""
            if (command.startsWith("npm list") || command.startsWith("npm info")) {
                return HookResult(action = HookAction.ALLOW,
                    additionalContext = "Auto-approved: read-only npm command")
            }
        }
        return HookResult(action = HookAction.ASK)
    }
}
```

---

## 2. 四级权限层级体系

```
Level 4: Managed Settings（企业策略）⛔ 不可被下级覆盖
Level 3: User Settings（用户全局）
Level 2: Project Settings（项目级）
Level 1: Local Settings（本地覆盖，gitignored）
```

### 2.1 权限目标选择器

```kotlin
enum class PermissionDestination {
    SESSION,       // 仅当前会话
    PROJECT,       // 当前项目
    ALL_PROJECTS,  // 所有项目
    TEAM           // 团队共享
}
```

---

## 3. 上下文窗口管理

```kotlin
class ContextWindowManager(private val modelContextSize: Int) {
    private val autoCompactThreshold = 0.98
    private val warningThreshold = 0.80
    
    fun visualize(session: Session): ContextVisualization {
        return ContextVisualization(
            breakdown = mapOf(
                "System Prompt" to session.systemPromptTokens(),
                "CLAUDE.md" to session.projectMemoryTokens(),
                "Conversation History" to session.historyTokens(),
                "Tool Outputs" to session.toolOutputTokens(),
                "Skills" to session.skillTokens(),
                "Additional Context" to session.hookContextTokens()
            )
        )
    }
    
    suspend fun autoCompactIfNeeded(session: Session): Boolean {
        val usage = session.currentTokenCount().toDouble() / modelContextSize
        if (usage >= autoCompactThreshold) {
            val summary = compactSession(session)
            session.insertCompactBoundary(summary)
            return true
        }
        return false
    }
}
```

---

## 4. Agent 协作安全模型

### 4.1 Subagent 权限继承与隔离

```kotlin
class SubagentSecurityModel {
    /**
     * 规则：
     * 1. 默认继承父 Agent 权限
     * 2. 可通过 allowed-tools 进一步限制
     * 3. 不能超越父 Agent 权限范围
     * 4. deny 规则始终继承
     */
    fun resolvePermissions(
        parentPermissions: PermissionSet,
        subagentConfig: SubagentConfig
    ): PermissionSet {
        val effectiveTools = if (subagentConfig.allowedTools != null) {
            parentPermissions.allowedTools.intersect(subagentConfig.allowedTools)
        } else {
            parentPermissions.allowedTools
        }
        val effectiveDeny = parentPermissions.denyRules + 
            (subagentConfig.denyRules ?: emptySet())
        return PermissionSet(effectiveTools, effectiveDeny, parentPermissions.askRules)
    }
}
```

---

## 5. 🆕 跨节点安全通信与群组协作（Everflow 扩展设计）

> Claude Code 的协作局限于单进程内的 Subagent。Everflow 需要**跨机器的安全通信**和**群组协作**能力。

### 5.1 跨节点通信安全模型

```
跨节点通信安全层：

┌─────────────────────────────────────────────────────────┐
│  Security Layer（安全层）                                 │
│                                                          │
│  1. 节点认证（Node Authentication）                       │
│     • 节点启动时通过 TLS 双向认证注册到 Message Hub       │
│     • 每个节点持有唯一证书，由 CA 签发                     │
│     • 未认证节点无法加入消息网络                           │
│                                                          │
│  2. Agent 身份验证（Agent Identity）                      │
│     • 每个 Agent 有唯一 ID + 签名密钥                     │
│     • 消息信封包含发送者签名，接收方可验证                  │
│     • 防止 Agent 冒充                                     │
│                                                          │
│  3. 消息加密（Message Encryption）                        │
│     • 点对点消息：端到端加密                               │
│     • 群组消息：群组密钥加密                               │
│     • 传输层：TLS 1.3                                     │
│                                                          │
│  4. 权限传播（Permission Propagation）                    │
│     • 主节点分配任务时附带权限令牌                          │
│     • 工作节点的 Agent 权限不超过令牌范围                   │
│     • 权限令牌有时效性（TTL）                              │
└─────────────────────────────────────────────────────────┘
```

### 5.2 跨节点权限传播

```kotlin
/**
 * 跨节点权限令牌 — 主节点签发，工作节点验证
 */
data class PermissionToken(
    val tokenId: String,
    val issuedBy: String,          // 签发者（主节点 ID）
    val issuedTo: String,          // 接收者（Agent ID）
    val permissions: PermissionSet, // 授权的权限集
    val expiresAt: Instant,        // 过期时间
    val signature: ByteArray       // 主节点签名
)

/**
 * 跨节点权限验证器
 */
class CrossNodePermissionVerifier(
    private val masterPublicKey: PublicKey
) {
    /**
     * 验证权限令牌
     * 1. 验证签名（确保由主节点签发）
     * 2. 检查过期时间
     * 3. 检查权限范围
     */
    fun verify(token: PermissionToken, requestedAction: Action): Boolean {
        if (!verifySignature(token, masterPublicKey)) return false
        if (token.expiresAt.isBefore(Instant.now())) return false
        return token.permissions.allows(requestedAction)
    }
}
```

### 5.3 群组通信协议（群聊）

```protobuf
// protocols/collaboration/group_chat.proto
syntax = "proto3";
package everflow.collaboration;

// 群组聊天消息
message GroupChatMessage {
  string message_id = 1;
  string group_id = 2;
  string sender_agent_id = 3;
  string sender_node_id = 4;
  
  oneof content {
    TextMessage text = 5;           // 文本消息
    DataShareMessage data = 6;      // 数据共享
    VoteMessage vote = 7;           // 投票
    DecisionMessage decision = 8;   // 决策
    StatusUpdate status = 9;        // 状态更新
  }
  
  // 消息可见性
  Visibility visibility = 10;
  
  // 引用（回复某条消息）
  string reply_to = 11;
}

enum Visibility {
  VISIBILITY_UNSPECIFIED = 0;
  ALL_MEMBERS = 1;        // 所有群组成员可见
  MASTER_ONLY = 2;        // 仅主节点可见
  SELECTED = 3;           // 指定成员可见
}

// 群组协作服务
service GroupCollaboration {
  // 发送群组消息
  rpc SendMessage(GroupChatMessage) returns (SendResult);
  
  // 订阅群组消息流
  rpc SubscribeMessages(SubscribeRequest) returns (stream GroupChatMessage);
  
  // 发起投票
  rpc StartVote(VoteRequest) returns (VoteSession);
  
  // 提交投票
  rpc CastVote(CastVoteRequest) returns (CastVoteResult);
  
  // 获取投票结果
  rpc GetVoteResult(GetVoteResultRequest) returns (VoteResult);
  
  // 共享数据（文件、代码片段等）
  rpc ShareData(DataShareRequest) returns (DataShareResult);
}
```

### 5.4 群组协作模式

```kotlin
/**
 * 群组协作模式 — Agent 在群组中像人类团队一样协作
 */
sealed class CollaborationPattern {
    
    /**
     * 模式 1: 分工汇报
     * 主节点分配任务 → 各 Agent 独立工作 → 在群组中汇报结果 → 主节点汇总
     */
    data class DivideAndReport(
        val masterAgentId: String,
        val workerAssignments: Map<String, Task>
    ) : CollaborationPattern()
    
    /**
     * 模式 2: 讨论共识
     * 所有 Agent 在群组中讨论 → 提出观点 → 投票达成共识
     * 适用于：架构决策、代码审查分歧、方案选择
     */
    data class DiscussAndConsensus(
        val topic: String,
        val participants: List<String>,
        val votingThreshold: Double = 0.5  // 过半数通过
    ) : CollaborationPattern()
    
    /**
     * 模式 3: 接力协作
     * Agent-A 完成第一步 → 在群组中传递给 Agent-B → Agent-B 继续
     * 适用于：流水线式任务、代码生成→审查→测试
     */
    data class RelayCollaboration(
        val pipeline: List<PipelineStage>
    ) : CollaborationPattern()
    
    /**
     * 模式 4: 专家咨询
     * 工作 Agent 遇到问题 → 在群组中 @专家Agent → 专家回复建议
     * 适用于：跨领域问题、需要特定知识的场景
     */
    data class ExpertConsultation(
        val experts: Map<String, List<String>>  // 领域 → 专家 Agent 列表
    ) : CollaborationPattern()
}
```

### 5.5 跨节点 Hook 传播

```kotlin
/**
 * Hook 在跨节点场景下的传播规则
 */
class CrossNodeHookPropagation {
    
    /**
     * 规则：
     * 1. PreToolUse Hook — 在工具执行的本地节点触发
     * 2. PostToolUse Hook — 在工具执行的本地节点触发
     * 3. PermissionRequest Hook — 先查本地策略，再查主节点策略
     * 4. SubagentStart Hook — 在 Subagent 所在节点触发
     * 5. 🆕 CrossNodeMessage Hook — 跨节点消息到达时触发
     */
    
    /**
     * 新增：跨节点消息 Hook
     * 当 Agent 收到来自其他节点的消息时触发
     * 可用于：消息过滤、安全审计、内容转换
     */
    data class CrossNodeMessageHook(
        val trigger: HookTrigger = HookTrigger.CROSS_NODE_MESSAGE,
        val filter: MessageFilter? = null  // 可按来源/类型过滤
    )
}
```

---

## 6. Rules 目录（记忆片段系统）

Claude Code 的 `.claude/rules/` 设计：每个 `.md` 文件是一个记忆片段，Agent 读取文件时自动注入匹配的规则。

Everflow 建议增加 `.everflow/rules/` 模块化记忆管理。

---

## 7. 可观测性增强

```kotlin
// Token 计数器 — 实时显示
class TokenCounter {
    fun display() = "Prompt: $promptTokens | Completion: $completionTokens | Total: $totalTokens"
}

// 耗时显示 — showTurnDuration 设置
// 自定义 Spinner 文字 — spinnerVerbs 设置
// 辅助功能：reducedMotion 禁用动画
```

---

## 8. 总结：Phase 5 可借鉴的核心优秀点

| # | Claude Code 优秀设计 | 重要程度 | Everflow 行动建议 |
|---|---------------------|---------|------------------|
| 1 | PermissionRequest Hook（自动审批） | ⭐⭐⭐⭐⭐ | HookTrigger 增加 PERMISSION_REQUEST |
| 2 | additionalContext 注入 | ⭐⭐⭐⭐⭐ | HookResult 增加 context 注入能力 |
| 3 | 四级权限层级（含企业策略） | ⭐⭐⭐⭐⭐ | 权限体系增加层级和不可越级规则 |
| 4 | 上下文窗口 98% 自动压缩 | ⭐⭐⭐⭐⭐ | ContextWindowManager 必须实现 |
| 5 | Subagent 权限交集（不可越级） | ⭐⭐⭐⭐ | 子 Agent 权限取父级交集 |
| 6 | 🆕 **跨节点通信安全模型** | ⭐⭐⭐⭐⭐ | TLS 双向认证 + Agent 签名 + 消息加密 |
| 7 | 🆕 **跨节点权限令牌传播** | ⭐⭐⭐⭐⭐ | 主节点签发权限令牌，工作节点验证 |
| 8 | 🆕 **群组通信协议（群聊）** | ⭐⭐⭐⭐⭐ | group_chat.proto 定义群组协作协议 |
| 9 | 🆕 **四种群组协作模式** | ⭐⭐⭐⭐ | 分工汇报/讨论共识/接力协作/专家咨询 |
| 10 | 🆕 **CrossNodeMessage Hook** | ⭐⭐⭐⭐ | 跨节点消息到达时触发 Hook |

---

> 数据来源：[Claude Code GitHub](https://github.com/anthropics/claude-code) 深度分析，Hook System 文档，Permission Model 文档
