package com.everflow.core

import com.everflow.core.config.*
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class EverflowBuilderTest : FunSpec({

    // ===== Requirement 5.5: 空配置产生默认值 =====

    test("空配置 — 产生所有默认值的 EverflowConfig") {
        val config = Everflow.builder { }

        config.engine shouldBe EngineConfig()
        config.llm shouldBe LlmConfig()
        config.memory shouldBe MemoryConfig()
        config.resilience shouldBe ResilienceConfig()
    }

    test("空配置 — 引擎默认值正确") {
        val config = Everflow.builder { }

        config.engine.name shouldBe "everflow"
        config.engine.timezone shouldBe "UTC"
        config.engine.maxConcurrentAgents shouldBe 5
        config.engine.defaultTimeoutMs shouldBe 1_800_000L
    }

    test("空配置 — LLM 默认值正确") {
        val config = Everflow.builder { }

        config.llm.defaultProvider shouldBe "anthropic"
        config.llm.providers shouldBe emptyMap()
    }

    test("空配置 — 韧性默认值正确") {
        val config = Everflow.builder { }

        config.resilience.circuitBreaker shouldBe CircuitBreakerConfig()
        config.resilience.retry shouldBe RetryConfig()
        config.resilience.llmFallbackChain shouldBe listOf("claude-sonnet-4", "claude-haiku-4", "cache")
    }

    // ===== Requirement 5.2: engine { } 配置块 =====

    test("engine 配置 — 设置所有引擎属性") {
        val config = Everflow.builder {
            engine {
                name = "my-engine"
                timezone = "Asia/Shanghai"
                maxConcurrentAgents = 20
                defaultTimeoutMs = 60_000
            }
        }

        config.engine.name shouldBe "my-engine"
        config.engine.timezone shouldBe "Asia/Shanghai"
        config.engine.maxConcurrentAgents shouldBe 20
        config.engine.defaultTimeoutMs shouldBe 60_000L
    }

    test("engine 配置 — 仅设置部分属性，其余保持默认") {
        val config = Everflow.builder {
            engine {
                name = "partial-engine"
            }
        }

        config.engine.name shouldBe "partial-engine"
        config.engine.timezone shouldBe "UTC"
        config.engine.maxConcurrentAgents shouldBe 5
        config.engine.defaultTimeoutMs shouldBe 1_800_000L
    }

    // ===== Requirement 5.3: llm { } 配置块 =====

    test("llm 配置 — 设置默认提供者和 provider") {
        val config = Everflow.builder {
            llm {
                defaultProvider = "openai"
                provider("openai") {
                    apiKey = "sk-test-key"
                    baseUrl = "https://api.openai.com/v1"
                    defaultModel = "gpt-4"
                    timeoutMs = 30_000
                    maxRetries = 5
                }
            }
        }

        config.llm.defaultProvider shouldBe "openai"
        config.llm.providers.size shouldBe 1

        val openai = config.llm.providers["openai"]!!
        openai.apiKey shouldBe "sk-test-key"
        openai.baseUrl shouldBe "https://api.openai.com/v1"
        openai.defaultModel shouldBe "gpt-4"
        openai.timeoutMs shouldBe 30_000L
        openai.maxRetries shouldBe 5
    }

    test("llm 配置 — 多个 provider") {
        val config = Everflow.builder {
            llm {
                defaultProvider = "anthropic"
                provider("anthropic") {
                    apiKey = "ant-key"
                    defaultModel = "claude-sonnet-4"
                }
                provider("openai") {
                    apiKey = "oai-key"
                    defaultModel = "gpt-4"
                }
            }
        }

        config.llm.providers.size shouldBe 2
        config.llm.providers["anthropic"]!!.apiKey shouldBe "ant-key"
        config.llm.providers["openai"]!!.apiKey shouldBe "oai-key"
    }

    test("llm 配置 — provider 默认值正确") {
        val config = Everflow.builder {
            llm {
                provider("test") {
                    apiKey = "key"
                }
            }
        }

        val provider = config.llm.providers["test"]!!
        provider.apiKey shouldBe "key"
        provider.baseUrl shouldBe null
        provider.defaultModel shouldBe ""
        provider.timeoutMs shouldBe 60_000L
        provider.maxRetries shouldBe 3
    }

    // ===== Requirement 5.4: resilience { } 配置块 =====

    test("resilience 配置 — retry 子块") {
        val config = Everflow.builder {
            resilience {
                retry {
                    maxAttempts = 5
                    initialDelayMs = 2_000
                    maxDelayMs = 60_000
                    backoffMultiplier = 3.0
                }
            }
        }

        config.resilience.retry.maxAttempts shouldBe 5
        config.resilience.retry.initialDelayMs shouldBe 2_000L
        config.resilience.retry.maxDelayMs shouldBe 60_000L
        config.resilience.retry.backoffMultiplier shouldBe 3.0
    }

    test("resilience 配置 — circuitBreaker 子块") {
        val config = Everflow.builder {
            resilience {
                circuitBreaker {
                    failureThreshold = 10
                    resetTimeoutMs = 60_000
                }
            }
        }

        config.resilience.circuitBreaker.failureThreshold shouldBe 10
        config.resilience.circuitBreaker.resetTimeoutMs shouldBe 60_000L
    }

    test("resilience 配置 — 同时配置 retry 和 circuitBreaker") {
        val config = Everflow.builder {
            resilience {
                retry {
                    maxAttempts = 10
                }
                circuitBreaker {
                    failureThreshold = 20
                }
            }
        }

        config.resilience.retry.maxAttempts shouldBe 10
        config.resilience.circuitBreaker.failureThreshold shouldBe 20
    }

    test("resilience 配置 — 设置 fallback 链") {
        val config = Everflow.builder {
            resilience {
                llmFallbackChain = listOf("gpt-4", "claude-sonnet-4")
                memoryFallbackChain = listOf("vector", "none")
            }
        }

        config.resilience.llmFallbackChain shouldBe listOf("gpt-4", "claude-sonnet-4")
        config.resilience.memoryFallbackChain shouldBe listOf("vector", "none")
    }

    test("resilience 配置 — 仅配置 retry，circuitBreaker 保持默认") {
        val config = Everflow.builder {
            resilience {
                retry {
                    maxAttempts = 7
                }
            }
        }

        config.resilience.retry.maxAttempts shouldBe 7
        config.resilience.circuitBreaker shouldBe CircuitBreakerConfig()
    }

    // ===== Requirement 5.1: DSL 产生有效 EverflowConfig =====

    test("完整配置 — DSL 组合所有配置块产生有效 EverflowConfig") {
        val config = Everflow.builder {
            engine {
                name = "full-engine"
                maxConcurrentAgents = 10
            }
            llm {
                defaultProvider = "openai"
                provider("openai") {
                    apiKey = "key"
                    defaultModel = "gpt-4"
                }
            }
            memory {
                storagePath = "/data/memory"
                vectorEnabled = true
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

        config.engine.name shouldBe "full-engine"
        config.engine.maxConcurrentAgents shouldBe 10
        config.llm.defaultProvider shouldBe "openai"
        config.llm.providers["openai"]!!.defaultModel shouldBe "gpt-4"
        config.memory.storagePath shouldBe "/data/memory"
        config.memory.vectorEnabled shouldBe true
        config.resilience.retry.maxAttempts shouldBe 5
        config.resilience.circuitBreaker.failureThreshold shouldBe 10
    }

    // ===== Requirement 5.6: 无效配置值抛出异常 =====

    test("无效配置 — maxConcurrentAgents < 1 抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            Everflow.builder {
                engine {
                    maxConcurrentAgents = 0
                }
            }
        }
    }

    test("无效配置 — maxConcurrentAgents 为负数抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            Everflow.builder {
                engine {
                    maxConcurrentAgents = -1
                }
            }
        }
    }

    test("无效配置 — defaultTimeoutMs < 1000 抛出 IllegalArgumentException") {
        shouldThrow<IllegalArgumentException> {
            Everflow.builder {
                engine {
                    defaultTimeoutMs = 999
                }
            }
        }
    }
})
