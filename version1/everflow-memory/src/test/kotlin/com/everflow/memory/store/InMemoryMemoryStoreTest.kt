package com.everflow.memory.store

import com.everflow.memory.model.MemoryEntry
import com.everflow.memory.model.MemoryType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.property.Arb
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

class InMemoryMemoryStoreTest : FunSpec({

    test("save — 自动生成 ID") {
        val store = InMemoryMemoryStore()
        val id = store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "hello"))
        id.shouldNotBeBlank()
    }

    test("save — 使用提供的 ID") {
        val store = InMemoryMemoryStore()
        val id = store.save(MemoryEntry(id = "custom-id", type = MemoryType.CONVERSATION, content = "hello"))
        id shouldBe "custom-id"
    }

    test("get — 存在的条目") {
        val store = InMemoryMemoryStore()
        val id = store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "hello"))
        val entry = store.get(id)
        entry.shouldNotBeNull()
        entry.content shouldBe "hello"
    }

    test("get — 不存在返回 null") {
        val store = InMemoryMemoryStore()
        store.get("nonexistent").shouldBeNull()
    }

    test("search — 内容匹配") {
        val store = InMemoryMemoryStore()
        store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "hello world"))
        store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "goodbye world"))
        store.save(MemoryEntry(type = MemoryType.TASK_RESULT, content = "task done"))

        val results = store.search("world")
        results shouldHaveSize 2
    }

    test("search — 按类型过滤") {
        val store = InMemoryMemoryStore()
        store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "hello world"))
        store.save(MemoryEntry(type = MemoryType.TASK_RESULT, content = "world task"))

        val results = store.search("world", type = MemoryType.CONVERSATION)
        results shouldHaveSize 1
        results[0].entry.type shouldBe MemoryType.CONVERSATION
    }

    test("search — limit 限制") {
        val store = InMemoryMemoryStore()
        repeat(10) {
            store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "item $it"))
        }
        val results = store.search("item", limit = 3)
        results shouldHaveSize 3
    }

    test("list — 按类型过滤") {
        val store = InMemoryMemoryStore()
        store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "a"))
        store.save(MemoryEntry(type = MemoryType.TASK_RESULT, content = "b"))

        store.list(type = MemoryType.CONVERSATION) shouldHaveSize 1
        store.list() shouldHaveSize 2
    }

    test("list — offset 和 limit") {
        val store = InMemoryMemoryStore()
        repeat(5) {
            store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "item $it", updatedAt = it.toLong()))
        }
        store.list(limit = 2, offset = 1) shouldHaveSize 2
    }

    test("delete — 删除存在的条目") {
        val store = InMemoryMemoryStore()
        val id = store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "hello"))
        store.delete(id) shouldBe true
        store.get(id).shouldBeNull()
    }

    test("delete — 删除不存在的条目返回 false") {
        val store = InMemoryMemoryStore()
        store.delete("nonexistent") shouldBe false
    }

    test("update — 更新内容") {
        val store = InMemoryMemoryStore()
        val id = store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "old"))
        store.update(id, "new") shouldBe true
        store.get(id)!!.content shouldBe "new"
    }

    test("update — 不存在的条目返回 false") {
        val store = InMemoryMemoryStore()
        store.update("nonexistent", "new") shouldBe false
    }

    test("cleanup — 删除旧条目") {
        val store = InMemoryMemoryStore()
        store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "old", updatedAt = 100L))
        store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "new", updatedAt = 500L))

        val deleted = store.cleanup(olderThan = 300L)
        deleted shouldBe 1
        store.list() shouldHaveSize 1
    }

    // Feature: everflow-phase1-llm-tools, Property 13: MemoryStore 保存后可检索
    test("Property 13: MemoryStore 保存后可检索") {
        val typeArb = Arb.element(MemoryType.entries)
        checkAll(100, Arb.string(1..50), typeArb) { content, type ->
            val store = InMemoryMemoryStore()
            val id = store.save(MemoryEntry(type = type, content = content))
            val retrieved = store.get(id)
            retrieved.shouldNotBeNull()
            retrieved.content shouldBe content
            retrieved.type shouldBe type
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 14: MemoryStore 搜索结果按分数降序
    test("Property 14: MemoryStore 搜索结果按分数降序") {
        checkAll(50, Arb.int(2..10)) { count ->
            val store = InMemoryMemoryStore()
            repeat(count) { i ->
                // 不同频率的 "test" 出现
                val content = "test ".repeat(i + 1) + "other content $i"
                store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = content))
            }
            val results = store.search("test")
            for (i in 0 until results.size - 1) {
                (results[i].score >= results[i + 1].score) shouldBe true
            }
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 15: MemoryStore cleanup 删除旧条目
    test("Property 15: MemoryStore cleanup 删除旧条目") {
        checkAll(50, Arb.int(1..10)) { count ->
            val store = InMemoryMemoryStore()
            val cutoff = 500L
            repeat(count) { i ->
                val ts = if (i % 2 == 0) 100L else 1000L
                store.save(MemoryEntry(type = MemoryType.CONVERSATION, content = "item $i", updatedAt = ts))
            }
            store.cleanup(olderThan = cutoff)
            val remaining = store.list()
            remaining.forEach { entry ->
                (entry.updatedAt >= cutoff) shouldBe true
            }
        }
    }
})
