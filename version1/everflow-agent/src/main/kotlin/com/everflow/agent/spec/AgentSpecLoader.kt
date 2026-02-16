package com.everflow.agent.spec

import com.charleskorn.kaml.Yaml
import kotlinx.serialization.json.Json
import java.io.File

/**
 * AgentSpec 加载器
 *
 * 从 YAML 或 JSON 内容/文件加载 AgentSpec。
 * 根据文件扩展名自动选择解析器。
 */
class AgentSpecLoader {

    private val yaml = Yaml.default

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun loadFromYaml(content: String): Result<AgentSpec> = runCatching {
        yaml.decodeFromString(AgentSpec.serializer(), content)
    }.recoverCatching { e ->
        throw IllegalArgumentException("YAML 解析失败: ${e.message}", e)
    }

    fun loadFromJson(content: String): Result<AgentSpec> = runCatching {
        json.decodeFromString(AgentSpec.serializer(), content)
    }.recoverCatching { e ->
        throw IllegalArgumentException("JSON 解析失败: ${e.message}", e)
    }

    fun loadFromFile(path: String): Result<AgentSpec> = runCatching {
        val file = File(path)
        if (!file.exists()) {
            throw IllegalArgumentException("文件不存在: $path")
        }
        val content = file.readText()
        val extension = file.extension.lowercase()
        when (extension) {
            "yaml", "yml" -> loadFromYaml(content).getOrThrow()
            "json" -> loadFromJson(content).getOrThrow()
            else -> throw IllegalArgumentException("不支持的文件格式: .$extension (支持 .yaml, .yml, .json)")
        }
    }
}
