# 补充 - Agent 组模板与并行执行

> 支持多个 Agent 组（不同模板）并行运行，每个组可产生多个 Session 并行执行

## 核心架构

```
┌─────────────────────────────────────────────────────────────────────────────────────┐
│                              Everflow Runtime (运行时)                                   │
├─────────────────────────────────────────────────────────────────────────────────────┤
│                                                                                     │
│   ┌─────────────────────────────────────────────────────────────────────────────┐  │
│   │                         MultiGroupOrchestrator                               │  │
│   │                           (多组并行编排器)                                    │  │
│   └─────────────────────────────────────────────────────────────────────────────┘  │
│                                        │                                           │
│              ┌─────────────────────────┼─────────────────────────┐                │
│              │                         │                         │                │
│              ▼                         ▼                         ▼                │
│   ┌───────────────────┐   ┌───────────────────┐   ┌───────────────────┐          │
│   │   AgentGroup A    │   │   AgentGroup B    │   │   AgentGroup C    │          │
│   │  (软件开发团队)    │   │  (数据分析团队)    │   │  (研究团队)        │          │
│   │                   │   │                   │   │                   │          │
│   │  ┌─────────────┐  │   │  ┌─────────────┐  │   │  ┌─────────────┐  │          │
│   │  │ Session A-1 │  │   │  │ Session B-1 │  │   │  │ Session C-1 │  │          │
│   │  │  (项目 1)   │  │   │  │  (报表 1)   │  │   │  │  (调研 1)   │  │          │
│   │  └─────────────┘  │   │  └─────────────┘  │   │  └─────────────┘  │          │
│   │  ┌─────────────┐  │   │  ┌─────────────┐  │   │  ┌─────────────┐  │          │
│   │  │ Session A-2 │  │   │  │ Session B-2 │  │   │  │ Session C-2 │  │          │
│   │  │  (项目 2)   │  │   │  │  (报表 2)   │  │   │  │  (调研 2)   │  │          │
│   │  └─────────────┘  │   │  └─────────────┘  │   │  └─────────────┘  │          │
│   │        ...        │   │        ...        │   │        ...        │          │
│   └───────────────────┘   └───────────────────┘   └───────────────────┘          │
│              │                         │                         │                │
│              └─────────────────────────┴─────────────────────────┘                │
│                                        │                                           │
│                              全部并行执行                                           │
│                         (组与组并行 + 组内 Session 并行)                            │
│                                                                                     │
└─────────────────────────────────────────────────────────────────────────────────────┘
```

## 核心概念

| 概念 | 说明 | 示例 |
|------|------|------|
| **AgentGroupTemplate** | 组模板定义 | 软件开发团队模板、数据分析团队模板 |
| **AgentGroup** | 模板的运行实例（组） | 运行中的"软件开发团队"组 |
| **GroupSession** | 组内的一个会话实例 | 该团队处理的"项目 A" |
| **Agent** | Session 内的单个 Agent | PM、Developer、Tester |

```
层级关系:
Runtime
 └── AgentGroup (多个组并行)
      └── GroupSession (组内多个 Session 并行)
           └── Agent (Session 内多个 Agent 协作)
```

---

## 1. Agent 组模板定义

### 1.1 AgentGroupTemplate - 组模板

```kotlin
package dev.everflow.agent.group

import dev.everflow.agent.spec.AgentSpec
import kotlinx.serialization.Serializable

/**
 * Agent 组模板
 * 定义一套 Agent 角色组合的蓝图
 */
@Serializable
data class AgentGroupTemplate(
    /** 模板唯一标识 */
    val id: String,
    
    /** 模板名称 */
    val name: String,
    
    /** 模板描述 */
    val description: String,
    
    /** 模板版本 */
    val version: String = "1.0.0",
    
    /** 组内 Agent 定义 */
    val agents: List<AgentSpec>,
    
    /** 主协调 Agent 名称 */
    val orchestrator: String,
    
    /** Agent 间通信规则 */
    val communicationRules: CommunicationRules = CommunicationRules(),
    
    /** 共享资源配置 */
    val sharedResources: SharedResourcesConfig = SharedResourcesConfig(),
    
    /** 组级别配置 */
    val groupConfig: GroupConfig = GroupConfig(),
    
    /** 模板标签 */
    val tags: Set<String> = emptySet()
)

/**
 * 组级别配置
 */
@Serializable
data class GroupConfig(
    /** 组内最大并发 Session 数 */
    val maxConcurrentSessions: Int = 10,
    
    /** Session 超时时间（毫秒） */
    val sessionTimeoutMs: Long = 3600000,
    
    /** 是否启用组级别共享记忆 */
    val sharedMemoryAcrossSessions: Boolean = false,
    
    /** 组级别资源池大小 */
    val resourcePoolSize: Int = 5
)

/**
 * 通信规则
 */
@Serializable
data class CommunicationRules(
    val allowDirectCommunication: Boolean = true,
    val ephemeralInfoTtlMinutes: Int = 30,
    val maxBrainstormRounds: Int = 5
)

/**
 * 共享资源配置
 */
@Serializable
data class SharedResourcesConfig(
    val workspacePathTemplate: String = "./workspaces/{group_id}/{session_id}",
    val sharedBlackboardEnabled: Boolean = true,
    val maxConcurrentAgents: Int = 10
)
```

### 1.2 预定义模板

```kotlin
/**
 * 预定义的 Agent 组模板
 */
object BuiltinGroupTemplates {
    
    /**
     * 软件开发团队
     */
    val SOFTWARE_DEV_TEAM = AgentGroupTemplate(
        id = "software-dev-team",
        name = "软件开发团队",
        description = "完整的软件开发团队，包含协调、架构、开发、测试、文档等角色",
        agents = listOf(
            AgentSpec(name = "pm", role = orchestrator(), model = "claude-opus-4", ...),
            AgentSpec(name = "architect", role = reviewer(), model = "claude-opus-4", ...),
            AgentSpec(name = "developer", role = executor(), model = "claude-sonnet-4", ...),
            AgentSpec(name = "frontend", role = executor(), model = "gemini-3-pro", ...),
            AgentSpec(name = "tester", role = executor(), model = "claude-sonnet-4", ...),
            AgentSpec(name = "docs", role = reporter(), model = "claude-haiku-4", ...)
        ),
        orchestrator = "pm",
        tags = setOf("development", "software", "full-stack")
    )
    
    /**
     * 数据分析团队
     */
    val DATA_ANALYSIS_TEAM = AgentGroupTemplate(
        id = "data-analysis-team",
        name = "数据分析团队",
        description = "数据分析团队，包含数据工程、分析、可视化、ML 等角色",
        agents = listOf(
            AgentSpec(name = "lead-analyst", role = orchestrator(), ...),
            AgentSpec(name = "data-engineer", role = executor(), ...),
            AgentSpec(name = "analyst", role = researcher(), ...),
            AgentSpec(name = "visualizer", role = executor(), ...),
            AgentSpec(name = "ml-engineer", role = executor(), ...)
        ),
        orchestrator = "lead-analyst",
        tags = setOf("data", "analysis", "ml")
    )
    
    /**
     * 研究团队
     */
    val RESEARCH_TEAM = AgentGroupTemplate(
        id = "research-team",
        name = "研究团队",
        description = "技术研究团队，专注于深度研究和知识整理",
        agents = listOf(
            AgentSpec(name = "research-lead", role = orchestrator(), ...),
            AgentSpec(name = "scholar", role = researcher(), ...),
            AgentSpec(name = "explorer", role = researcher(), ...),
            AgentSpec(name = "critic", role = reviewer(), ...),
            AgentSpec(name = "writer", role = reporter(), ...)
        ),
        orchestrator = "research-lead",
        tags = setOf("research", "knowledge")
    )
    
    val all = listOf(SOFTWARE_DEV_TEAM, DATA_ANALYSIS_TEAM, RESEARCH_TEAM)
}
```

---

## 2. AgentGroup - 运行中的组

### 2.1 AgentGroup 接口

```kotlin
package dev.everflow.agent.group

import kotlinx.coroutines.flow.Flow
import java.time.Instant

/**
 * AgentGroup - 一个组模板的运行实例
 * 
 * 一个 Group 可以管理多个并行的 Session
 */
interface AgentGroup {
    
    /** 组 ID */
    val id: String
    
    /** 使用的模板 */
    val template: AgentGroupTemplate
    
    /** 组状态 */
    val state: GroupState
    
    /** 创建时间 */
    val createdAt: Instant
    
    /**
     * 创建新的 Session
     */
    suspend fun createSession(
        name: String,
        config: SessionConfig = SessionConfig()
    ): GroupSession
    
    /**
     * 批量创建多个 Session
     */
    suspend fun createSessions(
        requests: List<SessionRequest>
    ): List<GroupSession>
    
    /**
     * 获取 Session
     */
    fun getSession(sessionId: String): GroupSession?
    
    /**
     * 列出所有 Session
     */
    fun listSessions(): List<GroupSession>
    
    /**
     * 列出活跃的 Session
     */
    fun listActiveSessions(): List<GroupSession>
    
    /**
     * 获取组事件流
     */
    fun events(): Flow<GroupEvent>
    
    /**
     * 获取组统计
     */
    fun getStats(): GroupStats
    
    /**
     * 暂停组（暂停所有 Session）
     */
    suspend fun pause()
    
    /**
     * 恢复组
     */
    suspend fun resume()
    
    /**
     * 关闭组
     */
    suspend fun shutdown()
}

/**
 * 组状态
 */
enum class GroupState {
    CREATED,    // 已创建
    RUNNING,    // 运行中（有活跃 Session）
    IDLE,       // 空闲（无活跃 Session）
    PAUSED,     // 已暂停
    SHUTDOWN    // 已关闭
}

/**
 * Session 请求
 */
data class SessionRequest(
    val name: String,
    val task: String? = null,
    val config: SessionConfig = SessionConfig()
)

/**
 * Session 配置
 */
data class SessionConfig(
    val timeout: Long? = null,
    val priority: Int = 0,
    val isolated: Boolean = true
)

/**
 * 组统计
 */
data class GroupStats(
    val groupId: String,
    val templateId: String,
    val totalSessions: Int,
    val activeSessions: Int,
    val completedSessions: Int,
    val failedSessions: Int,
    val totalTasksProcessed: Int,
    val averageTaskDuration: Long,
    val uptime: Long
)
```

### 2.2 AgentGroup 实现

```kotlin
/**
 * AgentGroup 默认实现
 */
class DefaultAgentGroup(
    override val id: String,
    override val template: AgentGroupTemplate,
    private val agentFactory: AgentFactory,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) : AgentGroup {
    
    override var state: GroupState = GroupState.CREATED
        private set
    
    override val createdAt: Instant = Instant.now()
    
    // Session 池
    private val sessions = ConcurrentHashMap<String, GroupSession>()
    
    // 事件流
    private val _events = MutableSharedFlow<GroupEvent>(replay = 100)
    
    // 信号量控制并发
    private val sessionSemaphore = Semaphore(template.groupConfig.maxConcurrentSessions)
    
    override suspend fun createSession(name: String, config: SessionConfig): GroupSession {
        sessionSemaphore.acquire()
        
        val sessionId = "${id}_${IdGenerator.shortUuid()}"
        
        val session = DefaultGroupSession(
            id = sessionId,
            groupId = id,
            template = template,
            name = name,
            agentFactory = agentFactory,
            config = config,
            onComplete = { sessionSemaphore.release() }
        )
        
        sessions[sessionId] = session
        state = GroupState.RUNNING
        
        scope.launch {
            _events.emit(GroupEvent.SessionCreated(id, sessionId, name))
        }
        
        return session
    }
    
    override suspend fun createSessions(requests: List<SessionRequest>): List<GroupSession> {
        return coroutineScope {
            requests.map { request ->
                async {
                    val session = createSession(request.name, request.config)
                    // 如果提供了任务，立即执行
                    if (request.task != null) {
                        scope.launch {
                            session.submit(request.task)
                        }
                    }
                    session
                }
            }.awaitAll()
        }
    }
    
    override fun getSession(sessionId: String): GroupSession? = sessions[sessionId]
    
    override fun listSessions(): List<GroupSession> = sessions.values.toList()
    
    override fun listActiveSessions(): List<GroupSession> {
        return sessions.values.filter { 
            it.state == GroupSessionState.RUNNING 
        }
    }
    
    override fun events(): Flow<GroupEvent> = _events.asSharedFlow()
    
    override fun getStats(): GroupStats {
        val sessionList = sessions.values.toList()
        return GroupStats(
            groupId = id,
            templateId = template.id,
            totalSessions = sessionList.size,
            activeSessions = sessionList.count { it.state == GroupSessionState.RUNNING },
            completedSessions = sessionList.count { it.state == GroupSessionState.COMPLETED },
            failedSessions = sessionList.count { it.state == GroupSessionState.FAILED },
            totalTasksProcessed = sessionList.sumOf { it.taskCount },
            averageTaskDuration = sessionList.map { it.averageTaskDuration }.average().toLong(),
            uptime = Duration.between(createdAt, Instant.now()).toMillis()
        )
    }
    
    override suspend fun pause() {
        state = GroupState.PAUSED
        sessions.values.forEach { it.pause() }
    }
    
    override suspend fun resume() {
        state = GroupState.RUNNING
        sessions.values.forEach { it.resume() }
    }
    
    override suspend fun shutdown() {
        state = GroupState.SHUTDOWN
        sessions.values.forEach { it.close() }
        sessions.clear()
        scope.cancel()
    }
}
```

---

## 3. 多组并行编排器

### 3.1 MultiGroupOrchestrator

```kotlin
package dev.everflow.agent.group

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.ConcurrentHashMap

/**
 * 多组并行编排器
 * 管理多个 AgentGroup 的并行运行
 */
class MultiGroupOrchestrator(
    private val templateRegistry: AgentGroupRegistry,
    private val agentFactory: AgentFactory,
    private val config: OrchestratorConfig = OrchestratorConfig()
) {
    
    data class OrchestratorConfig(
        /** 最大并行组数 */
        val maxConcurrentGroups: Int = 20,
        
        /** 每个组最大并行 Session 数（覆盖模板配置） */
        val maxSessionsPerGroup: Int? = null,
        
        /** 全局最大 Session 数 */
        val globalMaxSessions: Int = 100,
        
        /** 资源分配策略 */
        val resourceStrategy: ResourceStrategy = ResourceStrategy.FAIR
    )
    
    enum class ResourceStrategy {
        FAIR,           // 公平分配
        PRIORITY,       // 优先级分配
        DEMAND_BASED    // 按需分配
    }
    
    // 运行中的组
    private val groups = ConcurrentHashMap<String, AgentGroup>()
    
    // 全局事件流
    private val _globalEvents = MutableSharedFlow<OrchestratorEvent>(replay = 100)
    val globalEvents: SharedFlow<OrchestratorEvent> = _globalEvents.asSharedFlow()
    
    // 协程作用域
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    
    /**
     * 启动一个新的 AgentGroup
     */
    suspend fun startGroup(
        templateId: String,
        groupName: String? = null
    ): AgentGroup {
        if (groups.size >= config.maxConcurrentGroups) {
            throw ResourceExhaustedException(
                "Maximum concurrent groups (${config.maxConcurrentGroups}) reached"
            )
        }
        
        val template = templateRegistry.getOrThrow(templateId)
        val groupId = "group_${IdGenerator.shortUuid()}"
        
        val group = DefaultAgentGroup(
            id = groupId,
            template = template,
            agentFactory = agentFactory
        )
        
        groups[groupId] = group
        
        // 监听组事件
        scope.launch {
            group.events().collect { event ->
                _globalEvents.emit(OrchestratorEvent.GroupEvent(groupId, event))
            }
        }
        
        _globalEvents.emit(OrchestratorEvent.GroupStarted(groupId, templateId, groupName ?: template.name))
        
        return group
    }
    
    /**
     * 批量启动多个组（并行）
     */
    suspend fun startGroups(
        requests: List<GroupStartRequest>
    ): List<AgentGroup> = coroutineScope {
        requests.map { request ->
            async {
                startGroup(request.templateId, request.groupName)
            }
        }.awaitAll()
    }
    
    /**
     * 跨组并行执行任务
     * 
     * 示例：同时让开发团队写代码，数据团队分析数据，研究团队做调研
     */
    suspend fun executeAcrossGroups(
        tasks: List<CrossGroupTask>
    ): Map<String, GroupTaskResult> = coroutineScope {
        val results = ConcurrentHashMap<String, GroupTaskResult>()
        
        tasks.map { task ->
            async {
                // 获取或创建组
                val group = groups[task.groupId] 
                    ?: startGroup(task.templateId!!, task.groupName)
                
                // 在组中创建 Session 并执行
                val session = group.createSession(
                    name = task.sessionName,
                    config = task.sessionConfig
                )
                
                val result = session.submit(task.task, task.context)
                results["${group.id}:${session.id}"] = result
            }
        }.awaitAll()
        
        results.toMap()
    }
    
    /**
     * 获取组
     */
    fun getGroup(groupId: String): AgentGroup? = groups[groupId]
    
    /**
     * 列出所有组
     */
    fun listGroups(): List<AgentGroup> = groups.values.toList()
    
    /**
     * 按模板分组列出
     */
    fun listGroupsByTemplate(): Map<String, List<AgentGroup>> {
        return groups.values.groupBy { it.template.id }
    }
    
    /**
     * 获取全局统计
     */
    fun getGlobalStats(): GlobalStats {
        val groupList = groups.values.toList()
        return GlobalStats(
            totalGroups = groupList.size,
            activeGroups = groupList.count { it.state == GroupState.RUNNING },
            groupsByTemplate = groupList.groupBy { it.template.id }.mapValues { it.value.size },
            totalSessions = groupList.sumOf { it.listSessions().size },
            activeSessions = groupList.sumOf { it.listActiveSessions().size },
            resourceUtilization = calculateResourceUtilization()
        )
    }
    
    /**
     * 关闭指定组
     */
    suspend fun stopGroup(groupId: String) {
        val group = groups.remove(groupId)
        group?.shutdown()
        _globalEvents.emit(OrchestratorEvent.GroupStopped(groupId))
    }
    
    /**
     * 关闭所有组
     */
    suspend fun shutdownAll() {
        groups.keys.toList().forEach { stopGroup(it) }
        scope.cancel()
    }
    
    private fun calculateResourceUtilization(): Double {
        val totalCapacity = config.globalMaxSessions
        val used = groups.values.sumOf { it.listActiveSessions().size }
        return used.toDouble() / totalCapacity
    }
}

/**
 * 组启动请求
 */
data class GroupStartRequest(
    val templateId: String,
    val groupName: String? = null
)

/**
 * 跨组任务
 */
data class CrossGroupTask(
    /** 已存在的组 ID（二选一） */
    val groupId: String? = null,
    
    /** 模板 ID（二选一，会创建新组） */
    val templateId: String? = null,
    
    val groupName: String? = null,
    val sessionName: String,
    val task: String,
    val context: GroupTaskContext = GroupTaskContext(),
    val sessionConfig: SessionConfig = SessionConfig()
)

/**
 * 全局统计
 */
data class GlobalStats(
    val totalGroups: Int,
    val activeGroups: Int,
    val groupsByTemplate: Map<String, Int>,
    val totalSessions: Int,
    val activeSessions: Int,
    val resourceUtilization: Double
)

/**
 * 编排器事件
 */
sealed class OrchestratorEvent {
    data class GroupStarted(
        val groupId: String,
        val templateId: String,
        val name: String
    ) : OrchestratorEvent()
    
    data class GroupStopped(val groupId: String) : OrchestratorEvent()
    
    data class GroupEvent(
        val groupId: String,
        val event: dev.everflow.agent.group.GroupEvent
    ) : OrchestratorEvent()
}
```

---

## 4. 使用示例

### 4.1 启动多个组并行工作

```kotlin
val orchestrator = MultiGroupOrchestrator(
    templateRegistry = templateRegistry,
    agentFactory = agentFactory
)

// 同时启动三个不同类型的团队
val groups = orchestrator.startGroups(listOf(
    GroupStartRequest("software-dev-team", "开发团队"),
    GroupStartRequest("data-analysis-team", "数据团队"),
    GroupStartRequest("research-team", "研究团队")
))

// 三个团队现在并行运行
val devTeam = groups[0]
val dataTeam = groups[1]
val researchTeam = groups[2]
```

### 4.2 每个组内创建多个 Session

```kotlin
// 开发团队同时处理 3 个项目
val devSessions = devTeam.createSessions(listOf(
    SessionRequest("项目 A - 用户模块", "实现用户注册登录"),
    SessionRequest("项目 B - 订单模块", "实现订单创建流程"),
    SessionRequest("项目 C - 支付模块", "集成支付网关")
))

// 数据团队同时生成 2 份报表
val dataSessions = dataTeam.createSessions(listOf(
    SessionRequest("周报", "生成上周用户活跃度报表"),
    SessionRequest("月报", "生成本月销售数据分析")
))

// 研究团队同时调研 2 个方向
val researchSessions = researchTeam.createSessions(listOf(
    SessionRequest("竞品分析", "分析竞品 X 的技术架构"),
    SessionRequest("技术选型", "调研微服务框架选型")
))

// 此时总共有：
// - 3 个组并行运行
// - 3 + 2 + 2 = 7 个 Session 并行执行
// - 每个 Session 内有多个 Agent 协作
```

### 4.3 跨组并行执行任务

```kotlin
// 同时向不同团队分配任务
val results = orchestrator.executeAcrossGroups(listOf(
    CrossGroupTask(
        templateId = "software-dev-team",
        sessionName = "新功能开发",
        task = "实现商品搜索功能"
    ),
    CrossGroupTask(
        templateId = "data-analysis-team",
        sessionName = "搜索分析",
        task = "分析用户搜索行为数据"
    ),
    CrossGroupTask(
        templateId = "research-team",
        sessionName = "搜索技术调研",
        task = "调研 Elasticsearch 最佳实践"
    )
))

// 三个团队同时工作：
// - 开发团队：实现功能
// - 数据团队：分析数据
// - 研究团队：技术调研
```

### 4.4 监听全局事件

```kotlin
orchestrator.globalEvents.collect { event ->
    when (event) {
        is OrchestratorEvent.GroupStarted -> {
            println("✅ 组启动: ${event.name} (${event.templateId})")
        }
        is OrchestratorEvent.GroupEvent -> {
            val inner = event.event
            when (inner) {
                is GroupEvent.SessionCreated -> {
                    println("  📁 [${event.groupId}] Session 创建: ${inner.sessionName}")
                }
                is GroupEvent.TaskStarted -> {
                    println("  🚀 [${event.groupId}] 任务开始: ${inner.task.take(50)}...")
                }
                is GroupEvent.TaskCompleted -> {
                    println("  ✅ [${event.groupId}] 任务完成: ${inner.result.status}")
                }
            }
        }
        is OrchestratorEvent.GroupStopped -> {
            println("🛑 组停止: ${event.groupId}")
        }
    }
}
```

### 4.5 获取全局统计

```kotlin
val stats = orchestrator.getGlobalStats()

println("""
    === 全局状态 ===
    运行中的组: ${stats.activeGroups} / ${stats.totalGroups}
    按模板分布: ${stats.groupsByTemplate}
    活跃 Session: ${stats.activeSessions} / ${stats.totalSessions}
    资源利用率: ${(stats.resourceUtilization * 100).toInt()}%
""")

// 输出示例:
// === 全局状态 ===
// 运行中的组: 3 / 3
// 按模板分布: {software-dev-team=1, data-analysis-team=1, research-team=1}
// 活跃 Session: 7 / 7
// 资源利用率: 35%
```

---

## 5. 架构图

### 5.1 完整并行架构

```
┌─────────────────────────────────────────────────────────────────────────────────┐
│                            MultiGroupOrchestrator                                │
│                               (多组并行编排器)                                    │
├─────────────────────────────────────────────────────────────────────────────────┤
│                                                                                 │
│   ┌─────────────────────────────────────────────────────────────────────────┐  │
│   │                          Group A (开发团队)                              │  │
│   │   Template: software-dev-team                                           │  │
│   │                                                                         │  │
│   │   ┌─────────────┐  ┌─────────────┐  ┌─────────────┐                    │  │
│   │   │ Session A-1 │  │ Session A-2 │  │ Session A-3 │   ← 组内并行       │  │
│   │   │ (项目 1)    │  │ (项目 2)    │  │ (项目 3)    │                    │  │
│   │   │             │  │             │  │             │                    │  │
│   │   │ PM→Dev→QA  │  │ PM→Dev→QA  │  │ PM→Dev→QA  │                    │  │
│   │   └─────────────┘  └─────────────┘  └─────────────┘                    │  │
│   └─────────────────────────────────────────────────────────────────────────┘  │
│                                      ↕                                          │
│   ┌─────────────────────────────────────────────────────────────────────────┐  │
│   │                          Group B (数据团队)                              │  │
│   │   Template: data-analysis-team                         ← 组与组并行      │  │
│   │                                                                         │  │
│   │   ┌─────────────┐  ┌─────────────┐                                     │  │
│   │   │ Session B-1 │  │ Session B-2 │                    ← 组内并行       │  │
│   │   │ (周报)      │  │ (月报)      │                                     │  │
│   │   │             │  │             │                                     │  │
│   │   │ Lead→Analyst│  │ Lead→Analyst│                                     │  │
│   │   │ →Visualizer │  │ →Visualizer │                                     │  │
│   │   └─────────────┘  └─────────────┘                                     │  │
│   └─────────────────────────────────────────────────────────────────────────┘  │
│                                      ↕                                          │
│   ┌─────────────────────────────────────────────────────────────────────────┐  │
│   │                          Group C (研究团队)                              │  │
│   │   Template: research-team                              ← 组与组并行      │  │
│   │                                                                         │  │
│   │   ┌─────────────┐  ┌─────────────┐                                     │  │
│   │   │ Session C-1 │  │ Session C-2 │                    ← 组内并行       │  │
│   │   │ (竞品分析)   │  │ (技术选型)   │                                     │  │
│   │   │             │  │             │                                     │  │
│   │   │ Lead→Scholar│  │ Lead→Scholar│                                     │  │
│   │   │ →Writer     │  │ →Writer     │                                     │  │
│   │   └─────────────┘  └─────────────┘                                     │  │
│   └─────────────────────────────────────────────────────────────────────────┘  │
│                                                                                 │
│   ═══════════════════════════════════════════════════════════════════════════  │
│                                                                                 │
│   并行维度：                                                                     │
│   1. 组与组之间并行 (Group A || Group B || Group C)                             │
│   2. 组内 Session 之间并行 (Session A-1 || A-2 || A-3)                          │
│   3. Session 内 Agent 协作 (PM → Developer → QA)                                │
│                                                                                 │
└─────────────────────────────────────────────────────────────────────────────────┘
```

### 5.2 资源隔离模型

```
┌─────────────────────────────────────────────────────────────────────┐
│                        资源隔离模型                                   │
├─────────────────────────────────────────────────────────────────────┤
│                                                                     │
│   Group A                    Group B                    Group C     │
│   ┌─────────────────────┐   ┌─────────────────────┐   ┌─────────┐  │
│   │ Workspace A/        │   │ Workspace B/        │   │ ...     │  │
│   │ ├── session-1/      │   │ ├── session-1/      │   │         │  │
│   │ ├── session-2/      │   │ └── session-2/      │   │         │  │
│   │ └── shared/         │   │                     │   │         │  │
│   │     └── blackboard  │   │                     │   │         │  │
│   └─────────────────────┘   └─────────────────────┘   └─────────┘  │
│                                                                     │
│   ✅ 组之间完全隔离                                                  │
│   ✅ 组内 Session 可选择共享                                         │
│   ✅ 每个 Session 有独立工作空间                                      │
│                                                                     │
└─────────────────────────────────────────────────────────────────────┘
```

---

## 6. 配置示例

### 6.1 全局配置

```yaml
# everflow.yaml
everflow:
  orchestrator:
    # 最大并行组数
    max-concurrent-groups: 20
    
    # 全局最大 Session 数
    global-max-sessions: 100
    
    # 资源分配策略
    resource-strategy: FAIR  # FAIR | PRIORITY | DEMAND_BASED
    
  groups:
    # 组级别默认配置
    defaults:
      max-concurrent-sessions: 10
      session-timeout: 3600000
    
    # 自定义组配置
    software-dev-team:
      max-concurrent-sessions: 15
      
    data-analysis-team:
      max-concurrent-sessions: 5
```

### 6.2 自定义模板

```yaml
# templates/custom-team.yaml
id: custom-team
name: 自定义团队
description: 根据项目需求定制

agents:
  - name: coordinator
    role: { type: ORCHESTRATOR }
    model: claude-opus-4
    delegateTargets: [worker-a, worker-b]
    
  - name: worker-a
    role: { type: EXECUTOR }
    model: claude-sonnet-4
    
  - name: worker-b
    role: { type: EXECUTOR }
    model: claude-sonnet-4

orchestrator: coordinator

groupConfig:
  maxConcurrentSessions: 8
  sessionTimeoutMs: 1800000
  sharedMemoryAcrossSessions: false
```

---

## 7. 总结

### 7.1 并行维度

| 维度 | 说明 | 并行数量限制 |
|------|------|-------------|
| **组与组并行** | 不同模板的组同时运行 | `maxConcurrentGroups` (默认 20) |
| **组内 Session 并行** | 同一组内多个 Session 同时执行 | `maxConcurrentSessions` (默认 10) |
| **Session 内 Agent 协作** | Session 内多个 Agent 协同工作 | `maxConcurrentAgents` (默认 10) |

### 7.2 核心能力

1. **多组并行**：不同类型的团队（开发、数据、研究）可以同时运行
2. **组内 Session 并行**：同一团队可以同时处理多个项目
3. **资源隔离**：组之间完全隔离，组内可选共享
4. **统一编排**：通过 `MultiGroupOrchestrator` 统一管理所有组
5. **事件监听**：全局事件流监控所有组和 Session 的状态
6. **灵活配置**：支持 YAML 和程序化配置

### 7.3 典型场景

```
场景：电商平台大促准备

同时运行的组：
├── 开发团队 (software-dev-team)
│   ├── Session: 秒杀功能开发
│   ├── Session: 库存系统优化
│   └── Session: 支付限流改造
│
├── 数据团队 (data-analysis-team)
│   ├── Session: 历史大促数据分析
│   └── Session: 实时监控仪表板
│
└── 研究团队 (research-team)
    ├── Session: 竞品大促策略分析
    └── Session: 技术风险评估

= 3 个组并行 × 每组 2-3 个 Session 并行 = 8 个独立工作流同时进行
```
