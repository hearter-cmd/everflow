# 补充 - 借鉴 Claude Code 沙箱与运维体系

> 深度研究 [Claude Code](https://github.com/anthropics/claude-code) 后提炼的沙箱/容器/自动化/诊断设计优秀实践
> 聚焦：Bash 沙箱、DevContainer、防火墙、自动更新、数据隐私、**分布式集群运维**

---

## 1. Bash 沙箱环境

```
Bash 沙箱架构：

Agent 请求执行 Bash 命令
  → Permission System 检查（allow/ask/deny + 通配符 + 复合命令检测）
  → Sandbox 决策（沙箱模式？企业策略？）
  → 沙箱执行环境
    ├── 网络隔离（iptables 出站白名单）
    ├── 文件系统隔离（只读挂载项目目录）
    └── 资源限制（内存/CPU/超时）
```

```kotlin
data class SandboxConfig(
    val enabled: Boolean = false,
    val allowUnsandboxedCommands: Boolean = true,  // 企业策略可禁止绕过
    val shellPrefix: String? = null,               // 命令包装前缀
    val allowedDomains: List<String> = listOf(
        "github.com", "registry.npmjs.org", "api.anthropic.com"
    ),
    val mounts: List<MountConfig> = emptyList()
)
```

---

## 2. DevContainer 配置（可复现开发环境）

Claude Code 的 DevContainer 设计是**安全开发环境**的范例：
- 基于 node:20 + Debian
- init-firewall.sh 脚本：ipset + iptables 默认 DROP 出站策略
- 白名单域名解析放行
- 预装 git、gh、jq、vim、zsh、fzf 等工具
- 支持 Docker + Podman 跨平台

---

## 3. 自动更新与版本管理

```kotlin
class AutoUpdater(private val channel: ReleaseChannel) {
    // 双通道发布：Stable（每周/双周）+ Latest（每周多次）
    // 启动时后台检查更新，不阻塞用户
    // 感知安装方式的更新命令（Homebrew/NPM/Binary/Docker）
    
    suspend fun checkOnStartup() {
        launch(Dispatchers.IO) {
            val latest = fetchLatestVersion(channel)
            if (latest > Version.current()) {
                downloadInBackground(latest)
                notifyUser("Update available: ${Version.current()} → $latest")
            }
        }
    }
}
```

---

## 4. 数据隐私与安全

```kotlin
data class PrivacyConfig(
    val analyticsEnabled: Boolean = true,
    val sanitizeAnalytics: Boolean = true,   // MCP 工具名等敏感信息脱敏
    val dataRetentionDays: Int = 30,
    val noModelTraining: Boolean = true,
    val managedDataPolicy: DataPolicy? = null // 企业可强制数据策略
)

class DataSanitizer {
    fun sanitize(event: AnalyticsEvent): AnalyticsEvent {
        return event.copy(
            mcpToolNames = null,
            filePaths = event.filePaths?.map { anonymizePath(it) },
            commandArgs = event.commandArgs?.map { redactSecrets(it) }
        )
    }
}
```

---

## 5. Doctor 诊断系统

```kotlin
class DoctorDiagnostics {
    fun runAllChecks(): DiagnosisReport {
        return DiagnosisReport(listOf(
            checkInstallation(), checkJavaVersion(), checkGitAvailable(),
            checkConfigValid(), checkConfigHierarchy(),
            checkUnreachablePermissionRules(),  // ← Claude Code 独创
            checkLlmApiConnectivity(), checkMcpServers(),
            checkDiskSpace(), checkSessionStorage(), checkMemoryUsage(),
            checkSandboxAvailable(), checkPluginVersions(), checkForUpdates()
        ))
    }
}
```

---

## 6. 7x24 运行增强

```kotlin
class LongRunningEnhancements {
    // 上下文窗口自动压缩 — 98% 阈值
    val contextAutoCompact = ContextWindowManager(autoCompactThreshold = 0.98)
    
    // 会话错误自动恢复
    val errorRecovery = AutoErrorRecovery(strategies = listOf(
        PromptTooLongRecovery(compactAndRetry = true),
        ConflictRecovery(retryWithBackoff = true),
        MissingToolResultRecovery(requestAgain = true),
        EmptyMessageRecovery(sanitizeAndRetry = true)
    ))
}
```

---

## 7. 🆕 分布式集群运维（Everflow 扩展设计）

> Claude Code 是单机应用，无集群运维需求。Everflow 的跨机器节点通信架构需要完整的**分布式集群运维**能力。

### 7.1 集群健康监控

```
分布式集群监控架构：

┌─────────────────────────────────────────────────────────┐
│  Cluster Monitor（集群监控器）— 运行在主节点                │
│                                                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Node Health Dashboard                            │   │
│  │                                                   │   │
│  │  Node-A (Machine 1)  ● Online   CPU: 45%  Mem: 60% │
│  │  Node-B (Machine 2)  ● Online   CPU: 30%  Mem: 45% │
│  │  Node-C (Machine 3)  ○ Offline  Last seen: 5m ago  │
│  │                                                   │   │
│  │  Active Agents: 12    Active Tasks: 8              │   │
│  │  Message Hub: ● Healthy  Throughput: 1.2k msg/s   │   │
│  │  Pending Messages: 23  Failed Deliveries: 0       │   │
│  └──────────────────────────────────────────────────┘   │
│                                                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Alert Rules                                      │   │
│  │  • 节点离线 > 30s → 触发故障转移                    │   │
│  │  • 消息积压 > 1000 → 扩容告警                      │   │
│  │  • Agent 错误率 > 5% → 自动重启                    │   │
│  │  • 主节点失联 → 自动选举新主节点                    │   │
│  └──────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────┘
```

### 7.2 节点故障转移

```kotlin
/**
 * 节点故障转移管理器
 */
class NodeFailoverManager(
    private val nodeRegistry: NodeRegistry,
    private val messageBus: MessageBus,
    private val taskDispatcher: TaskDispatcher
) {
    
    /**
     * 检测节点故障并自动转移
     */
    suspend fun onNodeOffline(nodeId: String) {
        // 1. 获取该节点上的所有活跃任务
        val activeTasks = taskDispatcher.getTasksByNode(nodeId)
        
        // 2. 获取可用的替代节点
        val availableNodes = nodeRegistry.discover(
            NodeFilter(status = NodeStatus.ACTIVE, excludeNodes = setOf(nodeId))
        )
        
        // 3. 重新分配任务
        activeTasks.forEach { task ->
            val targetNode = taskDispatcher.findBestNode(task, availableNodes)
            taskDispatcher.reassign(task.id, targetNode.nodeId)
            
            // 通过消息总线通知新节点
            messageBus.send(Envelope(
                toNodeId = targetNode.nodeId,
                type = MessageType.REQUEST,
                payload = TaskReassignment(task, reason = "node_failover")
            ))
        }
        
        // 4. 通知主节点更新全局视图
        messageBus.send(Envelope(
            toAgentId = "master-planner",
            type = MessageType.EVENT,
            payload = NodeFailoverEvent(nodeId, activeTasks.size, availableNodes.size)
        ))
    }
    
    /**
     * 主节点故障 — 自动选举
     */
    suspend fun onMasterOffline() {
        val election = MasterElection(nodeRegistry)
        val result = election.campaign(localNodeId)
        
        when (result) {
            ElectionResult.ELECTED -> {
                // 成为新主节点，恢复全局状态
                recoverGlobalState()
                messageBus.broadcast(Envelope(
                    type = MessageType.EVENT,
                    payload = NewMasterEvent(localNodeId)
                ))
            }
            ElectionResult.FOLLOWER -> {
                // 等待新主节点指令
            }
        }
    }
}
```

### 7.3 Message Hub 运维

```kotlin
/**
 * 消息总线运维 — 确保跨节点通信可靠
 */
class MessageHubOperations {
    
    /**
     * 消息持久化 — 防止消息丢失
     */
    data class MessagePersistenceConfig(
        val enabled: Boolean = true,
        val storage: StorageType = StorageType.DISK,  // DISK / REDIS / KAFKA
        val retentionHours: Int = 24,
        val maxQueueSize: Int = 10_000
    )
    
    /**
     * 消息重试策略
     */
    data class RetryPolicy(
        val maxRetries: Int = 3,
        val backoffMs: Long = 1000,
        val backoffMultiplier: Double = 2.0,
        val deadLetterQueue: Boolean = true  // 重试耗尽后进入死信队列
    )
    
    /**
     * 消息总线健康检查
     */
    fun healthCheck(): MessageHubHealth {
        return MessageHubHealth(
            status = if (isHealthy()) HealthStatus.UP else HealthStatus.DOWN,
            connectedNodes = getConnectedNodeCount(),
            pendingMessages = getPendingMessageCount(),
            throughput = getMessageThroughput(),
            failedDeliveries = getFailedDeliveryCount()
        )
    }
}
```

### 7.4 分布式 Doctor 诊断

```kotlin
/**
 * 扩展 Doctor 诊断 — 增加分布式集群检查
 */
class DistributedDoctorDiagnostics {
    
    fun runClusterChecks(): DiagnosisReport {
        return DiagnosisReport(listOf(
            // === 集群基础 ===
            checkMessageHubConnectivity(),
            checkNodeRegistryHealth(),
            checkMasterNodeStatus(),
            
            // === 节点健康 ===
            checkAllNodesReachable(),
            checkNodeResourceUsage(),
            checkAgentDistribution(),
            
            // === 通信健康 ===
            checkMessageDeliveryRate(),
            checkMessageLatency(),
            checkDeadLetterQueue(),
            
            // === 安全 ===
            checkTlsCertificateExpiry(),
            checkPermissionTokenValidity(),
            checkCrossNodeAuthStatus(),
            
            // === 群组 ===
            checkActiveGroups(),
            checkOrphanedGroups(),
            checkGroupMemberConsistency()
        ))
    }
    
    /**
     * 跨节点延迟检测
     */
    private fun checkMessageLatency(): DiagnosisCheck {
        val latencies = measureLatencyToAllNodes()
        val maxLatency = latencies.values.maxOrNull() ?: 0L
        
        return when {
            maxLatency < 100 -> DiagnosisCheck.ok("Cross-node latency", "Max: ${maxLatency}ms")
            maxLatency < 500 -> DiagnosisCheck.warning("Cross-node latency", 
                "Max: ${maxLatency}ms — may affect real-time collaboration")
            else -> DiagnosisCheck.error("Cross-node latency",
                "Max: ${maxLatency}ms — consider network optimization")
        }
    }
}
```

### 7.5 集群滚动更新

```kotlin
/**
 * 集群滚动更新 — 零停机升级
 */
class ClusterRollingUpdate(
    private val nodeRegistry: NodeRegistry,
    private val taskDispatcher: TaskDispatcher
) {
    
    /**
     * 滚动更新流程：
     * 1. 暂停向目标节点分配新任务
     * 2. 等待目标节点当前任务完成（或迁移）
     * 3. 更新目标节点
     * 4. 验证目标节点健康
     * 5. 恢复任务分配
     * 6. 对下一个节点重复
     */
    suspend fun rollingUpdate(
        targetVersion: String,
        strategy: UpdateStrategy = UpdateStrategy.ONE_AT_A_TIME
    ) {
        val nodes = nodeRegistry.discover(NodeFilter.ALL)
        
        for (node in nodes) {
            // 1. 排空节点
            taskDispatcher.drain(node.nodeId)
            
            // 2. 等待任务完成
            waitForTasksComplete(node.nodeId, timeout = Duration.ofMinutes(10))
            
            // 3. 更新节点
            updateNode(node, targetVersion)
            
            // 4. 健康检查
            waitForHealthy(node.nodeId, timeout = Duration.ofMinutes(2))
            
            // 5. 恢复
            taskDispatcher.resume(node.nodeId)
        }
    }
}
```

---

## 8. 总结：Phase 6 可借鉴的核心优秀点

| # | Claude Code 优秀设计 | 重要程度 | Everflow 行动建议 |
|---|---------------------|---------|------------------|
| 1 | Bash 沙箱 + 网络隔离 | ⭐⭐⭐⭐⭐ | 沙箱从"暂缓"提升为优先实现 |
| 2 | DevContainer + 防火墙脚本 | ⭐⭐⭐⭐ | 提供安全的开发/测试容器 |
| 3 | 双通道发布（Stable + Latest） | ⭐⭐⭐ | 分轨发布策略 |
| 4 | 数据脱敏与隐私保护 | ⭐⭐⭐⭐ | 分析数据自动脱敏 |
| 5 | 上下文溢出自动恢复 | ⭐⭐⭐⭐⭐ | prompt_too_long 自动压缩重试 |
| 6 | 🆕 **集群健康监控** | ⭐⭐⭐⭐⭐ | 节点/Agent/消息总线全方位监控 |
| 7 | 🆕 **节点故障转移** | ⭐⭐⭐⭐⭐ | 节点离线自动重新分配任务 |
| 8 | 🆕 **主节点自动选举** | ⭐⭐⭐⭐⭐ | 主节点失联时自动选举新主节点 |
| 9 | 🆕 **Message Hub 运维** | ⭐⭐⭐⭐ | 消息持久化/重试/死信队列 |
| 10 | 🆕 **分布式 Doctor 诊断** | ⭐⭐⭐⭐ | 集群级健康检查和延迟检测 |
| 11 | 🆕 **集群滚动更新** | ⭐⭐⭐⭐ | 零停机滚动升级 |

---

> 数据来源：[Claude Code GitHub](https://github.com/anthropics/claude-code) 深度分析，DevContainer 配置，Sandbox 设计，Privacy Policy
