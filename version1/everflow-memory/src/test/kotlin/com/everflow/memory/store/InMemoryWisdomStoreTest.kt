package com.everflow.memory.store

import com.everflow.memory.model.WisdomCategory
import com.everflow.memory.model.WisdomEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

// Feature: everflow-phase1-completion, Property 41: InMemoryWisdomStore save/get 一致性
// Feature: everflow-phase1-completion, Property 42: InMemoryWisdomStore 搜索正确性
// Feature: everflow-phase1-completion, Property 43: InMemoryWisdomStore 分类过滤正确性
// **Validates: Requirements 20.2, 20.3, 20.4, 20.5**
class InMemoryWisdomStoreTest : FunSpec({

    val categoryArb = Arb.element(WisdomCategory.entries)
    val confidenceArb = Arb.double(0.0..1.0)
    val contentArb = Arb.string(1..50)

    fun wisdomEntryArb(id: String = "", content: String? = null) =
        Arb.element(WisdomCategory.entries).let { catArb ->
            // We'll use checkAll with multiple arbs instead
            catArb
        }

    // Property 41: InMemoryWisdomStore save/get 一致性
    // **Validates: Requirements 20.2, 20.3**
    test("Property 41: InMemoryWisdomStore save/get 一致性 — id 为空时自动生成") {
        checkAll(100, contentArb, categoryArb, confidenceArb) { content, category, confidence ->
            val store = InMemoryWisdomStore()
            val entry = WisdomEntry(
                id = "",
                category = category,
                content = content,
                source = "test",
                confidence = confidence,
            )
            val id = store.save(entry)
            val retrieved = store.get(id)
            retrieved.shouldNotBeNull()
            retrieved.id shouldBe id
            retrieved.content shouldBe content
            retrieved.category shouldBe category
            retrieved.confidence shouldBe confidence
        }
    }

    test("Property 41: InMemoryWisdomStore save/get 一致性 — id 非空时保留") {
        checkAll(100, Arb.string(1..20), contentArb, categoryArb, confidenceArb) { customId, content, category, confidence ->
            val store = InMemoryWisdomStore()
            val entry = WisdomEntry(
                id = customId,
                category = category,
                content = content,
                source = "test",
                confidence = confidence,
            )
            val id = store.save(entry)
            id shouldBe customId
            val retrieved = store.get(id)
            retrieved.shouldNotBeNull()
            retrieved.content shouldBe content
            retrieved.category shouldBe category
        }
    }

    // Property 42: InMemoryWisdomStore 搜索正确性
    // **Validates: Requirements 20.4**
    test("Property 42: InMemoryWisdomStore 搜索正确性") {
        checkAll(100, Arb.list(contentArb, 1..10), categoryArb, confidenceArb) { contents, category, confidence ->
            val store = InMemoryWisdomStore()
            for (c in contents) {
                store.save(
                    WisdomEntry(category = category, content = c, source = "test", confidence = confidence)
                )
            }
            // Pick a query that is a substring of the first content
            val query = contents.first().take(1)
            val results = store.search(query)
            // All results must contain the query (case-insensitive)
            results.forEach { entry ->
                entry.content.contains(query, ignoreCase = true) shouldBe true
            }
            // All entries containing the query should be in results (up to limit)
            val expected = contents.count { it.contains(query, ignoreCase = true) }
            results.size shouldBe minOf(expected, 10)
        }
    }

    // Property 43: InMemoryWisdomStore 分类过滤正确性
    // **Validates: Requirements 20.5**
    test("Property 43: InMemoryWisdomStore 分类过滤正确性") {
        checkAll(100, Arb.list(categoryArb, 1..10), contentArb, confidenceArb) { categories, content, confidence ->
            val store = InMemoryWisdomStore()
            for (cat in categories) {
                store.save(
                    WisdomEntry(category = cat, content = content, source = "test", confidence = confidence)
                )
            }
            // Filter by a specific category
            val filterCat = categories.first()
            val results = store.list(category = filterCat)
            // All results must match the filter category
            results.forEach { entry ->
                entry.category shouldBe filterCat
            }
            // Count should match
            val expectedCount = categories.count { it == filterCat }
            results.size shouldBe minOf(expectedCount, 50)
        }
    }

    test("Property 43: InMemoryWisdomStore 分类过滤 — 无分类时返回全部") {
        checkAll(100, Arb.list(categoryArb, 1..10), contentArb, confidenceArb) { categories, content, confidence ->
            val store = InMemoryWisdomStore()
            for (cat in categories) {
                store.save(
                    WisdomEntry(category = cat, content = content, source = "test", confidence = confidence)
                )
            }
            val results = store.list(category = null)
            results.size shouldBe minOf(categories.size, 50)
        }
    }

    test("search — 空结果") {
        val store = InMemoryWisdomStore()
        store.save(
            WisdomEntry(category = WisdomCategory.CODING_PATTERN, content = "hello", source = "test", confidence = 0.5)
        )
        val results = store.search("nonexistent_query_xyz")
        results.shouldBeEmpty()
    }
})
