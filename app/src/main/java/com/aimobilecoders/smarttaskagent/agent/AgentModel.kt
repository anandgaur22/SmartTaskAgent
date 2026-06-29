package com.aimobilecoders.smarttaskagent.agent

import kotlinx.serialization.json.JsonObject

/**
 * One request from the model to run a tool.
 * [id] correlates the call with its result when we feed it back to the model.
 */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject
)

/**
 * The brain's reply at one step of the loop: either it's done (text), or it wants
 * the host to run one or more tools and come back.
 */
sealed interface BrainResponse {
    data class FinalAnswer(val text: String) : BrainResponse
    data class ToolRequests(val calls: List<ToolCall>) : BrainResponse
}

/**
 * The running transcript the agent maintains and replays to the brain each step.
 * Brain-agnostic: each brain translates this into its own format (Gemini contents,
 * or simple keyword inspection for the offline brain).
 */
sealed interface AgentMessage {
    data class User(val text: String) : AgentMessage
    data class AssistantText(val text: String) : AgentMessage
    data class AssistantToolCalls(val calls: List<ToolCall>) : AgentMessage
    data class ToolResult(val callId: String, val name: String, val content: String) : AgentMessage
}

/**
 * Events streamed out of the loop so the UI can render the agent thinking and
 * acting, step by step. This is the "visible loop" that makes the architecture
 * tangible in the demo.
 */
sealed interface LoopEvent {
    data class Thinking(val brain: String) : LoopEvent
    data class ToolStarted(val name: String, val argsPretty: String) : LoopEvent
    data class ToolFinished(val name: String, val summary: String) : LoopEvent
    data class DeletionCancelled(val name: String) : LoopEvent
    data class FinalAnswer(val text: String) : LoopEvent
    data class Failed(val message: String) : LoopEvent
    data class MaxStepsReached(val steps: Int) : LoopEvent
}

/**
 * The pluggable LLM "brain". Two implementations: [GeminiBrain] (real model via
 * function calling) and [FallbackBrain] (offline keyword rules). The agent loop
 * is identical for both.
 */
interface Brain {
    /** Display name shown in the UI badge, e.g. "Gemini" or "Offline". */
    val displayName: String

    /** Decide the next step given the transcript so far and the available tools. */
    suspend fun respond(history: List<AgentMessage>, tools: List<com.aimobilecoders.smarttaskagent.mcp.ToolInfo>): BrainResponse
}
