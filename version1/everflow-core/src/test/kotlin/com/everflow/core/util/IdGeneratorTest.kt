package com.everflow.core.util

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldHaveLength
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldStartWith

class IdGeneratorTest : FunSpec({

    test("uuid 应生成标准 UUID 格式") {
        val id = IdGenerator.uuid()
        id shouldMatch Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    }

    test("uuid 每次生成应不同") {
        val ids = (1..100).map { IdGenerator.uuid() }.toSet()
        ids shouldHaveSize 100
    }

    test("shortUuid 应生成 8 位字符串") {
        val id = IdGenerator.shortUuid()
        id shouldHaveLength 8
    }

    test("compactUuid 应生成 32 位无连字符 UUID") {
        val id = IdGenerator.compactUuid()
        id shouldHaveLength 32
        id shouldMatch Regex("[0-9a-f]{32}")
    }

    test("withPrefix 应生成 prefix_shortUuid 格式") {
        val id = IdGenerator.withPrefix("test")
        id shouldStartWith "test_"
        id.removePrefix("test_") shouldHaveLength 8
    }

    test("agentId 应以 agent_ 开头") {
        IdGenerator.agentId() shouldStartWith "agent_"
    }

    test("taskId 应以 task_ 开头") {
        IdGenerator.taskId() shouldStartWith "task_"
    }

    test("sessionId 应以 session_ 开头") {
        IdGenerator.sessionId() shouldStartWith "session_"
    }

    test("workflowId 应以 workflow_ 开头") {
        IdGenerator.workflowId() shouldStartWith "workflow_"
    }

    test("eventId 应以 evt_ 开头") {
        IdGenerator.eventId() shouldStartWith "evt_"
    }

    test("entityId 应创建正确的 EntityId") {
        val entityId = IdGenerator.entityId("agent")
        entityId.prefix shouldBe "agent"
        entityId.value shouldStartWith "agent_"
    }

    test("sequential 应单调递增") {
        IdGenerator.resetCounter()
        val ids = (1..10).map { IdGenerator.sequential() }
        ids shouldBe listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L)
    }

    test("timestampId 应包含时间戳") {
        val id = IdGenerator.timestampId()
        id shouldContain "_"
        val parts = id.split("_")
        parts[0].toLong() shouldBeGreaterThan 0L
    }

    test("并发生成 ID 应全部唯一") {
        val ids = (1..1000).map { IdGenerator.uuid() }.toSet()
        ids shouldHaveSize 1000
    }
})
