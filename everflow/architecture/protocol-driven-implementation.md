# Everflow — 语言无关的协议驱动实现方案

> 核心思想：不写代码，写协议。用协议定义所有边界，各语言按协议生成代码。

## 0. 设计哲学

```
原始设计文档（Kotlin-first）
        │
        ▼
  抽离概念模型 ──→ Protocol Buffers / JSON Schema 定义
        │
        ▼
  各语言代码生成 ──→ Java / Go / TypeScript / Rust
        │
        ▼
  语言内实现业务逻辑（DDD 聚合根、领域服务）
```

### 为什么选择 Protocol-Driven

| 问题 | 解法 |
|------|------|
| 不绑定语言 | protobuf/JSON Schema 天然跨语言 |
| Agent 需要分布式 | gRPC 生态覆盖 Java/Go/TS/Rust，序列化零成本 |
| DDD 边界划分 | 协议文件 = Bounded Context 的契约 |
| 高性能 | protobuf 二进制序列化，比 JSON 快 5-10x |
| 高扩展 | 新增字段向后兼容，新增服务不影响已有 |
| 为分布式做准备 | 单体内直接函数调用，分布式时切换为 gRPC 远程调用，接口不变 |

---

## 1. 总体目录结构

```
everflow/
├── protocols/                    # 【核心】语言无关的协议定义
│   ├── core/                     # Phase 0: 基础核心协议
│   │   ├── common.proto          # 通用类型：Id, Timestamp, Result, ErrorCode
│   │   ├── event.proto           # 事件系统：Event, EventType
│   │   ├── hook.proto            # Hook 系统：HookTrigger, HookContext, HookResult
│   │   ├── lifecycle.proto       # 生命周期：LifecycleState, HealthCheck
│   │   └── config.schema.json   # 配置 JSON Schema（运行时校验用）
│   │
│   ├── llm/                      # Phase 1: LLM 协议
│   │   ├── llm.proto             # CompletionRequest/Response, ModelInfo
│   │   ├── embedding.proto       # EmbeddingRequest/Response
│   │   ├── tool_def.proto        # ToolDefinition, JsonSchema
│   │   └── llm_service.proto     # LlmService gRPC 定义（分布式预留）
│   │
│   ├── tool/                     # Phase 1: 工具协议
│   │   ├── tool.proto            # Tool, ToolResult, ToolCategory
│   │   ├── policy.proto          # ToolPolicy, PathRestrictions
│   │   └── tool_service.proto    # ToolService gRPC 定义
│   │
│   ├── memory/                   # Phase 1: 记忆协议
│   │   ├── memory.proto          # MemoryEntry, MemoryType, SearchResult
│   │   ├── wisdom.proto          # WisdomEntry, WisdomCategory
│   │   ├── retrieval.proto       # RetrievalResult, TreeNode (PageIndex)
│   │   └── memory_service.proto  # MemoryService gRPC 定义
│   │
│   ├── agent/                    # Phase 2: Agent 协议
│   │   ├── agent.proto           # AgentSpec, AgentState, Session
│   │   ├── task.proto            # Task, TaskState, TaskTransition
│   │   ├── delegation.proto      # DelegationRequest/Response
│   │   └── agent_service.proto   # AgentService gRPC（Agent 分布式核心）
│   │
│   ├── orchestration/            # Phase 3: 编排协议
│   │   ├── workflow.proto        # Workflow, DAGNode, WorkflowState
│   │   ├── scheduler.proto       # CronJob, HeartbeatConfig
│   │   ├── channel.proto         # Channel, Message, RouteRule
│   │   └── orchestration_service.proto
│   │
│   └── manifest/                 # 插件清单规范（替代 SPI）
│       ├── plugin.schema.json    # 插件清单 JSON Schema
│       └── README.md             # 插件开发规范
│
├── schemas/                      # JSON Schema 集合（配置校验）
│   ├── everflow.schema.json      # 主配置 Schema
│   ├── agent-spec.schema.json    # Agent 规格 Schema
│   └── workflow.schema.json      # 工作流定义 Schema
│
├── docs/                         # 架构文档
│   └── adr/                      # Architecture Decision Records
│       ├── 001-protocol-driven.md
│       ├── 002-plugin-manifest.md
│       └── 003-agent-distribution.md
│
└── codegen/                      # 代码生成配置
    ├── buf.yaml                  # Buf 构建配置
    ├── buf.gen.yaml              # 代码生成目标
    ├── java/                     # Java/Kotlin 生成配置
    ├── go/                       # Go 生成配置
    ├── typescript/               # TypeScript 生成配置
    └── rust/                     # Rust 生成配置
```

---

## 2. Phase 0 — 基础核心层（协议定义）

### 2.1 common.proto — 通用类型

```protobuf
syntax = "proto3";
package everflow.core;

option java_package = "com.everflow.core.proto";
option go_package = "github.com/everflow/core/proto";

// ==================== 通用标识 ====================

message EntityId {
  string value = 1;
  string prefix = 2;  // "agent", "task", "session", "workflow"
}

message Timestamp {
  int64 epoch_millis = 1;
  string timezone = 2;
}

// ==================== 统一结果类型 ====================

message Result {
  bool success = 1;
  oneof payload {
    bytes data = 2;       // 成功时的序列化数据
    ErrorInfo error = 3;  // 失败时的错误信息
  }
}

message ErrorInfo {
  string code = 1;        // 错误码：CONFIG_ERROR, VALIDATION_ERROR, NOT_FOUND...
  string message = 2;
  string detail = 3;      // 可选的详细信息
  map<string, string> metadata = 4;
  bool retryable = 5;
}

// ==================== 错误码枚举 ====================

enum ErrorCode {
  ERROR_CODE_UNSPECIFIED = 0;
  // 通用
  INTERNAL_ERROR = 1;
  VALIDATION_ERROR = 2;
  NOT_FOUND = 3;
  TIMEOUT = 4;
  PERMISSION_DENIED = 5;
  RETRY_EXHAUSTED = 6;
  // LLM
  LLM_API_ERROR = 100;
  LLM_RATE_LIMIT = 101;
  LLM_CONTEXT_TOO_LONG = 102;
  LLM_MODEL_UNAVAILABLE = 103;
  // Tool
  TOOL_NOT_FOUND = 200;
  TOOL_EXECUTION_ERROR = 201;
  TOOL_APPROVAL_REQUIRED = 202;
  TOOL_DANGEROUS_BLOCKED = 203;
  // Agent
  AGENT_NOT_FOUND = 300;
  AGENT_BUSY = 301;
  AGENT_FAILED = 302;
  // Task
  TASK_CANCELLED = 400;
  TASK_DEPENDENCY_FAILED = 401;
  // Workflow
  WORKFLOW_CYCLE_DETECTED = 500;
  WORKFLOW_STEP_FAILED = 501;
}

// ==================== 消息模型 ====================

enum Role {
  ROLE_UNSPECIFIED = 0;
  SYSTEM = 1;
  USER = 2;
  ASSISTANT = 3;
  TOOL = 4;
}

message Message {
  Role role = 1;
  string content = 2;
  string name = 3;
  string tool_call_id = 4;
  repeated ToolCall tool_calls = 5;
}

message ToolCall {
  string id = 1;
  string name = 2;
  string arguments_json = 3;  // JSON 字符串
}

message TokenUsage {
  int32 prompt_tokens = 1;
  int32 completion_tokens = 2;
  int32 total_tokens = 3;
}

// ==================== 键值对（通用元数据） ====================

message Metadata {
  map<string, string> entries = 1;
}
```

### 2.2 event.proto — 事件系统

```protobuf
syntax = "proto3";
package everflow.core;

import "core/common.proto";

// ==================== 事件基础 ====================

message Event {
  string event_id = 1;
  string event_type = 2;     // 全限定类型名，如 "agent.started"
  string source = 3;         // 事件来源模块
  Timestamp timestamp = 4;
  bytes payload = 5;         // 事件体（各事件类型自定义 proto 序列化）
  Metadata metadata = 6;
}

// 事件类型采用 "domain.action" 命名约定，不用枚举
// 这样新增事件类型不需要修改协议文件
//
// 预定义事件类型：
//   agent.started, agent.completed, agent.failed
//   task.created, task.completed, task.cancelled
//   workflow.started, workflow.completed
//   tool.executed
//   scheduler.job_triggered
//   channel.message_received

// ==================== 预定义事件体 ====================

message AgentStartedPayload {
  string agent_id = 1;
  string agent_name = 2;
  string session_id = 3;
}

message AgentCompletedPayload {
  string agent_id = 1;
  string task_id = 2;
  string status = 3;
  int64 duration_ms = 4;
  TokenUsage token_usage = 5;
}

message TaskCreatedPayload {
  string task_id = 1;
  string task_type = 2;
  string assigned_agent = 3;
}

message TaskCompletedPayload {
  string task_id = 1;
  bool success = 2;
  int64 duration_ms = 3;
}

message ToolExecutedPayload {
  string tool_name = 1;
  string agent_id = 2;
  bool success = 3;
  int64 duration_ms = 4;
}

message WorkflowStartedPayload {
  string workflow_id = 1;
  string workflow_name = 2;
  int32 total_steps = 3;
}

message WorkflowCompletedPayload {
  string workflow_id = 1;
  bool success = 2;
  int32 completed_steps = 3;
  int64 duration_ms = 4;
}
```

### 2.3 hook.proto — Hook 系统

```protobuf
syntax = "proto3";
package everflow.core;

import "core/common.proto";

enum HookTrigger {
  HOOK_TRIGGER_UNSPECIFIED = 0;
  // LLM
  PRE_LLM_CALL = 1;
  POST_LLM_CALL = 2;
  // Tool
  PRE_TOOL_USE = 3;
  POST_TOOL_USE = 4;
  // Agent
  ON_AGENT_START = 5;
  ON_AGENT_STOP = 6;
  ON_AGENT_ERROR = 7;
  // Task
  ON_TASK_CREATE = 8;
  ON_TASK_COMPLETE = 9;
  // Workflow
  ON_WORKFLOW_START = 10;
  ON_WORKFLOW_STEP = 11;
  ON_WORKFLOW_END = 12;
}

message HookContext {
  HookTrigger trigger = 1;
  string agent_id = 2;
  string task_id = 3;
  string session_id = 4;
  ToolCall tool_call = 5;
  string tool_result = 6;
  string error_message = 7;
  Metadata metadata = 8;
  bytes request_payload = 9;   // 原始请求（序列化）
  bytes response_payload = 10; // 原始响应（序列化）
}

message HookResult {
  enum Action {
    CONTINUE = 0;
    MODIFY = 1;
    ABORT = 2;
    RETRY = 3;
  }
  Action action = 1;
  HookContext modified_context = 2;  // MODIFY 时使用
  string abort_reason = 3;          // ABORT 时使用
  int64 retry_delay_ms = 4;         // RETRY 时使用
}

// Hook 注册信息（用于 Plugin Manifest）
message HookRegistration {
  string name = 1;
  HookTrigger trigger = 2;
  int32 priority = 3;       // 数字越大越先执行
  bool enabled = 4;
}
```

### 2.4 lifecycle.proto — 生命周期与健康检查

```protobuf
syntax = "proto3";
package everflow.core;

enum LifecycleState {
  LIFECYCLE_CREATED = 0;
  LIFECYCLE_STARTING = 1;
  LIFECYCLE_RUNNING = 2;
  LIFECYCLE_STOPPING = 3;
  LIFECYCLE_STOPPED = 4;
  LIFECYCLE_FAILED = 5;
}

message HealthCheckRequest {}

message HealthCheckResponse {
  enum Status {
    UNKNOWN = 0;
    HEALTHY = 1;
    DEGRADED = 2;
    UNHEALTHY = 3;
  }
  Status status = 1;
  map<string, ComponentHealth> components = 2;
  Timestamp checked_at = 3;
}

message ComponentHealth {
  string name = 1;
  HealthCheckResponse.Status status = 2;
  string message = 3;
  int64 latency_ms = 4;
}
```

### 2.5 Plugin Manifest（替代 Java SPI）

```json
// schemas/plugin.schema.json
{
  "$schema": "http://json-schema.org/draft-07/schema#",
  "title": "Everflow Plugin Manifest",
  "description": "语言无关的插件声明规范，替代 Java SPI",
  "type": "object",
  "required": ["name", "version", "provides"],
  "properties": {
    "name": {
      "type": "string",
      "description": "插件唯一名称"
    },
    "version": {
      "type": "string",
      "pattern": "^\\d+\\.\\d+\\.\\d+$"
    },
    "description": {
      "type": "string"
    },
    "provides": {
      "type": "array",
      "description": "该插件提供的接口实现列表",
      "items": {
        "type": "object",
        "required": ["interface", "implementation", "priority"],
        "properties": {
          "interface": {
            "type": "string",
            "description": "实现的接口全限定名，如 LlmProvider, Tool, MemoryStore"
          },
          "implementation": {
            "type": "string",
            "description": "实现标识名，如 anthropic, openai, file-memory"
          },
          "priority": {
            "type": "integer",
            "default": 0,
            "description": "优先级，数字越大越高"
          },
          "config_schema": {
            "type": "string",
            "description": "该实现的配置 JSON Schema 文件路径"
          }
        }
      }
    },
    "requires": {
      "type": "array",
      "description": "依赖的其他插件",
      "items": {
        "type": "object",
        "properties": {
          "name": { "type": "string" },
          "version": { "type": "string" }
        }
      }
    },
    "hooks": {
      "type": "array",
      "description": "注册的 Hook",
      "items": {
        "type": "object",
        "properties": {
          "name": { "type": "string" },
          "trigger": { "type": "string" },
          "priority": { "type": "integer", "default": 0 }
        }
      }
    }
  }
}
```

示例 — Anthropic LLM 插件清单：

```json
{
  "name": "everflow-llm-anthropic",
  "version": "1.0.0",
  "description": "Anthropic Claude LLM Provider",
  "provides": [
    {
      "interface": "LlmProvider",
      "implementation": "anthropic",
      "priority": 10,
      "config_schema": "anthropic-config.schema.json"
    }
  ],
  "requires": [],
  "hooks": []
}
```

### 2.6 配置 JSON Schema

```json
// schemas/everflow.schema.json
{
  "$schema": "http://json-schema.org/draft-07/schema#",
  "title": "Everflow Configuration",
  "type": "object",
  "properties": {
    "engine": {
      "type": "object",
      "properties": {
        "name": { "type": "string", "default": "everflow" },
        "timezone": { "type": "string", "default": "UTC" },
        "max_concurrent_agents": { "type": "integer", "default": 5, "minimum": 1 },
        "default_timeout_ms": { "type": "integer", "default": 1800000 }
      }
    },
    "llm": {
      "type": "object",
      "properties": {
        "default_provider": { "type": "string" },
        "providers": {
          "type": "object",
          "additionalProperties": {
            "$ref": "#/definitions/ProviderConfig"
          }
        }
      }
    },
    "memory": {
      "type": "object",
      "properties": {
        "storage_path": { "type": "string", "default": "./memory" },
        "retrieval_provider": {
          "type": "string",
          "enum": ["pageindex", "vector", "keyword"],
          "default": "keyword"
        }
      }
    },
    "agents": {
      "type": "object",
      "additionalProperties": {
        "$ref": "#/definitions/AgentConfig"
      }
    },
    "scheduler": {
      "type": "object",
      "properties": {
        "enabled": { "type": "boolean", "default": true },
        "timezone": { "type": "string", "default": "Asia/Shanghai" },
        "heartbeat_interval_ms": { "type": "integer", "default": 1800000 }
      }
    }
  },
  "definitions": {
    "ProviderConfig": {
      "type": "object",
      "required": ["api_key"],
      "properties": {
        "api_key": { "type": "string" },
        "base_url": { "type": "string" },
        "default_model": { "type": "string" },
        "timeout_ms": { "type": "integer", "default": 60000 }
      }
    },
    "AgentConfig": {
      "type": "object",
      "properties": {
        "model": { "type": "string" },
        "temperature": { "type": "number", "minimum": 0, "maximum": 2, "default": 0.7 },
        "max_tokens": { "type": "integer", "minimum": 1, "default": 4096 },
        "tools": { "type": "array", "items": { "type": "string" } },
        "system_prompt": { "type": "string" },
        "timeout_ms": { "type": "integer" }
      }
    }
  }
}
```

---

## 3. Phase 1 — LLM 与工具协议

### 3.1 llm.proto

```protobuf
syntax = "proto3";
package everflow.llm;

import "core/common.proto";

// ==================== 模型信息 ====================

message ModelInfo {
  string id = 1;
  string display_name = 2;
  string provider = 3;
  int32 context_window = 4;
  int32 max_output_tokens = 5;
  bool supports_tools = 6;
  bool supports_vision = 7;
  bool supports_thinking = 8;
  double input_price_per_million = 9;
  double output_price_per_million = 10;
}

// ==================== 请求/响应 ====================

message CompletionRequest {
  string model = 1;
  repeated everflow.core.Message messages = 2;
  double temperature = 3;
  int32 max_tokens = 4;
  repeated ToolDefinition tools = 5;
  ToolChoice tool_choice = 6;
  ThinkingConfig thinking = 7;
  repeated string stop_sequences = 8;
  string system = 9;
  string user_id = 10;
  // 扩展字段（各 Provider 特有参数）
  map<string, string> extra_params = 15;
}

message ToolDefinition {
  string name = 1;
  string description = 2;
  string parameters_json_schema = 3;  // JSON Schema 字符串
}

message ToolChoice {
  enum Type {
    AUTO = 0;
    NONE = 1;
    REQUIRED = 2;
    SPECIFIC = 3;
  }
  Type type = 1;
  string specific_tool_name = 2;  // type=SPECIFIC 时使用
}

message ThinkingConfig {
  bool enabled = 1;
  int32 budget_tokens = 2;
}

message CompletionResponse {
  string id = 1;
  string model = 2;
  string content = 3;
  repeated everflow.core.ToolCall tool_calls = 4;
  string thinking = 5;
  everflow.core.TokenUsage usage = 6;
  StopReason stop_reason = 7;
  int64 created_at = 8;
}

enum StopReason {
  STOP_REASON_UNSPECIFIED = 0;
  END_TURN = 1;
  MAX_TOKENS = 2;
  STOP_SEQUENCE = 3;
  TOOL_USE = 4;
}

// 流式响应
message CompletionChunk {
  string delta = 1;
  bool is_complete = 2;
  ToolCallDelta tool_call_delta = 3;
  everflow.core.TokenUsage usage = 4;  // 仅最后一块
}

message ToolCallDelta {
  int32 index = 1;
  string id = 2;
  string name = 3;
  string arguments_delta = 4;
}

// ==================== LLM Service（分布式预留） ====================

service LlmService {
  rpc Complete(CompletionRequest) returns (CompletionResponse);
  rpc StreamComplete(CompletionRequest) returns (stream CompletionChunk);
  rpc CountTokens(CountTokensRequest) returns (CountTokensResponse);
  rpc ListModels(ListModelsRequest) returns (ListModelsResponse);
}

message CountTokensRequest {
  string model = 1;
  repeated everflow.core.Message messages = 2;
}

message CountTokensResponse {
  int32 token_count = 1;
}

message ListModelsRequest {
  string provider = 1;  // 可选，过滤特定 provider
}

message ListModelsResponse {
  repeated ModelInfo models = 1;
}
```

### 3.2 tool.proto

```protobuf
syntax = "proto3";
package everflow.tool;

import "core/common.proto";

// ==================== 工具定义 ====================

enum ToolCategory {
  TOOL_CATEGORY_UNSPECIFIED = 0;
  FILE = 1;
  SEARCH = 2;
  SHELL = 3;
  WEB = 4;
  LSP = 5;
  AGENT = 6;
  GIT = 7;
  OTHER = 99;
}

message ToolSpec {
  string name = 1;
  string description = 2;
  ToolCategory category = 3;
  string parameters_json_schema = 4;  // 参数 JSON Schema
  bool requires_approval = 5;
}

// ==================== 执行结果 ====================

message ToolResult {
  oneof result {
    ToolSuccess success = 1;
    ToolError error = 2;
    ToolNeedsApproval needs_approval = 3;
  }
}

message ToolSuccess {
  string output = 1;
  map<string, string> metadata = 2;
}

message ToolError {
  string message = 1;
  string code = 2;
  bool retryable = 3;
}

message ToolNeedsApproval {
  string reason = 1;
  string pending_args_json = 2;
}

// ==================== 执行上下文 ====================

message ToolExecutionContext {
  string agent_id = 1;
  string session_id = 2;
  string call_id = 3;
  string user_id = 4;
  string working_directory = 5;
}

// ==================== 权限策略 ====================

message ToolPolicy {
  repeated string allow = 1;
  repeated string deny = 2;
  repeated string require_approval = 3;
  PathRestrictions path_restrictions = 4;
  DangerousOpsConfig dangerous_ops = 5;
}

message PathRestrictions {
  repeated string allowed_paths = 1;
  repeated string denied_patterns = 2;
}

message DangerousOpsConfig {
  bool allow_dangerous = 1;
  bool require_confirmation = 2;
  int32 confirmation_timeout_seconds = 3;
  repeated string allowed_patterns = 4;
  repeated string additional_dangerous_patterns = 5;
}

// ==================== Tool Service ====================

service ToolService {
  rpc Execute(ToolExecuteRequest) returns (ToolResult);
  rpc ExecuteParallel(ToolExecuteParallelRequest) returns (ToolExecuteParallelResponse);
  rpc ListTools(ListToolsRequest) returns (ListToolsResponse);
}

message ToolExecuteRequest {
  string tool_name = 1;
  string arguments_json = 2;
  ToolExecutionContext context = 3;
}

message ToolExecuteParallelRequest {
  repeated ToolExecuteRequest requests = 1;
}

message ToolExecuteParallelResponse {
  repeated ToolResult results = 1;
}

message ListToolsRequest {
  ToolCategory category = 1;  // 可选过滤
  ToolPolicy policy = 2;      // 可选策略过滤
}

message ListToolsResponse {
  repeated ToolSpec tools = 1;
}
```

### 3.3 memory.proto

```protobuf
syntax = "proto3";
package everflow.memory;

import "core/common.proto";

// ==================== 记忆模型 ====================

enum MemoryType {
  MEMORY_TYPE_UNSPECIFIED = 0;
  NOTE = 1;
  TASK_RESULT = 2;
  CONVERSATION = 3;
  LEARNING = 4;
  DECISION = 5;
  ERROR_RECORD = 6;
  SYSTEM_RECORD = 7;
}

message MemoryEntry {
  string id = 1;
  string path = 2;
  string content = 3;
  MemoryType type = 4;
  repeated string tags = 5;
  map<string, string> metadata = 6;
  int64 created_at = 7;
  int64 updated_at = 8;
  int64 expires_at = 9;  // 0 = 永不过期
  string source = 10;
}

message SearchResult {
  MemoryEntry entry = 1;
  float score = 2;
  repeated string highlights = 3;
}

// ==================== 智慧模型 ====================

enum WisdomCategory {
  WISDOM_CATEGORY_UNSPECIFIED = 0;
  PATTERN = 1;
  CONVENTION = 2;
  PITFALL = 3;
  BEST_PRACTICE = 4;
  TOOL_USAGE = 5;
  DOMAIN = 6;
}

message WisdomEntry {
  string id = 1;
  string content = 2;
  WisdomCategory category = 3;
  string source = 4;
  repeated string tags = 5;
  float confidence = 6;
  int32 usage_count = 7;
  int64 created_at = 8;
}

// ==================== 检索模型（PageIndex） ====================

message RetrievalResult {
  string title = 1;
  string node_id = 2;
  repeated RelevantContent relevant_contents = 3;
  string reasoning_path = 4;
}

message RelevantContent {
  int32 page_index = 1;
  string content = 2;
}

message TreeNode {
  string title = 1;
  string node_id = 2;
  int32 page_index = 3;
  string text = 4;
  repeated TreeNode children = 5;
}

// ==================== Memory Service ====================

service MemoryService {
  rpc Save(SaveMemoryRequest) returns (SaveMemoryResponse);
  rpc Get(GetMemoryRequest) returns (MemoryEntry);
  rpc Search(SearchMemoryRequest) returns (SearchMemoryResponse);
  rpc Delete(DeleteMemoryRequest) returns (DeleteMemoryResponse);
  // 智慧
  rpc SaveWisdom(SaveWisdomRequest) returns (SaveWisdomResponse);
  rpc GetRelevantWisdom(GetWisdomRequest) returns (GetWisdomResponse);
  // 文档检索
  rpc IndexDocument(IndexDocumentRequest) returns (IndexDocumentResponse);
  rpc Retrieve(RetrieveRequest) returns (RetrieveResponse);
}

message SaveMemoryRequest { MemoryEntry entry = 1; }
message SaveMemoryResponse { string id = 1; }
message GetMemoryRequest { string id = 1; }
message SearchMemoryRequest {
  string query = 1;
  int32 limit = 2;
  float min_score = 3;
  MemoryType type_filter = 4;
  repeated string tag_filter = 5;
}
message SearchMemoryResponse { repeated SearchResult results = 1; }
message DeleteMemoryRequest { string id = 1; }
message DeleteMemoryResponse { bool success = 1; }
message SaveWisdomRequest { WisdomEntry entry = 1; }
message SaveWisdomResponse { string id = 1; }
message GetWisdomRequest {
  string query = 1;
  int32 limit = 2;
  WisdomCategory category = 3;
}
message GetWisdomResponse { repeated WisdomEntry entries = 1; }
message IndexDocumentRequest { string document_path = 1; }
message IndexDocumentResponse { string doc_id = 1; }
message RetrieveRequest {
  string doc_id = 1;
  string query = 2;
  bool thinking = 3;
}
message RetrieveResponse { repeated RetrievalResult results = 1; }
```

---

## 4. Phase 2 — Agent 系统协议

### 4.1 agent.proto

```protobuf
syntax = "proto3";
package everflow.agent;

import "core/common.proto";
import "tool/tool.proto";

// ==================== Agent 规格 ====================

message AgentSpec {
  string name = 1;
  string display_name = 2;
  string description = 3;
  string model = 4;
  double temperature = 5;
  int32 max_tokens = 6;
  string system_prompt = 7;
  repeated string tools = 8;
  everflow.tool.ToolPolicy tool_policy = 9;
  int64 timeout_ms = 10;
  AgentRole role = 11;
  map<string, string> extra = 12;
}

enum AgentRole {
  AGENT_ROLE_UNSPECIFIED = 0;
  COORDINATOR = 1;    // 协调器（如 Sisyphus）
  SPECIALIST = 2;     // 专家（如 Developer, Researcher）
  ADVISOR = 3;        // 顾问（如 Oracle）
  EXECUTOR = 4;       // 执行者
}

// ==================== Agent 状态 ====================

enum AgentState {
  AGENT_STATE_UNSPECIFIED = 0;
  IDLE = 1;
  EXECUTING = 2;
  WAITING_TOOL = 3;
  WAITING_APPROVAL = 4;
  COMPLETED = 5;
  FAILED = 6;
  CANCELLED = 7;
}

// ==================== Session ====================

message Session {
  string session_id = 1;
  string agent_name = 2;
  AgentState state = 3;
  string task_description = 4;
  repeated everflow.core.Message messages = 5;
  everflow.core.TokenUsage total_usage = 6;
  int64 created_at = 7;
  int64 updated_at = 8;
  string parent_session_id = 9;  // 父会话（委托场景）
  map<string, string> context = 10;
}

// ==================== 委托 ====================

message DelegationRequest {
  string from_agent = 1;
  string to_agent = 2;
  string task = 3;
  string context = 4;
  int64 timeout_ms = 5;
  bool wait_for_result = 6;
}

message DelegationResponse {
  string session_id = 1;
  bool completed = 2;
  string result = 3;
  everflow.core.ErrorInfo error = 4;
}

// ==================== Agent Service（分布式核心） ====================

service AgentService {
  // 会话管理
  rpc SpawnSession(SpawnSessionRequest) returns (SpawnSessionResponse);
  rpc SendMessage(SendMessageRequest) returns (SendMessageResponse);
  rpc GetSession(GetSessionRequest) returns (Session);
  rpc CancelSession(CancelSessionRequest) returns (CancelSessionResponse);
  rpc WaitSession(WaitSessionRequest) returns (WaitSessionResponse);

  // Agent 管理
  rpc RegisterAgent(RegisterAgentRequest) returns (RegisterAgentResponse);
  rpc ListAgents(ListAgentsRequest) returns (ListAgentsResponse);

  // 委托
  rpc Delegate(DelegationRequest) returns (DelegationResponse);

  // 健康检查
  rpc HealthCheck(everflow.core.HealthCheckRequest) returns (everflow.core.HealthCheckResponse);
}

message SpawnSessionRequest {
  string agent_name = 1;
  string task = 2;
  string context = 3;
  string parent_session_id = 4;
}
message SpawnSessionResponse { string session_id = 1; }

message SendMessageRequest {
  string session_id = 1;
  everflow.core.Message message = 2;
}
message SendMessageResponse {
  everflow.core.Message response = 1;
  AgentState state = 2;
}

message GetSessionRequest { string session_id = 1; }
message CancelSessionRequest {
  string session_id = 1;
  string reason = 2;
  bool cascade = 3;  // 是否级联取消子会话
}
message CancelSessionResponse { bool success = 1; }

message WaitSessionRequest {
  string session_id = 1;
  int64 timeout_ms = 2;
}
message WaitSessionResponse {
  bool completed = 1;
  string result = 2;
  AgentState final_state = 3;
}

message RegisterAgentRequest { AgentSpec spec = 1; }
message RegisterAgentResponse { bool success = 1; }
message ListAgentsRequest {}
message ListAgentsResponse { repeated AgentSpec agents = 1; }
```

### 4.2 task.proto

```protobuf
syntax = "proto3";
package everflow.agent;

import "core/common.proto";

// ==================== 任务状态机 ====================

enum TaskState {
  TASK_STATE_UNSPECIFIED = 0;
  PENDING = 1;
  QUEUED = 2;
  RUNNING = 3;
  WAITING_DEPENDENCY = 4;
  PAUSED = 5;
  COMPLETED = 6;
  FAILED = 7;
  CANCELLED = 8;
  TIMED_OUT = 9;
}

// 合法的状态转换（由各语言实现校验）：
// PENDING → QUEUED → RUNNING → COMPLETED/FAILED/CANCELLED/TIMED_OUT
// RUNNING → PAUSED → RUNNING
// RUNNING → WAITING_DEPENDENCY → RUNNING

message Task {
  string task_id = 1;
  string type = 2;
  string description = 3;
  TaskState state = 4;
  string assigned_agent = 5;
  string result = 6;
  everflow.core.ErrorInfo error = 7;
  int32 priority = 8;
  int64 created_at = 9;
  int64 started_at = 10;
  int64 completed_at = 11;
  int64 timeout_ms = 12;
  repeated string dependencies = 13;  // 依赖的 task_id 列表
  string parent_task_id = 14;
  map<string, string> metadata = 15;
  int32 retry_count = 16;
  int32 max_retries = 17;
}

// 状态转换事件
message TaskTransition {
  string task_id = 1;
  TaskState from_state = 2;
  TaskState to_state = 3;
  string reason = 4;
  everflow.core.Timestamp timestamp = 5;
}
```

---

## 5. Phase 3 — 编排与调度协议

### 5.1 workflow.proto

```protobuf
syntax = "proto3";
package everflow.orchestration;

import "core/common.proto";
import "agent/task.proto";

// ==================== 工作流定义 ====================

message WorkflowDefinition {
  string workflow_id = 1;
  string name = 2;
  string description = 3;
  repeated DAGNode nodes = 4;
  repeated DAGEdge edges = 5;
  map<string, string> variables = 6;  // 工作流变量
  int64 timeout_ms = 7;
}

message DAGNode {
  string node_id = 1;
  string name = 2;
  NodeType type = 3;
  string agent_name = 4;       // type=AGENT_TASK 时
  string task_description = 5;
  map<string, string> config = 6;
  ConditionExpr condition = 7; // 条件执行
}

enum NodeType {
  NODE_TYPE_UNSPECIFIED = 0;
  AGENT_TASK = 1;
  PARALLEL_GROUP = 2;
  DECISION = 3;
  WAIT = 4;
  NOTIFY = 5;
}

message DAGEdge {
  string from_node = 1;
  string to_node = 2;
  string condition = 3;  // 可选的条件表达式
}

message ConditionExpr {
  string expression = 1;  // 简单表达式，如 "${prev.success} == true"
}

// ==================== 工作流状态 ====================

enum WorkflowState {
  WORKFLOW_STATE_UNSPECIFIED = 0;
  WORKFLOW_PENDING = 1;
  WORKFLOW_RUNNING = 2;
  WORKFLOW_PAUSED = 3;
  WORKFLOW_COMPLETED = 4;
  WORKFLOW_FAILED = 5;
  WORKFLOW_CANCELLED = 6;
}

message WorkflowInstance {
  string instance_id = 1;
  string workflow_id = 2;
  WorkflowState state = 3;
  map<string, NodeExecution> node_states = 4;
  int64 started_at = 5;
  int64 completed_at = 6;
  map<string, string> variables = 7;
}

message NodeExecution {
  string node_id = 1;
  everflow.agent.TaskState state = 2;
  string result = 3;
  int64 started_at = 4;
  int64 completed_at = 5;
}

// ==================== Workflow Service ====================

service WorkflowService {
  rpc Create(CreateWorkflowRequest) returns (CreateWorkflowResponse);
  rpc Start(StartWorkflowRequest) returns (StartWorkflowResponse);
  rpc GetStatus(GetWorkflowStatusRequest) returns (WorkflowInstance);
  rpc Cancel(CancelWorkflowRequest) returns (CancelWorkflowResponse);
  rpc Pause(PauseWorkflowRequest) returns (PauseWorkflowResponse);
  rpc Resume(ResumeWorkflowRequest) returns (ResumeWorkflowResponse);
}

message CreateWorkflowRequest { WorkflowDefinition definition = 1; }
message CreateWorkflowResponse { string workflow_id = 1; }
message StartWorkflowRequest {
  string workflow_id = 1;
  map<string, string> variables = 2;
}
message StartWorkflowResponse { string instance_id = 1; }
message GetWorkflowStatusRequest { string instance_id = 1; }
message CancelWorkflowRequest { string instance_id = 1; string reason = 2; }
message CancelWorkflowResponse { bool success = 1; }
message PauseWorkflowRequest { string instance_id = 1; }
message PauseWorkflowResponse { bool success = 1; }
message ResumeWorkflowRequest { string instance_id = 1; }
message ResumeWorkflowResponse { bool success = 1; }
```

### 5.2 scheduler.proto

```protobuf
syntax = "proto3";
package everflow.orchestration;

import "core/common.proto";

message CronJob {
  string job_id = 1;
  string name = 2;
  string cron_expression = 3;
  bool enabled = 4;
  string timezone = 5;
  oneof target {
    string agent_name = 6;
    string workflow_id = 7;
  }
  string task_description = 8;
  int64 last_run_at = 9;
  int64 next_run_at = 10;
  int32 failure_count = 11;
  int32 max_failures = 12;
}

message HeartbeatConfig {
  int64 interval_ms = 1;
  string agent_name = 2;
  string task_description = 3;
}

service SchedulerService {
  rpc AddJob(AddJobRequest) returns (AddJobResponse);
  rpc RemoveJob(RemoveJobRequest) returns (RemoveJobResponse);
  rpc ListJobs(ListJobsRequest) returns (ListJobsResponse);
  rpc PauseJob(PauseJobRequest) returns (PauseJobResponse);
  rpc ResumeJob(ResumeJobRequest) returns (ResumeJobResponse);
  rpc TriggerNow(TriggerNowRequest) returns (TriggerNowResponse);
}

message AddJobRequest { CronJob job = 1; }
message AddJobResponse { string job_id = 1; }
message RemoveJobRequest { string job_id = 1; }
message RemoveJobResponse { bool success = 1; }
message ListJobsRequest { bool include_disabled = 1; }
message ListJobsResponse { repeated CronJob jobs = 1; }
message PauseJobRequest { string job_id = 1; }
message PauseJobResponse { bool success = 1; }
message ResumeJobRequest { string job_id = 1; }
message ResumeJobResponse { bool success = 1; }
message TriggerNowRequest { string job_id = 1; }
message TriggerNowResponse { string task_id = 1; }
```

### 5.3 channel.proto

```protobuf
syntax = "proto3";
package everflow.orchestration;

import "core/common.proto";

enum ChannelType {
  CHANNEL_TYPE_UNSPECIFIED = 0;
  DISCORD = 1;
  TELEGRAM = 2;
  SLACK = 3;
  WEBHOOK = 4;
  CONSOLE = 5;
  WEBSOCKET = 6;
}

message ChannelMessage {
  string message_id = 1;
  ChannelType channel_type = 2;
  string channel_id = 3;
  string sender_id = 4;
  string content = 5;
  int64 timestamp = 6;
  map<string, string> metadata = 7;
  repeated Attachment attachments = 8;
}

message Attachment {
  string name = 1;
  string content_type = 2;
  bytes data = 3;
  string url = 4;
}

message RouteRule {
  string pattern = 1;       // 消息匹配模式
  string target_agent = 2;  // 路由到的 Agent
  int32 priority = 3;
}

service ChannelService {
  rpc SendMessage(SendChannelMessageRequest) returns (SendChannelMessageResponse);
  rpc ReceiveMessages(ReceiveMessagesRequest) returns (stream ChannelMessage);
  rpc AddRoute(AddRouteRequest) returns (AddRouteResponse);
}

message SendChannelMessageRequest {
  ChannelType channel_type = 1;
  string channel_id = 2;
  string content = 3;
  repeated Attachment attachments = 4;
}
message SendChannelMessageResponse { string message_id = 1; }
message ReceiveMessagesRequest { ChannelType channel_type = 1; }
message AddRouteRequest { RouteRule rule = 1; }
message AddRouteResponse { bool success = 1; }
```

---

## 6. DDD 领域建模（语言无关）

协议定义了数据结构，但 DDD 的核心是行为。以下定义各 Bounded Context 的聚合根、领域服务和领域事件的**行为契约**，各语言按此实现。

### 6.1 Bounded Context 划分

```
┌─────────────────────────────────────────────────────────────────────────┐
│                        Everflow Domain Model                            │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                         │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐  │
│  │   Core BC   │  │   LLM BC    │  │  Tool BC    │  │ Memory BC   │  │
│  │             │  │             │  │             │  │             │  │
│  │ • Event     │  │ • Provider  │  │ • Tool      │  │ • Entry     │  │
│  │ • Config    │  │ • Model     │  │ • Policy    │  │ • Wisdom    │  │
│  │ • Hook      │  │ • Embedding │  │ • Executor  │  │ • Retrieval │  │
│  │ • Plugin    │  │             │  │             │  │             │  │
│  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘  └──────┬──────┘  │
│         │                │                │                │          │
│         └────────────────┴────────┬───────┴────────────────┘          │
│                                   │                                    │
│  ┌─────────────┐  ┌──────────────▼──────────────┐  ┌─────────────┐  │
│  │  Task BC    │  │        Agent BC             │  │ Channel BC  │  │
│  │             │  │  (核心聚合，分布式边界)       │  │             │  │
│  │ • Task      │  │                              │  │ • Channel   │  │
│  │ • State     │  │  • AgentSpec (值对象)         │  │ • Route     │  │
│  │ • Queue     │  │  • Session  (聚合根)         │  │ • Message   │  │
│  │             │  │  • Executor (领域服务)        │  │             │  │
│  └──────┬──────┘  │  • Delegation (领域服务)     │  └──────┬──────┘  │
│         │         └──────────────┬───────────────┘         │          │
│         │                        │                         │          │
│         └────────────────────────┼─────────────────────────┘          │
│                                  │                                     │
│  ┌───────────────────────────────▼───────────────────────────────┐    │
│  │                    Orchestration BC                            │    │
│  │                                                               │    │
│  │  • Workflow (聚合根)    • Scheduler (领域服务)                  │    │
│  │  • DAGEngine (领域服务)  • Heartbeat (领域服务)                 │    │
│  └───────────────────────────────────────────────────────────────┘    │
│                                                                         │
└─────────────────────────────────────────────────────────────────────────┘
```

### 6.2 聚合根与行为契约

以下用伪代码定义行为契约（不绑定任何语言语法）：

```
// ==================== Agent BC ====================

// 聚合根：Session
aggregate Session {
  identity: session_id (string)
  
  state:
    agent_spec: AgentSpec
    messages: List<Message>
    current_state: AgentState
    total_usage: TokenUsage
    child_sessions: List<session_id>
    parent_session_id: optional<session_id>
    created_at: timestamp
    
  invariants:
    - messages 列表只能追加，不能修改历史
    - state 转换必须遵循状态机规则
    - cancelled 状态必须级联到所有 child_sessions
    
  commands:
    SendMessage(message) → Message
      pre: state in [IDLE, EXECUTING, WAITING_TOOL]
      post: messages.append(message), emit MessageSent event
      
    Cancel(reason, cascade) → void
      pre: state not in [COMPLETED, FAILED, CANCELLED]
      post: state = CANCELLED, if cascade then cancel all children
      emit: SessionCancelled event
      
    Complete(result) → void
      pre: state == EXECUTING
      post: state = COMPLETED
      emit: SessionCompleted event
      
    Fail(error) → void
      pre: state == EXECUTING
      post: state = FAILED
      emit: SessionFailed event
      
  domain_events:
    SessionCreated { session_id, agent_name, task }
    MessageSent { session_id, message }
    SessionCompleted { session_id, result, usage }
    SessionFailed { session_id, error }
    SessionCancelled { session_id, reason, cascade }
}

// 领域服务：AgentExecutor
domain_service AgentExecutor {
  dependencies: LlmProvider, ToolExecutor, MemoryStore, HookManager, EventBus
  
  execute(session: Session, task: string) → Result<string>:
    1. hookManager.execute(PRE_AGENT_START, context)
    2. loop (无迭代限制):
       a. 构建 messages (system_prompt + history + memory_context)
       b. hookManager.execute(PRE_LLM_CALL, context)
       c. response = llmProvider.complete(request)
       d. hookManager.execute(POST_LLM_CALL, context)
       e. if response.has_tool_calls:
            for each tool_call:
              hookManager.execute(PRE_TOOL_USE, context)
              result = toolExecutor.execute(tool_call)
              hookManager.execute(POST_TOOL_USE, context)
              append tool_result to messages
            continue loop
       f. if response.stop_reason == END_TURN:
            break
    3. hookManager.execute(POST_AGENT_STOP, context)
    4. memoryStore.save(execution_record)
    5. eventBus.publish(AgentCompleted)
    6. return result
}

// 领域服务：DelegationService
domain_service DelegationService {
  dependencies: AgentExecutor, SessionRepository
  
  delegate(request: DelegationRequest) → DelegationResponse:
    1. 创建子 Session (parent = current session)
    2. 启动 AgentExecutor.execute(子 session)
    3. if wait_for_result:
         等待子 session 完成，返回结果
       else:
         返回 session_id，异步执行
}


// ==================== Task BC ====================

// 聚合根：Task
aggregate Task {
  identity: task_id (string)
  
  state:
    description: string
    current_state: TaskState
    assigned_agent: optional<string>
    dependencies: List<task_id>
    result: optional<string>
    error: optional<ErrorInfo>
    retry_count: int
    transitions: List<TaskTransition>  // 审计用
    
  invariants:
    - 状态转换必须合法（见状态机图）
    - dependencies 中的所有 task 必须 COMPLETED 才能进入 RUNNING
    - retry_count <= max_retries
    
  commands:
    Enqueue() → void
      pre: state == PENDING
      post: state = QUEUED
      
    Start(agent_id) → void
      pre: state == QUEUED, all dependencies COMPLETED
      post: state = RUNNING, assigned_agent = agent_id
      
    Complete(result) → void
      pre: state == RUNNING
      post: state = COMPLETED, result = result
      
    Fail(error) → void
      pre: state == RUNNING
      post: if retry_count < max_retries then state = QUEUED, retry_count++
            else state = FAILED, error = error
            
    Cancel(reason, cascade) → void
      pre: state not in [COMPLETED, FAILED, CANCELLED]
      post: state = CANCELLED
      emit: TaskCancelled (if cascade, 通知依赖此 task 的下游 task)
}


// ==================== Orchestration BC ====================

// 聚合根：WorkflowInstance
aggregate WorkflowInstance {
  identity: instance_id (string)
  
  state:
    definition: WorkflowDefinition
    current_state: WorkflowState
    node_executions: Map<node_id, NodeExecution>
    variables: Map<string, string>
    
  invariants:
    - DAG 不能有环（创建时校验）
    - 节点只有在所有前驱节点完成后才能执行
    
  commands:
    Start(variables) → void
      pre: state == PENDING, DAG 无环
      post: state = RUNNING, 启动所有无前驱的节点
      
    CompleteNode(node_id, result) → void
      pre: state == RUNNING, node state == RUNNING
      post: 更新 node state, 检查后继节点是否可启动
            if 所有节点完成 then state = COMPLETED
            
    FailNode(node_id, error) → void
      pre: state == RUNNING
      post: 根据策略决定是否终止整个工作流
      
    Cancel(reason) → void
      post: state = CANCELLED, 取消所有运行中的节点
}

// 领域服务：DAGEngine
domain_service DAGEngine {
  
  buildDAG(definition) → DAG:
    1. 拓扑排序，检测环
    2. 计算关键路径
    3. 标记可并行的节点组
    
  executeDAG(instance, dag) → Result:
    1. 获取所有入度为 0 的节点
    2. 并行执行这些节点
    3. 节点完成后，更新入度，启动新的可执行节点
    4. 重复直到所有节点完成或失败
}
```

### 6.3 状态机定义

```
Task 状态机：

  PENDING ──→ QUEUED ──→ RUNNING ──→ COMPLETED
                │           │
                │           ├──→ FAILED
                │           │      │
                │           │      └──→ QUEUED (retry)
                │           │
                │           ├──→ CANCELLED
                │           │
                │           ├──→ TIMED_OUT
                │           │
                │           ├──→ PAUSED ──→ RUNNING
                │           │
                │           └──→ WAITING_DEPENDENCY ──→ RUNNING
                │
                └──→ CANCELLED


Agent Session 状态机：

  IDLE ──→ EXECUTING ──→ COMPLETED
               │
               ├──→ WAITING_TOOL ──→ EXECUTING
               │
               ├──→ WAITING_APPROVAL ──→ EXECUTING
               │
               ├──→ FAILED
               │
               └──→ CANCELLED


Workflow 状态机：

  PENDING ──→ RUNNING ──→ COMPLETED
                 │
                 ├──→ PAUSED ──→ RUNNING
                 │
                 ├──→ FAILED
                 │
                 └──→ CANCELLED
```

---

## 7. 单体与分布式的统一架构

### 7.1 核心思路：Local-First, Remote-Ready

```
┌─────────────────────────────────────────────────────────────────┐
│                     应用进程（单体模式）                          │
│                                                                 │
│  ┌──────────┐    直接函数调用    ┌──────────┐                   │
│  │ Workflow  │ ──────────────→ │  Agent   │                   │
│  │ Engine   │                  │ Executor │                   │
│  └──────────┘                  └──────────┘                   │
│       │                             │                          │
│       │         EventBus            │                          │
│       └─────── (InMemory) ─────────┘                          │
│                                                                 │
└─────────────────────────────────────────────────────────────────┘

                        ↓ 切换为分布式 ↓

┌──────────────────┐          ┌──────────────────┐
│   Orchestrator   │  gRPC    │   Agent Worker   │
│                  │ ───────→ │                  │
│  WorkflowEngine  │          │  AgentExecutor   │
│  Scheduler       │          │  ToolExecutor    │
│  ChannelManager  │          │  MemoryStore     │
│                  │          │                  │
│  EventBus:       │          │  EventBus:       │
│  NATS/Redis      │          │  NATS/Redis      │
└──────────────────┘          └──────────────────┘
```

### 7.2 接口抽象层（各语言实现）

```
// 所有跨 BC 调用都通过接口，不直接依赖实现

interface AgentGateway {
  spawnSession(request) → session_id
  sendMessage(session_id, message) → response
  waitSession(session_id, timeout) → result
  cancelSession(session_id, reason) → void
}

// 单体实现：直接调用
class LocalAgentGateway implements AgentGateway {
  private agentExecutor: AgentExecutor
  
  spawnSession(request):
    return agentExecutor.spawn(request)  // 进程内调用
}

// 分布式实现：gRPC 调用
class RemoteAgentGateway implements AgentGateway {
  private grpcClient: AgentServiceClient
  
  spawnSession(request):
    return grpcClient.spawnSession(request)  // 远程调用
}

// 使用方完全不感知是本地还是远程
class WorkflowEngine {
  private agentGateway: AgentGateway  // 注入，不关心实现
  
  executeNode(node):
    session_id = agentGateway.spawnSession(...)
    result = agentGateway.waitSession(session_id, timeout)
    return result
}
```

### 7.3 EventBus 的单体/分布式切换

```
interface EventBus {
  publish(event) → void
  subscribe(event_type, handler) → void
  unsubscribe(event_type, handler) → void
}

// 单体：内存实现
class InMemoryEventBus implements EventBus {
  // ConcurrentHashMap + 协程/线程池
}

// 分布式：NATS 实现
class NatsEventBus implements EventBus {
  // NATS JetStream
}

// 分布式：Redis Streams 实现
class RedisEventBus implements EventBus {
  // Redis Streams + Consumer Group
}
```

### 7.4 分布式预留接口

```
// 这些接口在单体阶段提供内存实现，分布式阶段替换

interface StateStore {
  // 状态存储（单体用 ConcurrentHashMap，分布式用 Redis/etcd）
  get(key) → value
  put(key, value, ttl) → void
  delete(key) → void
  compareAndSet(key, expected, new_value) → bool  // CAS 操作
}

interface DistributedLock {
  // 分布式锁（单体用 ReentrantLock，分布式用 Redis/etcd）
  acquire(key, timeout) → LockHandle
  release(handle) → void
  tryAcquire(key) → optional<LockHandle>
}

interface ServiceRegistry {
  // 服务注册（单体不需要，分布式用 Consul/etcd）
  register(service_info) → void
  deregister(service_id) → void
  discover(service_name) → List<ServiceInstance>
  watch(service_name, callback) → void
}

interface TaskDispatcher {
  // 任务分发（单体用本地队列，分布式用消息队列）
  dispatch(task) → void
  claim(worker_id) → optional<Task>
  complete(task_id, result) → void
  fail(task_id, error) → void
}
```

---

## 8. 容灾设计（语言无关）

### 8.1 重试策略

```
// 所有外部调用都应用重试策略
RetryPolicy {
  max_attempts: int
  initial_delay_ms: int
  max_delay_ms: int
  backoff_multiplier: double
  retryable_errors: Set<ErrorCode>
}

// 预定义策略
LLM_RETRY = RetryPolicy(3, 1000, 30000, 2.0, {LLM_API_ERROR, LLM_RATE_LIMIT, TIMEOUT})
TOOL_RETRY = RetryPolicy(2, 500, 5000, 2.0, {TOOL_EXECUTION_ERROR, TIMEOUT})
MEMORY_RETRY = RetryPolicy(3, 200, 2000, 2.0, {INTERNAL_ERROR, TIMEOUT})
```

### 8.2 熔断器

```
CircuitBreaker {
  state: CLOSED | OPEN | HALF_OPEN
  failure_threshold: int (default 5)
  reset_timeout_ms: int (default 30000)
  half_open_max_calls: int (default 3)
  
  execute(action):
    if state == OPEN:
      if elapsed > reset_timeout: state = HALF_OPEN
      else: throw CircuitOpenException
    try:
      result = action()
      on_success()
      return result
    catch:
      on_failure()
      throw
}
```

### 8.3 优雅降级

```
// 降级策略定义
DegradationPolicy {
  // LLM 降级链：opus-4 → sonnet-4 → haiku-4 → 缓存响应
  llm_fallback_chain: ["claude-opus-4", "claude-sonnet-4", "claude-haiku-4", "cache"]
  
  // 记忆降级：PageIndex → 向量检索 → 关键词搜索 → 无记忆
  memory_fallback_chain: ["pageindex", "vector", "keyword", "none"]
  
  // 工具降级：执行失败 → 重试 → 跳过（标记为降级）
  tool_on_failure: RETRY_THEN_SKIP
  
  // 通信降级：主渠道失败 → 备用渠道 → 本地日志
  channel_fallback: ["primary", "backup", "local_log"]
}
```

### 8.4 数据持久化与恢复

```
// 所有关键状态都可序列化为 protobuf，支持：
// 1. 定期快照（Snapshot）
// 2. 事件溯源（Event Sourcing）—— 通过重放 domain events 恢复状态
// 3. WAL（Write-Ahead Log）—— 先写日志再执行

CheckpointManager {
  // 定期保存状态快照
  saveCheckpoint(state) → checkpoint_id
  
  // 从快照恢复
  restoreFromCheckpoint(checkpoint_id) → state
  
  // 从事件日志恢复（更精确）
  replayEvents(from_event_id) → state
}
```

---

## 9. 性能设计

### 9.1 异步优先

所有 I/O 操作必须是异步的：
- Java: CompletableFuture / Virtual Threads (JDK 21+) / Kotlin Coroutines
- Go: goroutine + channel
- TypeScript: async/await + Promise
- Rust: tokio async runtime

### 9.2 并行执行

```
// 工具并行执行
parallel_execute(tool_calls):
  futures = tool_calls.map(call → async execute(call))
  return await_all(futures)

// DAG 节点并行执行
execute_ready_nodes(dag, completed_nodes):
  ready = dag.nodes.filter(n → n.dependencies.all(d → d in completed_nodes))
  futures = ready.map(node → async execute_node(node))
  return await_all(futures)
```

### 9.3 连接池与资源管理

```
// HTTP 连接池（LLM API 调用）
HttpClientPool {
  max_connections_per_host: 10
  idle_timeout_ms: 60000
  connect_timeout_ms: 5000
}

// Agent Session 池
SessionPool {
  max_concurrent_sessions: configurable (default 5)
  queue_capacity: 100
  eviction_policy: LRU
}
```

### 9.4 缓存策略

```
// 多级缓存
L1: 进程内缓存 (ConcurrentHashMap / Caffeine / LRU)
    - Agent 规格
    - 工具定义
    - 配置
    TTL: 5 分钟

L2: 本地文件缓存
    - LLM 响应缓存（相同输入）
    - 记忆搜索结果
    TTL: 1 小时

L3: 外部缓存（分布式预留）
    - Redis
    TTL: 可配置
```

---

## 10. 代码生成与多语言适配

### 10.1 Buf 配置

```yaml
# buf.yaml
version: v2
modules:
  - path: protocols
    name: buf.build/everflow/protocols

breaking:
  use:
    - FILE

lint:
  use:
    - DEFAULT
  except:
    - PACKAGE_VERSION_SUFFIX
```

```yaml
# buf.gen.yaml
version: v2
plugins:
  # Java / Kotlin
  - remote: buf.build/protocolbuffers/java
    out: codegen/java/src/main/java
  - remote: buf.build/grpc/java
    out: codegen/java/src/main/java

  # Go
  - remote: buf.build/protocolbuffers/go
    out: codegen/go
    opt: paths=source_relative
  - remote: buf.build/grpc/go
    out: codegen/go
    opt: paths=source_relative

  # TypeScript
  - remote: buf.build/bufbuild/es
    out: codegen/typescript/src
  - remote: buf.build/connectrpc/es
    out: codegen/typescript/src

  # Rust
  - local: protoc-gen-prost
    out: codegen/rust/src
  - local: protoc-gen-tonic
    out: codegen/rust/src
```

### 10.2 各语言实现指南

| 语言 | 异步模型 | DI 方案 | EventBus 实现 | 构建工具 |
|------|---------|---------|--------------|---------|
| Java/Kotlin | Coroutines / Virtual Threads | 构造函数注入 + Plugin Manifest | SharedFlow / Disruptor | Gradle |
| Go | goroutine + channel | Wire / 手动注入 | Go channel + sync.Map | Go Modules |
| TypeScript | async/await | tsyringe / 手动注入 | EventEmitter / RxJS | pnpm + tsup |
| Rust | tokio async | 手动注入 | tokio::broadcast | Cargo |

### 10.3 实现优先级

```
Phase 0 (协议定义):
  ✅ 定义所有 .proto 文件
  ✅ 定义所有 .schema.json 文件
  ✅ 配置 buf 代码生成
  ✅ 生成各语言的数据结构代码

Phase 0.5 (选择一种语言实现核心):
  选择 Kotlin/Java 作为首个实现语言（JVM 生态最成熟）
  实现 Core BC: EventBus, HookManager, ConfigLoader, PluginRegistry
  实现 LLM BC: AnthropicProvider
  实现 Tool BC: 基础文件工具
  实现 Memory BC: FileMemoryStore

Phase 1-6:
  按原设计文档的阶段顺序实现
  每个阶段完成后，协议层已经固定，其他语言可以并行适配
```

---

## 11. 总结：与原设计的对应关系

| 原设计概念 | 协议驱动方案 | 优势 |
|-----------|-------------|------|
| Kotlin SPI | Plugin Manifest (JSON) | 语言无关，运行时发现 |
| kotlinx.serialization | Protocol Buffers | 跨语言，高性能，向后兼容 |
| Kotlin Coroutines | 各语言异步原语 | 不绑定 JVM |
| InMemoryEventBus | EventBus 接口 + 多实现 | 单体/分布式无缝切换 |
| Kotlin DSL 配置 | JSON Schema + YAML/JSON 配置文件 | 语言无关，可校验 |
| Gradle 多模块 | 协议层独立 + 各语言构建工具 | 不绑定构建系统 |
| 直接函数调用 | Gateway 接口（Local/Remote） | Agent 可独立部署 |
| 框架适配器 | 各语言框架的 DI 桥接 | 协议不变，适配层薄 |

核心原则：**协议是唯一的真相来源（Single Source of Truth）**。所有语言的实现都必须遵循协议定义的数据结构、状态机和行为契约。


---

## 12. Phase 5 — 高级特性协议（补充）

Phase 5 新增了两个协议文件：

### 12.1 collaboration.proto（多 Agent 协作）

覆盖原设计文档中的：
- 补充-多Agent协作与后台任务.md → `BackgroundTask`, `SmartDelegateRequest`, `TodoItem`
- 补充-Agent组模板与并行Session.md → `AgentGroupTemplate`, `GroupExecutionStrategy`
- 补充-Agent间通信与协作.md → `AgentMessage`, `BlackboardEntry`

关键设计：
- `TaskCategory` 枚举实现智能委托（根据任务类别自动选择最佳 Agent/模型）
- `AgentGroupTemplate` 支持定义可复用的 Agent 组模板
- `BlackboardEntry` 实现共享黑板模式（Agent 间共享中间结果）
- `TodoItem` + `TodoStatus` 实现 TODO 强制执行系统

### 12.2 observe.proto（可观测性）

覆盖原设计文档中的：
- 补充-可观测性与链路追踪.md → `Trace`, `Span`, `LlmSpanDetail`, `TokenUsageSummary`
- 补充-审计回放与追踪系统.md → `AuditEntry`, `AuditSeverity`

关键设计：
- `TraceContext` 支持跨协程/线程/进程的追踪上下文传播
- `LlmSpanDetail` 记录完整的 LLM 调用细节（Token 明细、成本、延迟分解）
- `MetricPoint` 采用 Prometheus 风格的标签化指标
- `AuditEntry` 记录所有安全敏感操作

---

## 13. Phase 6 — 容灾与分布式预留协议（补充）

### 13.1 resilience.proto

覆盖原设计文档中的：
- 补充-容灾设计.md → `CircuitBreakerConfig`, `RetryPolicy`, `DegradationPolicy`, `Checkpoint`
- 补充-并发控制设计.md → `DistributedLockService`, `StateStoreService`
- 深度分析报告-2026.02.md §7 → `ServiceRegistryService`, `TaskDispatcherService`

关键设计：
- `StateStoreService` — 单体用 ConcurrentHashMap，分布式用 Redis/etcd
- `DistributedLockService` — 单体用 ReentrantLock/Mutex，分布式用 Redis/etcd
- `ServiceRegistryService` — 分布式服务发现预留（单体阶段不需要）
- `TaskDispatcherService` — 单体用本地队列，分布式用消息队列
- `Checkpoint` — 支持状态快照和事件溯源恢复

---

## 14. 完整协议文件清单

| 文件 | Phase | 对应原设计文档 |
|------|-------|---------------|
| core/common.proto | 0 | 模块-核心.md (Result, Message, ToolCall, ErrorCode) |
| core/event.proto | 0 | 模块-核心.md (EventBus, Event) |
| core/hook.proto | 0 | 模块-核心.md (Hook, HookTrigger, HookContext) |
| core/lifecycle.proto | 0 | 系统架构总览.md (Lifecycle, HealthCheck) |
| llm/llm.proto | 1 | 模块-LLM.md (LlmProvider, CompletionRequest/Response) |
| tool/tool.proto | 1 | 模块-工具.md (Tool, ToolPolicy, ToolExecutor) |
| memory/memory.proto | 1 | 模块-记忆.md (MemoryStore, WisdomStore, DocumentRetriever) |
| agent/agent.proto | 2 | 模块-Agent.md (AgentSpec, Session, DelegationService) |
| agent/task.proto | 2 | 模块-任务.md (Task, TaskState, TaskTransition) |
| orchestration/workflow.proto | 3 | 模块-工作流.md (Workflow, DAG, WorkflowEngine) |
| orchestration/scheduler.proto | 3 | 模块-调度.md (CronJob, Heartbeat) |
| orchestration/channel.proto | 3 | 模块-通信.md (Channel, Message, RouteRule) |
| collaboration/collaboration.proto | 5 | 补充-多Agent协作, Agent组模板, Agent间通信 |
| observe/observe.proto | 5 | 补充-可观测性与链路追踪, 审计回放 |
| resilience/resilience.proto | 6 | 补充-容灾设计, 并发控制, 深度分析报告§7 |

共 15 个 proto 文件，覆盖原设计文档中所有 Phase 的核心数据结构和服务接口。
