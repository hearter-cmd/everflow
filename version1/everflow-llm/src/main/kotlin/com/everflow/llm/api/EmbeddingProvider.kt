package com.everflow.llm.api

/**
 * 嵌入模型提供者接口 — 端口
 *
 * 提供文本向量化能力，用于语义搜索和相似度计算。
 */
interface EmbeddingProvider {
    /** 提供者名称 */
    val name: String

    /** 将单条文本转换为嵌入向量 */
    suspend fun embed(text: String): FloatArray

    /** 批量文本嵌入 */
    suspend fun embedBatch(texts: List<String>): List<FloatArray>

    /** 计算两个嵌入向量的相似度（余弦相似度） */
    fun similarity(a: FloatArray, b: FloatArray): Double
}
