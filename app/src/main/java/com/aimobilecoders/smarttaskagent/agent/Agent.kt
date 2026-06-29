package com.aimobilecoders.smarttaskagent.agent

import com.aimobilecoders.smarttaskagent.mcp.McpClientManager
import com.aimobilecoders.smarttaskagent.mcp.ToolInfo
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The agent brain + loop (Component 3) — the heart of the demo.
 *
 * It owns the conversation transcript and runs the reason→act loop:
 *   1. ask the active brain what to do next,
 *   2. if it wants tools, call them through MCP and append the results,
 *   3. repeat until the brain returns a final answer or we hit [MAX_STEPS].
 *
 * Every interesting moment is emitted as a [LoopEvent] so the UI can render the
 * loop live. Destructive calls (delete) are gated behind [confirmDeletion].
 */
class Agent(
    private val mcp: McpClientManager,
    private val geminiBrain: GeminiBrain?,        // null when no API key is configured
    private val fallbackBrain: FallbackBrain,
    private val onBrainChanged: (String) -> Unit = {}
) {
    companion object {
        /** Hard cap on loop iterations — important on a phone to avoid runaway cost/battery. */
        const val MAX_STEPS = 6
    }

    private val transcript = mutableListOf<AgentMessage>()
    private var tools: List<ToolInfo> = emptyList()

    /** Starts on Gemini if available, otherwise the offline brain. */
    private var activeBrain: Brain = geminiBrain ?: fallbackBrain

    val activeBrainName: String get() = activeBrain.displayName

    /** Discover tools once (called after the MCP client connects). */
    suspend fun discoverTools(): List<ToolInfo> {
        tools = mcp.discoverTools()
        return tools
    }

    /**
     * Runs the loop for one user message. Returns the final answer text.
     *
     * @param confirmDeletion suspends until the user approves/denies a delete.
     */
    suspend fun handleUserMessage(
        userText: String,
        onEvent: (LoopEvent) -> Unit,
        confirmDeletion: suspend (ToolCall) -> Boolean
    ): String {
        transcript.add(AgentMessage.User(userText))

        var steps = 0
        while (steps < MAX_STEPS) {
            steps++
            onEvent(LoopEvent.Thinking(activeBrain.displayName))

            val response = nextResponse(onEvent) ?: return lastAssistantText()

            when (response) {
                is BrainResponse.FinalAnswer -> {
                    transcript.add(AgentMessage.AssistantText(response.text))
                    onEvent(LoopEvent.FinalAnswer(response.text))
                    return response.text
                }

                is BrainResponse.ToolRequests -> {
                    transcript.add(AgentMessage.AssistantToolCalls(response.calls))
                    for (call in response.calls) {
                        // Human-in-the-loop: never delete silently.
                        if (call.name == "delete_task" && !confirmDeletion(call)) {
                            onEvent(LoopEvent.DeletionCancelled(call.name))
                            transcript.add(
                                AgentMessage.ToolResult(
                                    call.id, call.name,
                                    "User cancelled the deletion; the task was NOT deleted."
                                )
                            )
                            continue
                        }

                        onEvent(LoopEvent.ToolStarted(call.name, prettyArgs(call.arguments)))
                        val result = runCatching { mcp.callTool(call.name, call.arguments) }
                            .getOrElse { "Tool error: ${it.message}" }
                        onEvent(LoopEvent.ToolFinished(call.name, TaskJson.summarize(call.name, result)))
                        transcript.add(AgentMessage.ToolResult(call.id, call.name, result))
                    }
                }
            }
        }

        val capped = "I reached the $MAX_STEPS-step limit before finishing. Please try a simpler request."
        onEvent(LoopEvent.MaxStepsReached(MAX_STEPS))
        transcript.add(AgentMessage.AssistantText(capped))
        return capped
    }

    /**
     * Ask the active brain for the next step. If Gemini fails (bad key, no network,
     * API error) we transparently switch to the offline brain and retry once.
     * Returns null only if even the fallback failed (an error was already emitted).
     */
    private suspend fun nextResponse(onEvent: (LoopEvent) -> Unit): BrainResponse? {
        return try {
            activeBrain.respond(transcript, tools)
        } catch (primaryError: Exception) {
            if (activeBrain === geminiBrain && geminiBrain != null) {
                activeBrain = fallbackBrain
                onBrainChanged(fallbackBrain.displayName)
                onEvent(LoopEvent.Thinking(fallbackBrain.displayName))
                runCatching { fallbackBrain.respond(transcript, tools) }
                    .getOrElse { fail(onEvent, it.message); null }
            } else {
                fail(onEvent, primaryError.message); null
            }
        }
    }

    private fun fail(onEvent: (LoopEvent) -> Unit, message: String?) {
        val text = "Agent error: ${message ?: "unknown error"}"
        onEvent(LoopEvent.Failed(text))
        transcript.add(AgentMessage.AssistantText(text))
    }

    private fun lastAssistantText(): String =
        (transcript.lastOrNull { it is AgentMessage.AssistantText } as? AgentMessage.AssistantText)?.text
            ?: "Something went wrong."

    /** Render tool arguments compactly for the activity trace, e.g. `{ title: "Call the bank" }`. */
    private fun prettyArgs(args: JsonObject): String {
        if (args.isEmpty()) return "{}"
        return args.entries.joinToString(prefix = "{ ", postfix = " }") { (key, value) ->
            val v = (value as? JsonPrimitive)?.content ?: value.toString()
            "$key: \"$v\""
        }
    }
}
