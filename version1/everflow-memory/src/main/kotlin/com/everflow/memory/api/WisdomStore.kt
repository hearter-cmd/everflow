package com.everflow.memory.api

import com.everflow.memory.model.WisdomCategory
import com.everflow.memory.model.WisdomEntry

/**
 * 智慧存储接口 — 端口
 */
interface WisdomStore {
    suspend fun save(entry: WisdomEntry): String
    suspend fun get(id: String): WisdomEntry?
    suspend fun search(query: String, category: WisdomCategory? = null, limit: Int = 10): List<WisdomEntry>
    suspend fun list(category: WisdomCategory? = null, limit: Int = 50): List<WisdomEntry>
}
