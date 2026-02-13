package com.everflow.memory.store

import com.everflow.memory.model.WisdomCategory
import com.everflow.memory.model.WisdomEntry
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import java.nio.file.Files

// Feature: everflow-phase1-completion, Property 44: FileWisdomStore round-trip
// **Validates: Requirements 21.7**
class FileWisdomStoreTest : FunSpec({

    val categoryArb = Arb.element(WisdomCategory.entries)
    val confidenceArb = Arb.double(0.0..1.0)
    val contentArb = Arb.string(1..50)

    // Property 44: FileWisdomStore round-trip
    // **Validates: Requirements 21.7**
    test("Property 44: FileWisdomStore round-trip") {
        checkAll(100, Arb.list(contentArb, 1..5), categoryArb, confidenceArb) { contents, category, confidence ->
            val tempDir = Files.createTempDirectory("filewisdom-test")
            try {
                val store1 = FileWisdomStore(tempDir.toString())

                // Save all entries
                val savedIds = contents.map { content ->
                    store1.save(
                        WisdomEntry(
                            category = category,
                            content = content,
                            source = "test",
                            confidence = confidence,
                            createdAt = 1000L,
                            tags = emptyList(),
                        )
                    )
                }

                // Create a new store from the same path — should reload from wisdom.json
                val store2 = FileWisdomStore(tempDir.toString())

                // Verify all entries are present with correct content
                for ((i, id) in savedIds.withIndex()) {
                    val retrieved = store2.get(id)
                    retrieved?.content shouldBe contents[i]
                    retrieved?.category shouldBe category
                    retrieved?.confidence shouldBe confidence
                }

                // Verify total count
                store2.list().size shouldBe contents.size
            } finally {
                // Cleanup temp directory
                tempDir.toFile().deleteRecursively()
            }
        }
    }

    test("FileWisdomStore — 空目录启动不报错") {
        val tempDir = Files.createTempDirectory("filewisdom-empty")
        try {
            val store = FileWisdomStore(tempDir.toString())
            store.list().size shouldBe 0
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    test("FileWisdomStore — search 在缓存中关键词匹配") {
        val tempDir = Files.createTempDirectory("filewisdom-search")
        try {
            val store = FileWisdomStore(tempDir.toString())
            store.save(WisdomEntry(category = WisdomCategory.CODING_PATTERN, content = "hello world", source = "test", confidence = 0.8))
            store.save(WisdomEntry(category = WisdomCategory.BEST_PRACTICE, content = "goodbye world", source = "test", confidence = 0.5))
            store.save(WisdomEntry(category = WisdomCategory.ERROR_SOLUTION, content = "something else", source = "test", confidence = 0.9))

            val results = store.search("world")
            results.size shouldBe 2
            results.forEach { it.content.contains("world", ignoreCase = true) shouldBe true }
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }
})
