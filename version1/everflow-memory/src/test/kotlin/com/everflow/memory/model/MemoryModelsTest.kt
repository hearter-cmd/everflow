package com.everflow.memory.model

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MemoryModelsTest : FunSpec({

    val json = Json { prettyPrint = false }

    test("MemoryEntry — 构造成功") {
        val entry = MemoryEntry(type = MemoryType.CONVERSATION, content = "hello")
        entry.type shouldBe MemoryType.CONVERSATION
        entry.content shouldBe "hello"
        entry.metadata shouldBe emptyMap()
        entry.tags shouldBe emptyList()
    }

    test("WisdomEntry — 有效 confidence 构造成功") {
        val entry = WisdomEntry(
            category = WisdomCategory.BEST_PRACTICE,
            content = "Use immutable data",
            source = "task-123",
            confidence = 0.85,
        )
        entry.confidence shouldBe 0.85
    }

    test("WisdomEntry — confidence 超出范围抛出异常") {
        shouldThrow<IllegalArgumentException> {
            WisdomEntry(
                category = WisdomCategory.CODING_PATTERN,
                content = "test",
                source = "src",
                confidence = 1.1,
            )
        }.message shouldContain "confidence"

        shouldThrow<IllegalArgumentException> {
            WisdomEntry(
                category = WisdomCategory.CODING_PATTERN,
                content = "test",
                source = "src",
                confidence = -0.1,
            )
        }.message shouldContain "confidence"
    }

    test("WisdomEntry — confidence 边界值合法") {
        shouldNotThrowAny {
            WisdomEntry(category = WisdomCategory.CODING_PATTERN, content = "t", source = "s", confidence = 0.0)
        }
        shouldNotThrowAny {
            WisdomEntry(category = WisdomCategory.CODING_PATTERN, content = "t", source = "s", confidence = 1.0)
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 3: 值对象 init 校验 — WisdomEntry confidence
    test("Property 3: 值对象 init 校验 — WisdomEntry confidence") {
        // 超出范围抛异常
        checkAll(100, Arb.double()) { conf ->
            if (conf.isFinite() && (conf < 0.0 || conf > 1.0)) {
                shouldThrow<IllegalArgumentException> {
                    WisdomEntry(
                        category = WisdomCategory.CODING_PATTERN,
                        content = "test",
                        source = "src",
                        confidence = conf,
                    )
                }
            }
        }

        // 范围内成功
        checkAll(100, Arb.double(0.0..1.0)) { conf ->
            shouldNotThrowAny {
                WisdomEntry(
                    category = WisdomCategory.CODING_PATTERN,
                    content = "test",
                    source = "src",
                    confidence = conf,
                )
            }
        }
    }

    // Feature: everflow-phase1-llm-tools, Property 16: MemoryEntry 序列化 round-trip
    test("Property 16: MemoryEntry 序列化 round-trip") {
        val typeArb = Arb.element(MemoryType.entries)
        checkAll(100, Arb.string(1..50), typeArb) { content, type ->
            val original = MemoryEntry(
                id = "test-id",
                type = type,
                content = content,
                createdAt = 1000L,
                updatedAt = 2000L,
            )
            val encoded = json.encodeToString(original)
            val decoded = json.decodeFromString<MemoryEntry>(encoded)
            decoded shouldBe original
        }
    }

    // Feature: everflow-phase1-completion, Property 27: MemoryEntry JSON round-trip
    // Validates: Requirements 4.2
    // Note: This property is equivalent to Property 16 above, re-verified under the phase1-completion spec.
    test("Property 27: MemoryEntry JSON round-trip") {
        val typeArb = Arb.element(MemoryType.entries)
        val tagArb = Arb.string(1..20)
        checkAll(100, Arb.string(1..50), typeArb, Arb.string(0..10), tagArb) { content, type, metaVal, tag ->
            val original = MemoryEntry(
                id = "round-trip-id",
                type = type,
                content = content,
                metadata = if (metaVal.isNotEmpty()) mapOf("key" to metaVal) else emptyMap(),
                createdAt = 1000L,
                updatedAt = 2000L,
                tags = if (tag.isNotEmpty()) listOf(tag) else emptyList(),
            )
            val encoded = json.encodeToString(original)
            val decoded = json.decodeFromString<MemoryEntry>(encoded)
            decoded shouldBe original
        }
    }
})
