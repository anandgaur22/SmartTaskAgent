package com.aimobilecoders.smarttaskagent.agent

import com.aimobilecoders.smarttaskagent.mcp.ToolInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate

/**
 * The real LLM brain (Component 3), backed by Google Gemini's function-calling API.
 *
 * ## Why HTTP instead of the Gemini Android SDK
 * The standalone Gemini Android SDK is deprecated (superseded by Firebase AI Logic),
 * and its Kotlin function-calling types have changed repeatedly between releases.
 * To keep this demo robust, buildable, and transparent for the blog, we talk to the
 * Gemini REST API directly using the same Ktor engine the MCP client uses. The whole
 * contract — `tools.function_declarations` -> `functionCall` -> `functionResponse` —
 * is visible right here. Because everything sits behind the [Brain] interface, you can
 * swap in Firebase AI Logic or the SDK by replacing only this file.
 */
class GeminiBrain(
    private val apiKey: String,
    private val model: String = "gemini-2.5-flash"
) : Brain {

    override val displayName: String = "Gemini"

    private val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
    private val json = Json { ignoreUnknownKeys = true }
    private val http = HttpClient(OkHttp)

    private val systemPrompt = """
        You are Smart Task Agent, a helpful task manager.
        Today's date is ${LocalDate.now()}.
        Use the provided tools to add, list, complete, delete, and search tasks.
        To complete or delete a task you must know its id; if the user names a task,
        call search_tasks (or list_tasks) first to find the id, then act.
        When you are finished, reply with a short, friendly natural-language summary.
    """.trimIndent()

    override suspend fun respond(history: List<AgentMessage>, tools: List<ToolInfo>): BrainResponse {
        val requestBody = buildRequest(history, tools)

        val response = http.post(endpoint) {
            header("x-goog-api-key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(requestBody.toString())
        }

        val raw = response.bodyAsText()
        if (!response.status.isSuccess()) {
            // Surface a clear error; the Agent catches this and falls back to offline.
            throw GeminiException("Gemini API error ${response.status.value}: ${raw.take(300)}")
        }

        return parseResponse(raw)
    }

    fun close() = runCatching { http.close() }.let { }

    // --- request building --------------------------------------------------

    private fun buildRequest(history: List<AgentMessage>, tools: List<ToolInfo>): JsonObject = buildJsonObject {
        putJsonObject("system_instruction") {
            putJsonArray("parts") { addJsonObject { put("text", systemPrompt) } }
        }
        putJsonArray("contents") {
            history.forEach { add(it.toContent()) }
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                addJsonObject {
                    putJsonArray("function_declarations") {
                        tools.forEach { add(it.toDeclaration()) }
                    }
                }
            }
        }
    }

    private fun AgentMessage.toContent(): JsonObject = when (val msg = this) {
        is AgentMessage.User -> geminiContent("user") {
            addJsonObject { put("text", msg.text) }
        }
        is AgentMessage.AssistantText -> geminiContent("model") {
            addJsonObject { put("text", msg.text) }
        }
        is AgentMessage.AssistantToolCalls -> geminiContent("model") {
            msg.calls.forEach { call ->
                addJsonObject {
                    putJsonObject("functionCall") {
                        put("name", call.name)
                        put("args", call.arguments)
                    }
                }
            }
        }
        is AgentMessage.ToolResult -> geminiContent("user") {
            addJsonObject {
                putJsonObject("functionResponse") {
                    put("name", msg.name)
                    putJsonObject("response") { put("result", msg.content) }
                }
            }
        }
    }

    private fun geminiContent(role: String, parts: kotlinx.serialization.json.JsonArrayBuilder.() -> Unit) =
        buildJsonObject {
            put("role", role)
            putJsonArray("parts", parts)
        }

    /** Convert our generic JSON Schema into Gemini's expected (uppercase-typed) schema. */
    private fun ToolInfo.toDeclaration(): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        val properties = inputSchema["properties"]?.jsonObject
        if (properties != null && properties.isNotEmpty()) {
            putJsonObject("parameters") {
                put("type", "OBJECT")
                putJsonObject("properties") {
                    properties.forEach { (propName, propSchema) ->
                        val desc = (propSchema as? JsonObject)?.get("description")?.jsonPrimitive?.content.orEmpty()
                        putJsonObject(propName) {
                            put("type", "STRING")
                            if (desc.isNotEmpty()) put("description", desc)
                        }
                    }
                }
                val required = inputSchema["required"]?.jsonArray
                if (required != null && required.isNotEmpty()) {
                    put("required", buildJsonArray { required.forEach { add(it) } })
                }
            }
        }
    }

    // --- response parsing --------------------------------------------------

    private fun parseResponse(raw: String): BrainResponse {
        val root = json.parseToJsonElement(raw).jsonObject
        val parts = root["candidates"]?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?: return BrainResponse.FinalAnswer("(no response)")

        val calls = parts.mapNotNull { part ->
            val fc = part.jsonObject["functionCall"]?.jsonObject ?: return@mapNotNull null
            val callName = fc["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val args = fc["args"]?.jsonObject ?: buildJsonObject { }
            ToolCall(id = callName + "-" + System.nanoTime(), name = callName, arguments = args)
        }
        if (calls.isNotEmpty()) return BrainResponse.ToolRequests(calls)

        val textAnswer = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.content }
            .joinToString("\n").ifBlank { "Done." }
        return BrainResponse.FinalAnswer(textAnswer)
    }
}

/** Thrown on a non-success Gemini response so the Agent can fall back to offline mode. */
class GeminiException(message: String) : Exception(message)
