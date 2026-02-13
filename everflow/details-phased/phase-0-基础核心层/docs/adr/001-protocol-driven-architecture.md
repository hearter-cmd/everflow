# ADR-001: Protocol-Driven Architecture

## 状态
已接受

## 上下文
Everflow 需要支持多语言实现（Java/Kotlin, Go, TypeScript, Rust），同时保持所有实现的一致性。原始设计文档基于 Kotlin，绑定了 JVM 生态（SPI、Coroutines、kotlinx.serialization）。

## 决策
采用 Protocol Buffers 作为所有数据结构和服务接口的唯一定义来源（Single Source of Truth），通过 Buf 工具链生成各语言代码。

## 理由
- protobuf 天然跨语言，覆盖 Java/Go/TS/Rust
- 二进制序列化性能比 JSON 高 5-10x
- gRPC 服务定义为分布式做好准备
- 字段编号机制保证向后兼容
- Buf 生态提供 lint、breaking change 检测

## 后果
- 所有语言实现必须遵循 proto 定义
- 新增字段/服务需要先修改 proto 文件
- 需要维护 Buf 工具链配置
- 各语言的惯用模式（如 Kotlin sealed class）需要在实现层适配
