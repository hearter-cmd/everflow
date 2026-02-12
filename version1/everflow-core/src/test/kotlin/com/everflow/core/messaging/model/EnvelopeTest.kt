package com.everflow.core.messaging.model

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.serialization.json.Json

class EnvelopeTest : FunSpec({

    val nonBlankStr = arbitrary {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val len = Arb.int(1..20).bind()
        (1..len).map { chars[Arb.int(chars.indices).bind()] }.joinToString("")
    }

    val blankStr = arbitrary {
        val len = Arb.int(0..10).bind()
        " ".repeat(len)
    }

    val arbPayload = arbitrary {
        val len = Arb.int(0..50).bind()
        ByteArray(len) { Arb.int(0..255).bind().toByte() }
    }

    val arbDestination = arbitrary {
        when (Arb.int(0..2).bind()) {
            0 -> Destination.Agent(nonBlankStr.bind())
            1 -> Destination.Group(nonBlankStr.bind())
            else -> Destination.Topic(nonBlankStr.bind())
        }
    }

    val arbEnvelope = arbitrary {
        Envelope(
            messageId = nonBlankStr.bind(),
            fromNodeId = nonBlankStr.bind(),
            fromAgentId = nonBlankStr.bind(),
            destination = arbDestination.bind(),
            type = Arb.enum<MessageType>().bind(),
            payload = arbPayload.bind(),
            correlationId = nonBlankStr.bind(),
            traceId = nonBlankStr.bind(),
        )
    }

    // ========== Property 1: 值对象拒绝非法空白字段 ==========
    // Validates: Requirements 1.3

    test("Property 1: Envelope 拒绝空白 messageId") {
        checkAll(100, blankStr, nonBlankStr, nonBlankStr) { blankId, nodeId, agentId ->
            shouldThrow<IllegalArgumentException> {
                Envelope(
                    messageId = blankId,
                    fromNodeId = nodeId,
                    fromAgentId = agentId,
                    destination = Destination.Agent("a"),
                    type = MessageType.DIRECT,
                    payload = byteArrayOf(),
                )
            }
        }
    }

    test("Property 1: Envelope 拒绝空白 fromNodeId") {
        checkAll(100, nonBlankStr, blankStr, nonBlankStr) { msgId, blankNodeId, agentId ->
            shouldThrow<IllegalArgumentException> {
                Envelope(
                    messageId = msgId,
                    fromNodeId = blankNodeId,
                    fromAgentId = agentId,
                    destination = Destination.Agent("a"),
                    type = MessageType.DIRECT,
                    payload = byteArrayOf(),
                )
            }
        }
    }

    test("Property 1: Envelope 拒绝空白 fromAgentId") {
        checkAll(100, nonBlankStr, nonBlankStr, blankStr) { msgId, nodeId, blankAgentId ->
            shouldThrow<IllegalArgumentException> {
                Envelope(
                    messageId = msgId,
                    fromNodeId = nodeId,
                    fromAgentId = blankAgentId,
                    destination = Destination.Agent("a"),
                    type = MessageType.DIRECT,
                    payload = byteArrayOf(),
                )
            }
        }
    }

    test("Property 1: Envelope 接受非空白字段") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr) { msgId, nodeId, agentId ->
            val envelope = Envelope(
                messageId = msgId,
                fromNodeId = nodeId,
                fromAgentId = agentId,
                destination = Destination.Agent("a"),
                type = MessageType.DIRECT,
                payload = byteArrayOf(),
            )
            envelope.messageId shouldBe msgId
            envelope.fromNodeId shouldBe nodeId
            envelope.fromAgentId shouldBe agentId
        }
    }

    test("Property 1: Destination.Agent 拒绝空白 agentId") {
        checkAll(100, blankStr) { blank ->
            shouldThrow<IllegalArgumentException> { Destination.Agent(blank) }
        }
    }

    test("Property 1: Destination.Group 拒绝空白 groupId") {
        checkAll(100, blankStr) { blank ->
            shouldThrow<IllegalArgumentException> { Destination.Group(blank) }
        }
    }

    test("Property 1: Destination.Topic 拒绝空白 topic") {
        checkAll(100, blankStr) { blank ->
            shouldThrow<IllegalArgumentException> { Destination.Topic(blank) }
        }
    }

    // ========== Property 2: Envelope JSON 序列化往返一致性 ==========
    // Validates: Requirements 1.4

    test("Property 2: Envelope JSON 序列化往返一致性") {
        val json = Json { encodeDefaults = true }
        checkAll(100, arbEnvelope) { envelope ->
            val jsonStr = json.encodeToString(Envelope.serializer(), envelope)
            val restored = json.decodeFromString(Envelope.serializer(), jsonStr)
            restored shouldBe envelope
        }
    }

    // ========== Property 3: Envelope 工厂方法生成正确目的地类型 ==========
    // Validates: Requirements 1.5

    test("Property 3: Envelope.direct 生成 Destination.Agent") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr, Arb.enum<MessageType>(), arbPayload) {
                nodeId, agentId, toAgentId, type, payload ->
            val envelope = Envelope.direct(nodeId, agentId, toAgentId, type, payload)
            envelope.destination.shouldBeInstanceOf<Destination.Agent>()
            (envelope.destination as Destination.Agent).agentId shouldBe toAgentId
            envelope.messageId.shouldNotBeBlank()
        }
    }

    test("Property 3: Envelope.group 生成 Destination.Group") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr, Arb.enum<MessageType>(), arbPayload) {
                nodeId, agentId, toGroupId, type, payload ->
            val envelope = Envelope.group(nodeId, agentId, toGroupId, type, payload)
            envelope.destination.shouldBeInstanceOf<Destination.Group>()
            (envelope.destination as Destination.Group).groupId shouldBe toGroupId
            envelope.messageId.shouldNotBeBlank()
        }
    }

    test("Property 3: Envelope.broadcast 生成广播目的地") {
        checkAll(100, nonBlankStr, nonBlankStr, Arb.enum<MessageType>(), arbPayload) {
                nodeId, agentId, type, payload ->
            val envelope = Envelope.broadcast(nodeId, agentId, type, payload)
            envelope.destination.shouldBeInstanceOf<Destination.Topic>()
            (envelope.destination as Destination.Topic).topic shouldBe "__broadcast__"
            envelope.messageId.shouldNotBeBlank()
        }
    }
})
