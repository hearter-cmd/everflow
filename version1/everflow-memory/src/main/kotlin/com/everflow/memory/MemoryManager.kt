package com.everflow.memory

import com.everflow.core.api.AbstractLifecycle
import com.everflow.memory.api.DocumentRetriever
import com.everflow.memory.api.MemoryStore
import com.everflow.memory.api.WisdomStore

/**
 * 记忆管理器 — 统一访问入口
 *
 * 持有 MemoryStore、DocumentRetriever（可选）、WisdomStore（可选）。
 * 实现 Lifecycle 接口，支持启动/停止管理。
 */
class MemoryManager(
    val memoryStore: MemoryStore,
    val documentRetriever: DocumentRetriever? = null,
    val wisdomStore: WisdomStore? = null,
) : AbstractLifecycle() {

    override suspend fun doStart() {
        // 初始化存储（当前内存实现无需额外操作）
    }

    override suspend fun doStop() {
        // 清理资源（当前内存实现无需额外操作）
    }
}
