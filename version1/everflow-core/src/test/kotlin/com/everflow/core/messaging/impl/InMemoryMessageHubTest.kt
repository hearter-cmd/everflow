package com.everflow.core.messaging.impl

import com.everflow.core.messaging.model.Destination
import com.everflow.core.messaging.model.Envelope
import com.everflow.core.messaging.model.MessageType
import com.everflow.core.util.IdGenerator
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import java.util.concurrent.CopyOnWriteArrayList

class InMemoryMessageHubTest : FunSpec({

    val nonBlankStr = arbitrary {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val len = Arb.int(1..20).bind()
        (1..len).map { chars[Arb.int(chars.indices).bind()] }.joinToString("")
    }

    // ========== Property 9: MessageHub 按目的地类型正确路由消息 ==========
    // **Validates: Requirements 5.3, 5.4, 5.5, 5.6**

    test("Property 9a: DIRECT 消息仅投递给目标 agentId 的订阅者，不投递给其他 agent 订阅者") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr, Arb.enum<MessageType>()) { targetAgent, otherAgent, fromAgent, msgType ->
            // 确保 targetAgent 和 otherAgent 不同
            val safeOtherAgent = if (otherAgent == targetAgent) "${otherAgent}_other" else otherAgent

            val hub = InMemoryMessageHub()
            hub.start()

            val targetReceived = CopyOnWriteArrayList<Envelope>()
            val otherReceived = CopyOnWriteArrayList<Envelope>()

            hub.subscribe(targetAgent) { targetReceived.add(it) }
            hub.subscribe(safeOtherAgent) { otherReceived.add(it) }

            val envelope = Envelope.direct(
                fromNodeId = "node1",
                fromAgentId = fromAgent,
                toAgentId = targetAgent,
                type = msgType,
            )
            hub.send(envelope)

            targetReceived.size shouldBe 1
            targetReceived[0].messageId shouldBe envelope.messageId
            otherReceived.size shouldBe 0

            hub.stop()
        }
    }

    test("Property 9b: GROUP 消息投递给该 groupId 的所有订阅者") {
        checkAll(100, nonBlankStr, nonBlankStr, Arb.enum<MessageType>()) { groupId, fromAgent, msgType ->
            val hub = InMemoryMessageHub()
            hub.start()

            val handler1Received = CopyOnWriteArrayList<Envelope>()
            val handler2Received = CopyOnWriteArrayList<Envelope>()

            hub.subscribeToGroup(groupId) { handler1Received.add(it) }
            hub.subscribeToGroup(groupId) { handler2Received.add(it) }

            val envelope = Envelope.group(
                fromNodeId = "node1",
                fromAgentId = fromAgent,
                toGroupId = groupId,
                type = msgType,
            )
            hub.send(envelope)

            handler1Received.size shouldBe 1
            handler1Received[0].messageId shouldBe envelope.messageId
            handler2Received.size shouldBe 1
            handler2Received[0].messageId shouldBe envelope.messageId

            hub.stop()
        }
    }

    test("Property 9c: BROADCAST 消息投递给所有 agent 订阅者") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr, Arb.enum<MessageType>()) { agent1, agent2, fromAgent, msgType ->
            val safeAgent2 = if (agent2 == agent1) "${agent2}_2" else agent2

            val hub = InMemoryMessageHub()
            hub.start()

            val agent1Received = CopyOnWriteArrayList<Envelope>()
            val agent2Received = CopyOnWriteArrayList<Envelope>()

            hub.subscribe(agent1) { agent1Received.add(it) }
            hub.subscribe(safeAgent2) { agent2Received.add(it) }

            val envelope = Envelope.broadcast(
                fromNodeId = "node1",
                fromAgentId = fromAgent,
                type = msgType,
            )
            hub.send(envelope)

            agent1Received.size shouldBe 1
            agent2Received.size shouldBe 1

            hub.stop()
        }
    }

    test("Property 9d: TOPIC 消息投递给该 topic 的所有订阅者，不投递给其他 topic 订阅者") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr, Arb.enum<MessageType>()) { topic, otherTopic, fromAgent, msgType ->
            val safeTopic = if (topic == "__broadcast__") "${topic}x" else topic
            val safeOtherTopic = if (otherTopic == safeTopic || otherTopic == "__broadcast__") "${otherTopic}_other" else otherTopic

            val hub = InMemoryMessageHub()
            hub.start()

            val topicReceived = CopyOnWriteArrayList<Envelope>()
            val otherTopicReceived = CopyOnWriteArrayList<Envelope>()

            hub.subscribeToTopic(safeTopic) { topicReceived.add(it) }
            hub.subscribeToTopic(safeOtherTopic) { otherTopicReceived.add(it) }

            val envelope = Envelope(
                messageId = IdGenerator.messageId(),
                fromNodeId = "node1",
                fromAgentId = fromAgent,
                destination = Destination.Topic(safeTopic),
                type = msgType,
                payload = byteArrayOf(),
            )
            hub.send(envelope)

            topicReceived.size shouldBe 1
            topicReceived[0].messageId shouldBe envelope.messageId
            otherTopicReceived.size shouldBe 0

            hub.stop()
        }
    }

    // ========== Property 10: Subscription 取消后停止投递 ==========
    // **Validates: Requirements 6.9**

    test("Property 10: Subscription 取消后，agent/topic/group 订阅者均不再收到消息") {
        checkAll(100, nonBlankStr, nonBlankStr, nonBlankStr, Arb.enum<MessageType>()) { agentId, topicName, groupId, msgType ->
            val safeTopic = if (topicName == "__broadcast__") "${topicName}x" else topicName

            val hub = InMemoryMessageHub()
            hub.start()

            val agentReceived = CopyOnWriteArrayList<Envelope>()
            val topicReceived = CopyOnWriteArrayList<Envelope>()
            val groupReceived = CopyOnWriteArrayList<Envelope>()

            // 订阅并立即取消
            val agentSub = hub.subscribe(agentId) { agentReceived.add(it) }
            val topicSub = hub.subscribeToTopic(safeTopic) { topicReceived.add(it) }
            val groupSub = hub.subscribeToGroup(groupId) { groupReceived.add(it) }

            agentSub.cancel()
            topicSub.cancel()
            groupSub.cancel()

            // 发送 DIRECT 消息
            hub.send(Envelope.direct("node1", "sender", agentId, msgType))
            agentReceived.size shouldBe 0

            // 发送 TOPIC 消息
            hub.send(Envelope(
                messageId = IdGenerator.messageId(),
                fromNodeId = "node1",
                fromAgentId = "sender",
                destination = Destination.Topic(safeTopic),
                type = msgType,
                payload = byteArrayOf(),
            ))
            topicReceived.size shouldBe 0

            // 发送 GROUP 消息
            hub.send(Envelope.group("node1", "sender", groupId, msgType))
            groupReceived.size shouldBe 0

            hub.stop()
        }
    }
})