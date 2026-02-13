# ADR-002: Plugin Manifest 替代 Java SPI

## 状态
已接受

## 上下文
原始设计使用 Java SPI（ServiceLoader）作为插件发现机制，这绑定了 JVM 平台。需要一种语言无关的插件注册和发现方案。

## 决策
使用 JSON 格式的 Plugin Manifest 文件替代 Java SPI。每个插件包含一个 `manifest.json`，声明其提供的接口实现、优先级、配置 Schema 和 Hook 注册。

## 理由
- JSON 是所有语言都能解析的通用格式
- JSON Schema 可以校验 manifest 的正确性
- 声明式注册比反射扫描更可控
- 支持配置 Schema 引用，实现类型安全的插件配置
- 不依赖任何语言的类加载机制

## 替代方案
- YAML manifest — 可行但 JSON 更通用
- TOML manifest — Go 生态偏好但其他语言支持弱
- 注解扫描 — 绑定特定语言

## 后果
- 插件开发者需要手动维护 manifest.json
- 运行时需要实现 manifest 扫描和加载逻辑
- 各语言需要实现 PluginRegistry
