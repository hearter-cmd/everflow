# Requirements Document

## Introduction

补充 Everflow version1 的 `everflow-core` 模块（Phase 0: 基础核心层）中缺失的代码。根据审计报告，Phase 0 功能覆盖度约 85%，缺失项包括：关键基础设施测试（RetryUtils、Lifecycle 状态机、JsonUtils）、CircuitBreaker 熔断器实现、以及 Builder DSL 配置入口。本需求旨在将 Phase 0 覆盖度提升至 100%。

## Glossary

- **RetryPolicy**: 重试策略值对象，定义指数退避重试的参数（最大重试次数、初始延迟、最大延迟、退避倍数、可重试异常类型）
- **RetryUtils**: 重试工具类，基于 RetryPolicy 执行带重试的异步操作
- **LifecycleState**: 生命周期状态枚举（CREATED → STARTING → RUNNING → STOPPING → STOPPED / FAILED）
- **LifecycleTransitions**: 生命周期状态转换规则，定义合法的状态转换路径
- **AbstractLifecycle**: 抽象生命周期基类，使用模板方法模式管理状态机流转
- **JsonUtils**: JSON 工具类，基于 kotlinx.serialization 提供 lenient/strict/pretty 三种模式的序列化/反序列化
- **CircuitBreaker**: 熔断器，实现 CLOSED → OPEN → HALF_OPEN 状态机模式，防止级联故障
- **CircuitBreakerConfig**: 熔断器配置值对象，定义失败阈值和重置超时
- **Builder_DSL**: Kotlin DSL 风格的配置入口，提供 `Everflow.builder { }` 链式配置能力
- **Kotest**: Kotlin 测试框架，使用 FunSpec 风格和中文测试名
- **EverflowConfig**: Everflow 主配置值对象，包含引擎、LLM、内存、Agent、调度、通道、韧性、分布式等子配置

## Requirements

### Requirement 1: RetryUtils / RetryPolicy 测试

**User Story:** As a developer, I want comprehensive tests for RetryUtils and RetryPolicy, so that I can trust the retry infrastructure works correctly under all conditions.

#### Acceptance Criteria

1. WHEN a RetryPolicy is created with valid parameters, THE RetryPolicy SHALL correctly store maxAttempts, initialDelayMs, maxDelayMs, backoffMultiplier, and retryOn fields
2. WHEN a RetryPolicy is created with invalid parameters (maxAttempts <= 0, initialDelayMs <= 0, maxDelayMs < initialDelayMs, backoffMultiplier < 1.0), THE RetryPolicy SHALL throw IllegalArgumentException
3. WHEN delayForAttempt is called with an attempt number, THE RetryPolicy SHALL return the delay calculated as min(initialDelayMs * backoffMultiplier^attempt, maxDelayMs)
4. WHEN shouldRetry is called with a throwable, THE RetryPolicy SHALL return true only if the throwable matches a type in retryOn AND the retryIf predicate returns true
5. WHEN withRetry is called and the block succeeds on the first attempt, THE RetryUtils SHALL return the result without retrying
6. WHEN withRetry is called and the block fails then succeeds on a subsequent attempt, THE RetryUtils SHALL retry up to maxAttempts times and return the successful result
7. WHEN withRetry is called and all attempts fail, THE RetryUtils SHALL throw RetryExhaustedException with the correct attempt count and last exception as cause
8. WHEN withRetry is called and the block throws a non-retryable exception, THE RetryUtils SHALL immediately rethrow the exception without further retries
9. WHEN withRetryResult is called, THE RetryUtils SHALL wrap the outcome in a Result type (Success on success, Failure on RetryExhaustedException)

### Requirement 2: Lifecycle 状态机测试

**User Story:** As a developer, I want comprehensive tests for the Lifecycle state machine, so that I can ensure components transition through states correctly and reject invalid transitions.

#### Acceptance Criteria

1. WHEN LifecycleTransitions.isValid is called with a valid transition pair (e.g., CREATED → STARTING), THE LifecycleTransitions SHALL return true
2. WHEN LifecycleTransitions.isValid is called with an invalid transition pair (e.g., CREATED → RUNNING), THE LifecycleTransitions SHALL return false
3. WHEN LifecycleTransitions.allowedTargets is called for a given state, THE LifecycleTransitions SHALL return the exact set of valid target states
4. WHILE a LifecycleState is STOPPED, THE LifecycleState SHALL report isTerminal as true and isActive as false
5. WHILE a LifecycleState is FAILED, THE LifecycleState SHALL report isTerminal as true and isActive as false
6. WHILE a LifecycleState is RUNNING, THE LifecycleState SHALL report isActive as true and isTerminal as false
7. WHEN AbstractLifecycle.start() is called from CREATED state and doStart succeeds, THE AbstractLifecycle SHALL transition through STARTING to RUNNING
8. WHEN AbstractLifecycle.start() is called and doStart throws an exception, THE AbstractLifecycle SHALL transition to FAILED state and rethrow the exception
9. WHEN AbstractLifecycle.stop() is called from RUNNING state and doStop succeeds, THE AbstractLifecycle SHALL transition through STOPPING to STOPPED
10. WHEN AbstractLifecycle.stop() is called from a terminal state (STOPPED or FAILED), THE AbstractLifecycle SHALL return immediately without state change
11. WHEN an invalid state transition is attempted, THE AbstractLifecycle SHALL throw IllegalArgumentException with a descriptive message

### Requirement 3: JsonUtils 测试

**User Story:** As a developer, I want comprehensive tests for JsonUtils, so that I can trust serialization and deserialization work correctly across all three JSON modes.

#### Acceptance Criteria

1. WHEN toJson is called with a serializable object, THE JsonUtils SHALL produce a valid compact JSON string
2. WHEN fromJson is called with a valid JSON string, THE JsonUtils SHALL deserialize it into the correct object
3. WHEN toJson then fromJson is called on a serializable object, THE JsonUtils SHALL produce an object equivalent to the original (round-trip)
4. WHEN toPrettyJson is called, THE JsonUtils SHALL produce a formatted JSON string with indentation
5. WHEN parseToElement is called with a valid JSON string, THE JsonUtils SHALL return a JsonElement
6. WHEN parseToObject is called with a valid JSON string, THE JsonUtils SHALL return a JsonObject
7. WHEN fromJson is called with a JSON string containing unknown keys, THE JsonUtils lenient mode SHALL ignore unknown keys and deserialize successfully
8. IF fromJson is called with an invalid JSON string, THEN THE JsonUtils SHALL throw a serialization exception

### Requirement 4: CircuitBreaker 实现

**User Story:** As a developer, I want a CircuitBreaker implementation, so that the system can prevent cascading failures by automatically stopping calls to failing services.

#### Acceptance Criteria

1. THE CircuitBreaker SHALL maintain three states: CLOSED (normal operation), OPEN (blocking calls), and HALF_OPEN (testing recovery)
2. WHILE the CircuitBreaker is in CLOSED state, THE CircuitBreaker SHALL allow all calls to pass through
3. WHEN a call fails in CLOSED state and the failure count reaches the configured failureThreshold, THE CircuitBreaker SHALL transition to OPEN state
4. WHILE the CircuitBreaker is in OPEN state, THE CircuitBreaker SHALL reject all calls immediately by throwing a CircuitBreakerOpenException
5. WHEN the CircuitBreaker is in OPEN state and the configured resetTimeoutMs has elapsed, THE CircuitBreaker SHALL transition to HALF_OPEN state
6. WHILE the CircuitBreaker is in HALF_OPEN state, THE CircuitBreaker SHALL allow a single trial call to pass through
7. WHEN a trial call succeeds in HALF_OPEN state, THE CircuitBreaker SHALL transition back to CLOSED state and reset the failure counter
8. WHEN a trial call fails in HALF_OPEN state, THE CircuitBreaker SHALL transition back to OPEN state
9. WHEN a call succeeds in CLOSED state, THE CircuitBreaker SHALL reset the failure counter to zero
10. THE CircuitBreaker SHALL accept a CircuitBreakerConfig value object to configure failureThreshold and resetTimeoutMs
11. THE CircuitBreaker SHALL be thread-safe for concurrent access

### Requirement 5: Builder DSL 配置入口

**User Story:** As a developer, I want a Kotlin DSL-style builder for EverflowConfig, so that I can configure the system fluently using `Everflow.builder { }` syntax.

#### Acceptance Criteria

1. WHEN Everflow.builder { } is called with DSL configuration blocks, THE Builder_DSL SHALL produce a valid EverflowConfig instance
2. WHEN the builder DSL configures engine properties, THE Builder_DSL SHALL set the corresponding EngineConfig fields
3. WHEN the builder DSL configures LLM providers, THE Builder_DSL SHALL set the corresponding LlmConfig and ProviderConfig fields
4. WHEN the builder DSL configures resilience settings (retry, circuit breaker), THE Builder_DSL SHALL set the corresponding ResilienceConfig fields
5. WHEN the builder DSL is called without any configuration, THE Builder_DSL SHALL produce an EverflowConfig with all default values
6. WHEN the builder DSL produces a config with invalid values, THE Builder_DSL SHALL throw an appropriate validation exception
