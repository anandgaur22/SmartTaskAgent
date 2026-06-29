package com.aimobilecoders.smarttaskagent.mcp

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.sse.SSE
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StreamableHttpClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * The MCP **client** living inside the Android app (Component 2).
 *
 * Wraps the official Kotlin MCP SDK `Client` and a Streamable HTTP transport, and
 * exposes a tiny, app-friendly surface: [connect], [discoverTools], [callTool].
 * Everything MCP-specific is contained here — callers deal in [ToolInfo] and
 * plain strings/JSON only.
 *
 * On the Android emulator the developer machine is reachable at 10.0.2.2, so that
 * is the default host.
 */
class McpClientManager(
    private val serverUrl: String = "http://10.0.2.2:3001/mcp"
) {
    private val httpClient: HttpClient = HttpClient(OkHttp) {
        // Streamable HTTP can stream responses as Server-Sent Events.
        install(SSE)
    }

    private val client: Client = Client(
        clientInfo = Implementation(name = "smart-task-agent-android", version = "1.0.0")
    )

    @Volatile
    var isConnected: Boolean = false
        private set

    /**
     * Opens the MCP session. Throws on failure (e.g. server not running) so the
     * caller can show a clear "can't reach server" state instead of crashing.
     */
    suspend fun connect() {
        val transport = StreamableHttpClientTransport(client = httpClient, url = serverUrl)
        client.connect(transport)
        isConnected = true
    }

    /** Calls `tools/list` and maps each tool to a [ToolInfo]. */
    suspend fun discoverTools(): List<ToolInfo> {
        val tools = client.listTools().tools
        return tools.map { tool ->
            // We only rely on `properties` (confirmed by the SDK README). The full
            // JSON-schema object the model needs is assembled here.
            val properties = tool.inputSchema?.properties ?: buildJsonObject { }
            val schema = buildJsonObject {
                put("type", "object")
                put("properties", properties)
            }
            ToolInfo(
                name = tool.name,
                description = tool.description ?: "",
                inputSchema = schema
            )
        }
    }

    /**
     * Calls `tools/call` and flattens the returned content blocks into a single
     * readable string (our tools return JSON text, which the agent feeds back to
     * the model or renders in the trace).
     */
    suspend fun callTool(name: String, arguments: JsonObject): String {
        // The SDK's callTool takes a plain Map; our tool args are flat scalars.
        val argMap: Map<String, Any?> = arguments.mapValues { (_, value) ->
            (value as? JsonPrimitive)?.contentOrNull ?: value.toString()
        }
        val result = client.callTool(name = name, arguments = argMap)
        val blocks = result?.content ?: emptyList()
        return blocks.joinToString("\n") { block ->
            when (block) {
                is TextContent -> block.text.orEmpty()
                else -> block.toString()
            }
        }.ifBlank { "(no content returned)" }
    }

    /** Closes the HTTP client; safe to call when leaving the screen. */
    fun close() {
        isConnected = false
        runCatching { httpClient.close() }
    }
}
