package com.aimobilecoders.smarttaskagent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aimobilecoders.smarttaskagent.agent.Agent
import com.aimobilecoders.smarttaskagent.agent.FallbackBrain
import com.aimobilecoders.smarttaskagent.agent.GeminiBrain
import com.aimobilecoders.smarttaskagent.agent.LoopEvent
import com.aimobilecoders.smarttaskagent.agent.TaskJson
import com.aimobilecoders.smarttaskagent.agent.ToolCall
import com.aimobilecoders.smarttaskagent.mcp.McpClientManager
import com.aimobilecoders.smarttaskagent.ui.ChatMessage
import com.aimobilecoders.smarttaskagent.ui.ConnectionStatus
import com.aimobilecoders.smarttaskagent.ui.Sender
import com.aimobilecoders.smarttaskagent.ui.TraceKind
import com.aimobilecoders.smarttaskagent.ui.TraceStep
import com.aimobilecoders.smarttaskagent.ui.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * MVVM glue: owns the [Agent], exposes [UiState] as a [StateFlow], and translates
 * loop events into UI updates. All work runs in [viewModelScope], so it is
 * cancelled cleanly when the screen goes away.
 */
class TaskAgentViewModel : ViewModel() {

    private val mcp = McpClientManager(serverUrl = "http://10.0.2.2:3001/mcp")

    private val geminiBrain: GeminiBrain? =
        BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() }?.let { GeminiBrain(it) }

    private val agent = Agent(
        mcp = mcp,
        geminiBrain = geminiBrain,
        fallbackBrain = FallbackBrain(),
        onBrainChanged = { name -> _uiState.update { it.copy(brainName = name) } }
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState = _uiState.asStateFlow()

    // Set while a delete confirmation dialog is showing; completed by the dialog buttons.
    private var deleteDecision: CompletableDeferred<Boolean>? = null

    init {
        connect()
    }

    fun connect() {
        _uiState.update { it.copy(connection = ConnectionStatus.Connecting) }
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    mcp.connect()
                    agent.discoverTools()
                }
            }.onSuccess {
                _uiState.update {
                    it.copy(connection = ConnectionStatus.Connected, brainName = agent.activeBrainName)
                }
                refreshTasks()
            }.onFailure { e ->
                _uiState.update {
                    it.copy(connection = ConnectionStatus.Error(e.message ?: "Could not reach the MCP server."))
                }
            }
        }
    }

    fun sendMessage(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || _uiState.value.isBusy) return

        _uiState.update {
            it.copy(
                messages = it.messages + ChatMessage(Sender.USER, trimmed),
                liveTrace = emptyList(),
                isBusy = true
            )
        }

        viewModelScope.launch {
            val collected = mutableListOf<TraceStep>()
            val finalText = withContext(Dispatchers.IO) {
                agent.handleUserMessage(
                    userText = trimmed,
                    onEvent = { event ->
                        val step = event.toTraceStep()
                        if (step != null) {
                            collected += step
                            _uiState.update { it.copy(liveTrace = collected.toList()) }
                        }
                        // Refresh the visible task list right after any state-changing tool.
                        if (event is LoopEvent.ToolFinished) {
                            viewModelScope.launch { refreshTasks() }
                        }
                    },
                    confirmDeletion = { call -> confirmDeletion(call) }
                )
            }

            // Collapse the live trace into the finished agent bubble.
            _uiState.update {
                it.copy(
                    messages = it.messages + ChatMessage(Sender.AGENT, finalText, trace = collected.toList()),
                    liveTrace = emptyList(),
                    isBusy = false
                )
            }
            refreshTasks()
        }
    }

    // --- delete confirmation (human-in-the-loop) ---------------------------

    private suspend fun confirmDeletion(call: ToolCall): Boolean {
        val id = call.arguments["id"]?.let { it.toString().trim('"') }
        val title = _uiState.value.tasks.firstOrNull { it.id == id }?.title ?: "task $id"
        val deferred = CompletableDeferred<Boolean>()
        deleteDecision = deferred
        _uiState.update { it.copy(pendingDeleteTitle = title) }
        return deferred.await()
    }

    fun onDeleteDecision(approved: Boolean) {
        _uiState.update { it.copy(pendingDeleteTitle = null) }
        deleteDecision?.complete(approved)
        deleteDecision = null
    }

    // --- task panel --------------------------------------------------------

    private suspend fun refreshTasks() {
        runCatching {
            withContext(Dispatchers.IO) {
                mcp.callTool("list_tasks", buildJsonObject { put("filter", "all") })
            }
        }.onSuccess { json ->
            _uiState.update { it.copy(tasks = TaskJson.parseTasks(json)) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        mcp.close()
        geminiBrain?.close()
    }
}

/** Map a loop event to a trace line; returns null for events we don't render. */
private fun LoopEvent.toTraceStep(): TraceStep? = when (this) {
    is LoopEvent.Thinking -> TraceStep(TraceKind.THINKING, "Thinking…", "via $brain")
    is LoopEvent.ToolStarted -> TraceStep(TraceKind.TOOL_START, "Calling $name", argsPretty)
    is LoopEvent.ToolFinished -> TraceStep(TraceKind.TOOL_DONE, "$name", summary)
    is LoopEvent.DeletionCancelled -> TraceStep(TraceKind.CANCELLED, "Deletion cancelled", "user declined")
    is LoopEvent.FinalAnswer -> TraceStep(TraceKind.FINAL, "Final answer", null)
    is LoopEvent.Failed -> TraceStep(TraceKind.ERROR, "Error", message)
    is LoopEvent.MaxStepsReached -> TraceStep(TraceKind.ERROR, "Step limit reached", "stopped after $steps steps")
}
