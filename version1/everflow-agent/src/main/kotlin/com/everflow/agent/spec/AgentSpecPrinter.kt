package com.everflow.agent.spec

import com.charleskorn.kaml.Yaml

/**
 * AgentSpec 打印器
 *
 * 将 AgentSpec 格式化输出为 YAML 字符串。
 * 与 AgentSpecLoader 构成往返一致性。
 */
class AgentSpecPrinter {

    private val yaml = Yaml.default

    fun printToYaml(spec: AgentSpec): String =
        yaml.encodeToString(AgentSpec.serializer(), spec)
}
