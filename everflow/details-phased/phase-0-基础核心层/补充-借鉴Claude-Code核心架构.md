# 补充 - 借鉴 Claude Code 核心架构设计

> 深度研究 [Claude Code](https://github.com/anthropics/claude-code) 后提炼的架构设计优秀实践
> 聚焦：分层架构、配置体系、插件注册、事件/生命周期、**节点间通信基础协议**

---

## 1. 五层架构设计（极具参考价值）

Claude Code 采用清晰的五层架构，与 Everflow 的分层理念高度契合但更加精细：

```
┌──────────────────────────────────────────────────────┐
│  Layer 1: User Interface Layer                       │
│  CLI Entry Point / VS Code Extension / Web Teleport  │
├──────────────────────────────────────────────────────┤
│  Layer 2: Core Application Layer                     │
│  Terminal REPL / Session Manager / Config Manager    │
├──────────────────────────────────────────────────────┤
│  Layer 3: AI Orchestration Layer                     │
│  Main Agent / Task Tool / Subagent Spawner           │
├──────────────────────────────────────────────────────┤
│  Layer 4: Tool Execution Layer                       │
│  Bash / Read / Write / Search / LSP / MCP            │
├──────────────────────────────────────────────────────┤
│  Layer 5: Extensibility Layer                        │
│  Plugin Loader / Skill Discovery / Hook System / MCP │
└──────────────────────────────────────────────────────┘
```

### 1.1 Everflow 可借鉴点

| Claude Code 设计 | Everflow 对应 | 借鉴建议 |
|------------------|--------------|---------|
| Hook System 作为独立的可扩展层 | Hook 在 `everflow-core` 中 | 考虑将 Hook 提升为独立的扩展层 |
| REPL 与 Agent 分离为两层 | Session 与 Agent 在同一层 | 将 Session 管理提升为独立的核心应用层 |
| Tool Execution 独立成层 | 工具在 `everflow-tools` | 保持现有设计，已经很好 |
| MCP 作为外部集成的统一协议 | 使用 gRPC/Protobuf | 考虑额外支持 MCP 标准协议作为补充 |

---

## 2. 配置层级体系（四级配置合并）

Claude Code 的配置系统采用**四级优先级合并**设计：

```
优先级（高 → 低）：
┌──────────────────────────────────────────────────┐
│  Level 4: Managed Settings（企业策略强制）         │
│  ⚠️ 不可被下级覆盖                                │
├──────────────────────────────────────────────────┤
│  Level 3: User Settings（用户全局配置）            │
├──────────────────────────────────────────────────┤
│  Level 2: Project Settings（项目级配置）           │
├──────────────────────────────────────────────────┤
│  Level 1: Local Settings（本地测试覆盖，gitignored）│
└──────────────────────────────────────────────────┘
```

### 2.1 Everflow 的增强方向

| 当前 Everflow | Claude Code 做法 | 建议增强 |
|--------------|-----------------|---------|
| 单一 `everflow.yaml` | 四级配置层级 | 增加 `~/.everflow/` 用户级 + `managed-settings` 企业级 |
| 无本地覆盖 | `settings.local.json` (gitignored) | 增加 `config.local.yaml` 用于本地开发测试 |
| 无企业策略 | managed-settings 不可覆盖 | 预留企业策略强制接口 |

---

## 3. Plugin Marketplace 注册机制

Claude Code 的插件有**中心化的 marketplace.json 注册表**，支持 Git SHA 精确锁定、自动更新、分类体系。

### 3.1 三级插件发现

```
1. Plugin Marketplace（marketplace.json 中心注册表）
2. User Plugins（~/.claude/plugins/）
3. Project Plugins（.claude/plugins/）
```

---

## 4. 生命周期管理增强

```
Session 生命周期：
Create ──→ Running ──→ Compact ──→ Running ──→ Stop
  │            │                      │           │
  │            ├── Fork (分叉)         │           ├── Resume (恢复)
  │            ├── Rename (命名)       │           └── Archive (归档)
  │            └── Tag (标签)          │
  └── --resume (恢复已命名会话) ───────┘
```

上下文窗口 98% 时自动触发压缩（即时完成），80% 时发出警告。

---

## 5. CLAUDE.md 项目记忆机制

Claude Code 使用 **CLAUDE.md** 文件作为项目记忆，每次会话自动加载。支持 `.claude/rules/` 模块化记忆片段。

Everflow 建议增加 `EVERFLOW.md` + `.everflow/rules/` 机制。

---

## 6. 🆕 节点间通信基础协议（Everflow 扩展设计）

> Claude Code 的 Agent 通信局限于单进程内的 TaskUpdate/TaskOutput 工具。
> Everflow 需要**跨机器、跨进程**的节点间通信能力。

### 6.1 中心化消息总线（Message Hub）

所有节点（Agent 实例）通过一个**中心消息系统**进行互相通信，支持跨机器部署：

```
┌──────────────┐    ┌──────────────┐    ┌──────────────┐
│  Node A      │    │  Node B      │    │  Node C      │
│  (Machine 1) │    │  (Machine 2) │    │  (Machine 3) │
│  Agent-1     │    │  Agent-2     │    │  Agent-3     │
│  Agent-4     │    │  Agent-5     │    │  Agent-6     │
└──────┬───────┘    └──────┬───────┘    └──────┬───────┘
       │                   │                   │
       └───────────────────┼───────────────────┘
                           │
                    ┌──────┴───────┐
                    │  Message Hub │
                    │  (中心消息总线) │
                    │  • 点对点消息  │
                    │  • 群组广播   │
                    │  • 主题订阅   │
                    │  • 消息持久化  │
                    └──────────────┘
```

### 6.2 通信协议基础定义

```protobuf
// protocols/core/messaging.proto — Phase 0 基础通信协议
syntax = "proto3";
package everflow.core.messaging;

message Envelope {
  string message_id = 1;
  string from_node_id = 2;
  string from_agent_id = 3;
  oneof destination {
    string to_agent_id = 4;        // 点对点
    string to_group_id = 5;        // 群组
    string to_topic = 6;           // 主题
  }
  MessageType type = 7;
  bytes payload = 8;
  string correlation_id = 9;
  string trace_id = 10;
}

enum MessageType {
  MESSAGE_TYPE_UNSPECIFIED = 0;
  DIRECT = 1;       // 点对点消息
  GROUP = 2;         // 群组消息
  BROADCAST = 3;     // 全局广播
  REQUEST = 4;       // 请求（期望响应）
  RESPONSE = 5;      // 响应
  EVENT = 6;         // 事件通知
  HEARTBEAT = 7;     // 心跳
}

service MessageBus {
  rpc Send(Envelope) returns (SendResult);
  rpc Subscribe(SubscribeRequest) returns (stream Envelope);
  rpc CreateGroup(CreateGroupRequest) returns (Group);
  rpc JoinGroup(JoinGroupRequest) returns (JoinGroupResult);
  rpc LeaveGroup(LeaveGroupRequest) returns (LeaveGroupResult);
  rpc RegisterNode(RegisterNodeRequest) returns (RegisterNodeResult);
  rpc DiscoverNodes(DiscoverNodesRequest) returns (DiscoverNodesResult);
}

message Group {
  string group_id = 1;
  string name = 2;
  repeated string member_agent_ids = 3;
  GroupType type = 4;
}

enum GroupType {
  GROUP_TYPE_UNSPECIFIED = 0;
  PERSISTENT = 1;    // 持久群组
  EPHEMERAL = 2;     // 临时群组（任务结束后销毁）
  TOPIC = 3;         // 主题群组
}
```

### 6.3 节点注册与发现

```kotlin
interface NodeRegistry {
    suspend fun register(node: NodeInfo): RegisterResult
    suspend fun heartbeat(nodeId: String): HeartbeatResult
    suspend fun discover(filter: NodeFilter): List<NodeInfo>
    suspend fun deregister(nodeId: String)
}

data class NodeInfo(
    val nodeId: String,
    val machineId: String,
    val agentIds: List<String>,
    val capabilities: Set<String>,
    val address: String,
    val metadata: Map<String, String>
)
```

---

## 7. 总结：Phase 0 可借鉴的核心优秀点

| # | Claude Code 优秀设计 | 重要程度 | Everflow 行动建议 |
|---|---------------------|---------|------------------|
| 1 | 四级配置合并（含企业策略不可覆盖） | ⭐⭐⭐⭐⭐ | 增强 ConfigLoader 支持四级配置 |
| 2 | 中心化 Plugin Marketplace 注册表 | ⭐⭐⭐⭐ | 增加 `registry.json` 插件中心注册表 |
| 3 | CLAUDE.md 项目记忆自动加载 | ⭐⭐⭐⭐⭐ | 增加 `EVERFLOW.md` + `.everflow/rules/` 机制 |
| 4 | 上下文窗口 98% 自动压缩 | ⭐⭐⭐⭐⭐ | Session 增加自动压缩机制 |
| 5 | Session 命名/标签/分叉/恢复 | ⭐⭐⭐⭐ | SessionManager 增加完整的会话管理 API |
| 6 | 🆕 **节点间通信基础协议** | ⭐⭐⭐⭐⭐ | Phase 0 定义 `messaging.proto` 基础通信协议 |
| 7 | 🆕 **节点注册与发现** | ⭐⭐⭐⭐⭐ | NodeRegistry 支持跨机器节点发现 |

---

> 数据来源：[Claude Code GitHub](https://github.com/anthropics/claude-code) 深度分析，DeepWiki 文档，CHANGELOG.md 100+ 版本记录分析
