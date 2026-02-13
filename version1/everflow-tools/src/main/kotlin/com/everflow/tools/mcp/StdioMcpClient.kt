package com.everflow.tools.mcp

import com.everflow.tools.mcp.model.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.slf4j.LoggerFactory
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 基于 stdio 的 MCP 客户端实现
 *
 * 通过 ProcessBuilder 启动 MCP 服务器进程，
 * 使用 JSON-RPC 2.0 协议通过 stdin/stdout 通信。
 * 内部使用 pendingRequests + CompletableDeferred 实现请求/响应匹配。
 */
class StdioMcpClient(
    override val serverName: String,
    private val command: List<String>,
    private val workingDir: String? = null,
    private val env: Map<String, String> = emptyMap(),
) : McpClient {

    private val logger = LoggerFactory.getLogger(StdioMcpClient::class.java)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val requestIdCounter = AtomicInteger(0)
    private val pendingRequests = ConcurrentHashMap<String, CompletableDeferred<McpResponse>>()
    private val connected = AtomicBoolean(false)

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var readerJob: Job? = null
    private var scope: CoroutineScope? = null

    override val isConnected: Boolean
        get() = connected.get()

    override suspend fun initialize(): McpInitResult {
        val processBuilder = ProcessBuilder(command).apply {
            redirectErrorStream(false)
            environment().putAll(env)
            workingDir?.let { directory(java.io.File(it)) }
        }

        logger.info("Starting MCP server '{}': {}", serverName, command.joinToString(" "))
        process = processBuilder.start()
        writer = BufferedWriter(OutputStreamWriter(process!!.outputStream, Charsets.UTF_8))

        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val reader = BufferedReader(InputStreamReader(process!!.inputStream, Charsets.UTF_8))
        readerJob = scope!!.launch { readLoop(reader) }

        // JSON-RPC initialize 握手
        val params = buildJsonObject {
            put("protocolVersion", "2024-11-05")
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") {
                put("name", "everflow")
                put("version", "1.0.0")
            }
        }

        val response = sendRequest("initialize", params)
        connected.set(true)

        // 发送 initialized 通知
        sendNotification("notifications/initialized")

        val result = response.result ?: throw IllegalStateException("MCP initialize returned null result")
        val resultObj = result.jsonObject
        val serverInfo = resultObj["serverInfo"]?.jsonObject
        return McpInitResult(
            protocolVersion = resultObj["protocolVersion"]?.jsonPrimitive?.content ?: "unknown",
            serverName = serverInfo?.get("name")?.jsonPrimitive?.content ?: serverName,
            serverVersion = serverInfo?.get("version")?.jsonPrimitive?.content ?: "unknown",
        )
    }

    override suspend fun listTools(): List<McpTool> {
        check(isConnected) { "MCP client '$serverName' is not connected" }
        val response = sendRequest("tools/list")
        val result = response.result ?: return emptyList()
        val toolsArray = result.jsonObject["tools"]?.jsonArray ?: return emptyList()
        return toolsArray.map { json.decodeFromJsonElement<McpTool>(it) }
    }

    override suspend fun callTool(name: String, arguments: JsonElement): McpToolResult {
        check(isConnected) { "MCP client '$serverName' is not connected" }
        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }
        val response = sendRequest("tools/call", params)
        if (response.error != null) {
            return McpToolResult(
                content = listOf(McpContent(type = "text", text = response.error.message)),
                isError = true,
            )
        }
        val result = response.result ?: return McpToolResult()
        return json.decodeFromJsonElement<McpToolResult>(result)
    }

    override suspend fun close() {
        connected.set(false)
        readerJob?.cancel()
        scope?.cancel()
        try {
            writer?.close()
        } catch (_: Exception) {}
        process?.let { proc ->
            proc.destroyForcibly()
            withContext(Dispatchers.IO) {
                proc.waitFor()
            }
        }
        pendingRequests.values.forEach { it.cancel() }
        pendingRequests.clear()
        logger.info("MCP client '{}' closed", serverName)
    }

    private suspend fun sendRequest(method: String, params: JsonElement? = null): McpResponse {
        val id = requestIdCounter.incrementAndGet().toString()
        val request = McpRequest(id = id, method = method, params = params)
        val deferred = CompletableDeferred<McpResponse>()
        pendingRequests[id] = deferred

        val requestJson = json.encodeToString(McpRequest.serializer(), request)
        withContext(Dispatchers.IO) {
            writer?.apply {
                write(requestJson)
                newLine()
                flush()
            } ?: throw IllegalStateException("Writer not initialized")
        }
        logger.debug("Sent request [{}]: {} {}", id, method, params)

        return try {
            withTimeout(30_000) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            pendingRequests.remove(id)
            throw IllegalStateException("MCP request '$method' timed out for server '$serverName'", e)
        }
    }

    private suspend fun sendNotification(method: String, params: JsonElement? = null) {
        val notification = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", method)
            params?.let { put("params", it) }
        }
        val notifJson = notification.toString()
        withContext(Dispatchers.IO) {
            writer?.apply {
                write(notifJson)
                newLine()
                flush()
            }
        }
    }

    private suspend fun readLoop(reader: BufferedReader) {
        try {
            while (currentCoroutineContext().isActive) {
                val line = withContext(Dispatchers.IO) { reader.readLine() } ?: break
                if (line.isBlank()) continue
                try {
                    val response = json.decodeFromString(McpResponse.serializer(), line)
                    val id = response.id
                    if (id != null) {
                        pendingRequests.remove(id)?.complete(response)
                            ?: logger.warn("No pending request for id: {}", id)
                    }
                } catch (e: Exception) {
                    logger.debug("Failed to parse MCP response: {}", line, e)
                }
            }
        } catch (_: CancellationException) {
            // 正常取消
        } catch (e: Exception) {
            logger.error("MCP reader loop error for '{}': {}", serverName, e.message)
        } finally {
            // 进程退出时完成所有待处理请求
            pendingRequests.values.forEach {
                it.completeExceptionally(IllegalStateException("MCP server '$serverName' disconnected"))
            }
            pendingRequests.clear()
            connected.set(false)
        }
    }
}
