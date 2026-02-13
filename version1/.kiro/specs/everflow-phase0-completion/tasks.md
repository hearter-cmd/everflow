# Implementation Plan: Everflow Phase 0 Completion

## Overview

补充 `everflow-core` 模块 Phase 0 缺失的测试和功能实现。按优先级顺序：P0 测试 → P1 CircuitBreaker → P2 Builder DSL。所有代码使用 Kotlin，遵循项目现有的 Kotest FunSpec 风格和中文测试名约定。

## Tasks

- [x] 1. 补充 RetryUtils / RetryPolicy 测试
  - [x] 1.1 创建 `RetryUtilsTest.kt`，编写 RetryPolicy 值对象的单元测试
    - 测试有效参数构造、默认策略（DEFAULT/NONE/AGGRESSIVE）
    - 测试无效参数抛出 IllegalArgumentException（maxAttempts <= 0 等）
    - 测试 shouldRetry 的类型匹配和谓词逻辑
    - _Requirements: 1.1, 1.2, 1.4_
  - [x] 1.2 编写 RetryUtils.withRetry 的单元测试
    - 测试首次成功、重试后成功、全部失败抛 RetryExhaustedException
    - 测试非可重试异常立即抛出
    - 测试 withRetryResult 返回 Result 类型
    - _Requirements: 1.5, 1.6, 1.7, 1.8, 1.9_
  - [x] 1.3 编写 RetryPolicy 属性测试
    - **Property 2: RetryPolicy 延迟计算公式正确**
    - **Validates: Requirements 1.3**
  - [x] 1.4 编写 RetryPolicy shouldRetry 属性测试
    - **Property 3: shouldRetry 是类型匹配与谓词的合取**
    - **Validates: Requirements 1.4**

- [x] 2. 补充 Lifecycle 状态机测试
  - [x] 2.1 创建 `LifecycleTest.kt`，编写 LifecycleState 和 LifecycleTransitions 单元测试
    - 测试 isTerminal / isActive 属性
    - 测试所有合法转换返回 true、非法转换返回 false
    - 测试 allowedTargets 返回正确的目标状态集
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.5, 2.6_
  - [x] 2.2 编写 AbstractLifecycle 的单元测试
    - 测试 start() 正常流转 CREATED → STARTING → RUNNING
    - 测试 start() 失败转入 FAILED
    - 测试 stop() 正常流转 RUNNING → STOPPING → STOPPED
    - 测试 stop() 在终态时直接返回
    - 测试非法转换抛出 IllegalArgumentException
    - _Requirements: 2.7, 2.8, 2.9, 2.10, 2.11_
  - [x] 2.3 编写 LifecycleTransitions 一致性属性测试
    - **Property 5: LifecycleTransitions 一致性 — isValid 与 allowedTargets 一致**
    - **Validates: Requirements 2.1, 2.2, 2.3**

- [x] 3. 补充 JsonUtils 测试
  - [x] 3.1 创建 `JsonUtilsTest.kt`，编写序列化/反序列化单元测试
    - 测试 toJson / fromJson 基本功能
    - 测试 toPrettyJson 格式化输出
    - 测试 parseToElement / parseToObject
    - 测试 lenient 模式忽略未知键
    - 测试无效 JSON 抛出异常
    - _Requirements: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7, 3.8_
  - [x] 3.2 编写 JSON round-trip 属性测试
    - **Property 7: JSON 序列化/反序列化 round-trip**
    - **Validates: Requirements 3.3**

- [x] 4. Checkpoint — 确保所有 P0 测试通过
  - Ensure all tests pass, ask the user if questions arise.

- [x] 5. 实现 CircuitBreaker 熔断器
  - [x] 5.1 创建 `resilience/CircuitBreaker.kt`，实现 CircuitBreaker 类
    - 实现 CircuitBreakerState 枚举（CLOSED, OPEN, HALF_OPEN）
    - 实现 CircuitBreakerOpenException 异常类
    - 实现 CircuitBreaker 状态机（execute、recordSuccess、recordFailure、reset）
    - 使用 @Synchronized 保证线程安全，@Volatile 保护 state 字段
    - 支持可注入的时钟函数便于测试
    - _Requirements: 4.1, 4.2, 4.3, 4.4, 4.5, 4.6, 4.7, 4.8, 4.9, 4.10, 4.11_
  - [x] 5.2 创建 `CircuitBreakerTest.kt`，编写状态机单元测试
    - 测试 CLOSED 状态允许调用通过
    - 测试连续失败达到阈值转入 OPEN
    - 测试 OPEN 状态拒绝调用
    - 测试超时后转入 HALF_OPEN
    - 测试 HALF_OPEN 试探成功回到 CLOSED
    - 测试 HALF_OPEN 试探失败回到 OPEN
    - 测试成功调用重置失败计数器
    - 测试 reset() 方法
    - _Requirements: 4.2, 4.3, 4.4, 4.5, 4.6, 4.7, 4.8, 4.9, 4.10_
  - [x] 5.3 编写 CircuitBreaker 属性测试
    - **Property 9: 连续失败达到阈值触发熔断**
    - **Property 10: 成功调用重置失败计数器**
    - **Validates: Requirements 4.3, 4.9**
  - [x] 5.4 编写 CircuitBreaker 并发安全属性测试
    - **Property 11: CircuitBreaker 并发安全**
    - **Validates: Requirements 4.11**

- [x] 6. Checkpoint — 确保 CircuitBreaker 测试通过
  - Ensure all tests pass, ask the user if questions arise.

- [x] 7. 实现 Builder DSL 配置入口
  - [x] 7.1 创建 `Everflow.kt`，实现 Builder DSL
    - 实现 Everflow.builder { } 入口
    - 实现 EverflowConfigBuilder 及各子配置 Builder（EngineConfigBuilder、LlmConfigBuilder、MemoryConfigBuilder、ResilienceConfigBuilder）
    - 使用 Kotlin 带接收者的 lambda 实现 DSL 语法
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6_
  - [x] 7.2 创建 `EverflowBuilderTest.kt`，编写 Builder DSL 单元测试
    - 测试空配置产生默认值
    - 测试 engine { } 配置块
    - 测试 llm { } 配置块
    - 测试 resilience { } 配置块（含 retry 和 circuitBreaker 子块）
    - 测试无效配置值抛出异常
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6_

- [x] 8. Final checkpoint — 确保所有测试通过
  - Ensure all tests pass, ask the user if questions arise.

## Notes

- Tasks marked with `*` are optional and can be skipped for faster MVP
- 所有测试使用 Kotest FunSpec 风格 + 中文测试名，与现有测试保持一致
- 属性测试使用 `kotest-property`（已在 build.gradle.kts 中声明）
- CircuitBreaker 放在新的 `resilience` 包中，与 `EverflowConfig.kt` 中已有的 `CircuitBreakerConfig` 配合
- Builder DSL 放在 `com.everflow.core` 包根目录的 `Everflow.kt` 中
- 构建命令：`export JAVA_HOME=~/.sdkman/candidates/java/21.0.2-tem && ./gradlew :everflow-core:test`
