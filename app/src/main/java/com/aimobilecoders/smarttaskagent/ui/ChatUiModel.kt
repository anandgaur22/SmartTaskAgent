package com.aimobilecoders.smarttaskagent.ui

import com.aimobilecoders.smarttaskagent.agent.TaskView

/** Who sent a chat bubble. */
enum class Sender { USER, AGENT }

/** One activity-trace line, e.g. "🔧 Calling add_task { title: ... }". */
data class TraceStep(
    val kind: TraceKind,
    val title: String,
    val detail: String? = null
)

enum class TraceKind { THINKING, TOOL_START, TOOL_DONE, CANCELLED, FINAL, ERROR }

/**
 * A chat bubble. Agent bubbles can carry the [trace] of the loop that produced
 * them, so the live steps "collapse" into the finished message but remain
 * inspectable.
 */
data class ChatMessage(
    val sender: Sender,
    val text: String,
    val trace: List<TraceStep> = emptyList()
)

/** Connection state for the status badge. */
sealed interface ConnectionStatus {
    data object Connecting : ConnectionStatus
    data object Connected : ConnectionStatus
    data class Error(val message: String) : ConnectionStatus
}

/** Everything the chat screen renders, exposed as a single immutable snapshot. */
data class UiState(
    val connection: ConnectionStatus = ConnectionStatus.Connecting,
    val brainName: String = "…",
    val messages: List<ChatMessage> = emptyList(),
    val liveTrace: List<TraceStep> = emptyList(),
    val isBusy: Boolean = false,
    val tasks: List<TaskView> = emptyList(),
    val pendingDeleteTitle: String? = null
)
