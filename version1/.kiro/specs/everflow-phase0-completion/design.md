# Design Document: Everflow Phase 0 Completion

## Overview

本设计文档覆盖 Everflow `everflow-core` 模块 Phase 0 缺失项的实现方案。包含五个部分：

1. **P0 测试补充** — RetryUtils/RetryPolicy、Lifecycle 状态机、JsonUtils 的测试
2. **P1 CircuitBreaker 实现** — 状态机模式的熔断器（CLOSED → OPEN → HALF_OPEN）
3. **P2 Builder DSL** — `Everflow.builder { }` DSL 风格配置入口

所有实现遵循项目三条铁律：DDD 架构、编码规范（KDoc、命名、线程安全、防御性编程）、正确的设计模式。

## Architecture

### 整体架构不变

新增代码完全在 `everflow-core` 模块内，不引入新的外部依赖。

```
everflow-core/src/main/kotlin/com/everflow/core/
├── resilience/                    # 新增：韧性包
│   └── CircuitBreaker.kt         # 熔断器实现
├── Everflow.kt                   # 新增：Builder DSL 入口
└── (existing packages unchanged)

everflow-core/src/test/kotlin/com/everflow/core/
├── util/
│   ├── RetryUtilsTest.kt         # 新增
│   └── JsonUtilsTest.kt          # 新增
├── api/
│   └── LifecycleTest.kt          # 新增
├── resilience/
│   └── CircuitBreakerTest.kt     # 新增
└── EverflowBuilderTest.kt        # 新增
```

### CircuitBreaker 状态机

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN : failures >= threshold
    CLOSED --> CLOSED : success (reset counter)
    OPEN --> HALF_OPEN : resetTimeout elapsed
    OPEN --> OPEN : call rejected
    HALF_OPEN --> CLOSED : trial call succeeds
    HALF_OPEN --> OPEN : trial call fails
```

### Builder DSL 模式

采用 Kotlin DSL Builder 模式，通过带接收者的 lambda 实现类型安全的配置构建：

```kotlin
val config = Everflow.builder {
    engine {
        name = "my-engine"
        maxConcurrentAgents = 10
    }
    resilience {
        retry {
            maxAttempts = 5
        }
        circuitBreaker {
            failureThreshold = 10
        }
    }
}
```

## Components and Interfaces

### CircuitBreaker

```kotlin
package com.everflow.core.resilience

/**
 * 熔断器状态
 */
enum class CircuitBreakerState {
    CLOSED,     // 正常运行，允许所有调用
    OPEN,       // 熔断打开，拒绝所有调用
    HALF_OPEN   // 半开状态，允许一次试探调用
}

/**
 * 熔断器 — 防止级联故障
 *
 * 实现状态机模式的熔断器（CLOSED → OPEN → HALF_OPEN）。
 * 线程安全，使用 synchronized 保护状态转换。
 *
 * @param config 熔断器配置
 * @param clock 时间源（便于测试注入）
 */
class CircuitBreaker(
    private val config: CircuitBreakerConfig,
    private val clock: () -> Long = System::currentTimeMillis
) {
    @Volatile
    var state: CircuitBreakerState = CircuitBreakerState.CLOSED
        private set

    private var failureCount: Int = 0
    private var lastFailureTime: Long = 0L

    /**
     * 通过熔断器执行操作
     *
     * @throws CircuitBreakerOpenException 当熔断器处于 OPEN 状态时
     */
    suspend fun <T> execute(block: suspend () -> T): T

    /** 记录成功 */
    @Synchronized
    fun recordSuccess()

    /** 记录失败 */
    @Synchronized
    fun recordFailure()

    /** 重置熔断器到 CLOSED 状态 */
    @Synchronized
    fun reset()
}

/**
 * 熔断器打开异常
 */
class CircuitBreakerOpenException(
    message: String = "CircuitBreaker is OPEN"
) : EverflowException(ErrorCode.INTERNAL_ERROR, message)
```

### Everflow Builder DSL

```kotlin
package com.everflow.core

/**
 * Everflow 配置 DSL 入口
 *
 * 提供 Kotlin DSL 风格的配置构建能力。
 */
object Everflow {
    /**
     * DSL 构建 EverflowConfig
     */
    fun builder(block: EverflowConfigBuilder.() -> Unit): EverflowConfig
}

/**
 * EverflowConfig DSL 构建器
 */
class EverflowConfigBuilder {
    fun engine(block: EngineConfigBuilder.() -> Unit)
    fun llm(block: LlmConfigBuilder.() -> Unit)
    fun memory(block: MemoryConfigBuilder.() -> Unit)
    fun resilience(block: ResilienceConfigBuilder.() -> Unit)
    fun build(): EverflowConfig
}
```

## Data Models

### CircuitBreakerConfig（已存在）

`CircuitBreakerConfig` 值对象已在 `EverflowConfig.kt` 中定义：

```kotlin
@Serializable
data class CircuitBreakerConfig(
    @SerialName("failure_threshold")
    val failureThreshold: Int = 5,
    @SerialName("reset_timeout_ms")
    val resetTimeoutMs: Long = 30_000,
)
```

### CircuitBreakerState（新增）

```kotlin
enum class CircuitBreakerState {
    CLOSED,
    OPEN,
    HALF_OPEN
}
```

### 测试用数据模型

测试中使用 `@Serializable` 的简单 data class 验证 JsonUtils 的序列化/反序列化：

```kotlin
@Serializable
data class TestData(val name: String, val value: Int)
```


## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

### Property 1: RetryPolicy 拒绝非法参数

*For any* combination of parameters where maxAttempts <= 0, or initialDelayMs <= 0, or maxDelayMs < initialDelayMs, or backoffMultiplier < 1.0, constructing a RetryPolicy SHALL throw IllegalArgumentException.

**Validates: Requirements 1.2**

### Property 2: RetryPolicy 延迟计算公式正确

*For any* valid RetryPolicy and *for any* non-negative attempt number, `delayForAttempt(attempt)` SHALL return `min(initialDelayMs * backoffMultiplier^attempt, maxDelayMs)`.

**Validates: Requirements 1.3**

### Property 3: RetryPolicy shouldRetry 是类型匹配与谓词的合取

*For any* RetryPolicy 和 *for any* Throwable, `shouldRetry(throwable)` SHALL return true if and only if the throwable is an instance of a type in `retryOn` AND `retryIf(throwable)` returns true.

**Validates: Requirements 1.4**

### Property 4: 重试在第 N 次成功时返回结果

*For any* RetryPolicy with maxAttempts = M, and *for any* N in [1, M], if the block fails N-1 times then succeeds, withRetry SHALL return the successful result and the block SHALL have been called exactly N times.

**Validates: Requirements 1.6**

### Property 5: LifecycleTransitions 一致性

*For any* LifecycleState `from` and *for any* LifecycleState `to`, `isValid(from, to)` returns true if and only if `to` is contained in `allowedTargets(from)`.

**Validates: Requirements 2.1, 2.2, 2.3**

### Property 6: 非法状态转换抛出异常

*For any* AbstractLifecycle instance in state S, and *for any* target state T where `LifecycleTransitions.isValid(S, T)` is false, calling `transitionTo(T)` SHALL throw IllegalArgumentException.

**Validates: Requirements 2.11**

### Property 7: JSON 序列化/反序列化 round-trip

*For any* valid serializable object of a given type, `fromJson(toJson(obj))` SHALL produce an object equal to the original.

**Validates: Requirements 3.3**

### Property 8: CircuitBreaker 状态决定调用行为

*For any* CircuitBreaker in CLOSED state, calls SHALL pass through successfully. *For any* CircuitBreaker in OPEN state (within resetTimeout), calls SHALL throw CircuitBreakerOpenException.

**Validates: Requirements 4.2, 4.4**

### Property 9: 连续失败达到阈值触发熔断

*For any* CircuitBreaker with failureThreshold = N, after exactly N consecutive failures in CLOSED state, the CircuitBreaker SHALL transition to OPEN state. After fewer than N failures, it SHALL remain CLOSED.

**Validates: Requirements 4.3**

### Property 10: 成功调用重置失败计数器

*For any* CircuitBreaker in CLOSED state, if K failures (K < threshold) are followed by a success, the failure counter resets. Subsequently, another threshold failures are needed to trigger OPEN.

**Validates: Requirements 4.9**

### Property 11: CircuitBreaker 并发安全

*For any* CircuitBreaker under concurrent access from multiple coroutines, the state SHALL remain consistent (no invalid state, no lost updates to failure counter).

**Validates: Requirements 4.11**

## Error Handling

### CircuitBreaker 错误处理

- `CircuitBreakerOpenException` — 熔断器处于 OPEN 状态时抛出，继承 `EverflowException`，使用 `ErrorCode.INTERNAL_ERROR`
- 熔断器内部状态转换异常不应泄漏给调用方，应记录日志并保持当前状态

### Builder DSL 错误处理

- 构建时触发 `EverflowConfig` 各子配置的 `init` 块校验（如 `EngineConfig` 的 `maxConcurrentAgents >= 1`）
- 无效配置值直接抛出 `IllegalArgumentException`，与现有配置校验行为一致

### 测试中的错误处理

- 使用 Kotest 的 `shouldThrow<T>` 断言异常类型
- 使用 `shouldThrow<T> { }.message shouldContain "..."` 验证异常消息

## Testing Strategy

### 测试框架

- **Kotest 5.9.1** — FunSpec 风格，中文测试名
- **Kotest Property Testing** — `kotest-property` 已在 build.gradle.kts 中声明，用于属性测试
- **kotlinx-coroutines-test** — 用于测试协程和虚拟时间
- **MockK** — 用于 mock（如需要）

### 双轨测试策略

**单元测试（Unit Tests）**：
- 验证具体示例、边界条件、错误场景
- 每个测试文件使用 Kotest FunSpec 风格
- 中文测试名，清晰描述测试意图

**属性测试（Property-Based Tests）**：
- 使用 `kotest-property` 的 `checkAll` / `forAll` API
- 每个属性测试至少运行 100 次迭代
- 每个属性测试通过注释引用设计文档中的属性编号
- 注释格式：`// Feature: everflow-phase0-completion, Property N: {property_text}`

### 测试文件规划

| 测试文件 | 覆盖内容 | 测试类型 |
|---------|---------|---------|
| `RetryUtilsTest.kt` | RetryPolicy 值对象 + RetryUtils 重试逻辑 | 单元测试 + 属性测试 |
| `LifecycleTest.kt` | LifecycleState、LifecycleTransitions、AbstractLifecycle | 单元测试 + 属性测试 |
| `JsonUtilsTest.kt` | JsonUtils 三种模式的序列化/反序列化 | 单元测试 + 属性测试 |
| `CircuitBreakerTest.kt` | CircuitBreaker 状态机、并发安全 | 单元测试 + 属性测试 |
| `EverflowBuilderTest.kt` | Builder DSL 配置构建 | 单元测试 |

### 属性测试配置

每个属性测试使用 Kotest Property Testing：

```kotlin
// Feature: everflow-phase0-completion, Property 7: JSON round-trip
test("属性测试 — JSON 序列化/反序列化 round-trip") {
    checkAll(Arb.string(), Arb.int()) { name, value ->
        val original = TestData(name, value)
        val json = JsonUtils.toJson(original)
        val restored = JsonUtils.fromJson<TestData>(json)
        restored shouldBe original
    }
}
```
