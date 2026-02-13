package com.everflow.llm.config

/**
 * LLM 提供商配置
 *
 * @property defaultProvider 默认提供商名称
 * @property providers 提供商名称到连接设置的映射
 */
data class LlmProviderConfig(
    val defaultProvider: String = "anthropic",
    val providers: Map<String, ProviderSettings> = emptyMap(),
)

/**
 * 单个提供商的连接参数
 *
 * @property apiKey API 密钥
 * @property baseUrl 自定义 API 基础 URL（可选）
 * @property timeout 请求超时毫秒数
 * @property maxRetries 最大重试次数
 */
data class ProviderSettings(
    val apiKey: String,
    val baseUrl: String? = null,
    val timeout: Long = 60_000,
    val maxRetries: Int = 3,
)
