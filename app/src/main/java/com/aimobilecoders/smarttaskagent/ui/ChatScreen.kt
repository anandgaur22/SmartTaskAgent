package com.aimobilecoders.smarttaskagent.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimobilecoders.smarttaskagent.TaskAgentViewModel
import com.aimobilecoders.smarttaskagent.agent.TaskView
import com.aimobilecoders.smarttaskagent.ui.theme.SuccessGreen

private val HeaderGradient = Brush.linearGradient(listOf(Color(0xFF7B61FF), Color(0xFF5B3EE8)))
private val SuggestionPrompts = listOf(
    "Add a task to call the bank tomorrow, and then show me everything pending this week",
    "What tasks do I have?",
    "Mark the bank task as done"
)

/**
 * The single chat screen (Component 4) — the star of the demo: the agent's loop is
 * rendered live, step by step, then collapses into the answer bubble.
 */
@Composable
fun TaskAgentScreen(vm: TaskAgentViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val listState = rememberLazyListState()

    val showWelcome = state.messages.isEmpty()
    LaunchedEffect(state.messages.size, state.liveTrace.size) {
        val count = state.messages.size + if (state.liveTrace.isNotEmpty()) 1 else 0
        if (count > 0) listState.animateScrollToItem(count - 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AgentHeader(state.connection, state.brainName)

        (state.connection as? ConnectionStatus.Error)?.let { err ->
            ConnectionErrorBanner(err.message, onRetry = vm::connect)
        }

        TaskPanel(state.tasks)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showWelcome) {
                item { WelcomeState(enabled = state.connection is ConnectionStatus.Connected, onPick = vm::sendMessage) }
            }
            items(state.messages.size) { i -> MessageBubble(state.messages[i]) }
            if (state.liveTrace.isNotEmpty()) {
                item { ActivityTraceCard(state.liveTrace, live = true) }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }

        InputBar(
            enabled = state.connection is ConnectionStatus.Connected && !state.isBusy,
            onSend = vm::sendMessage
        )
    }

    // Human-in-the-loop confirmation before any delete actually executes.
    state.pendingDeleteTitle?.let { title ->
        AlertDialog(
            onDismissRequest = { vm.onDeleteDecision(false) },
            title = { Text("Delete task?") },
            text = { Text("This will permanently delete \"$title\". This can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.onDeleteDecision(true) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { vm.onDeleteDecision(false) }) { Text("Cancel") } }
        )
    }
}

// --- Header --------------------------------------------------------------

@Composable
private fun AgentHeader(connection: ConnectionStatus, brainName: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(HeaderGradient)
    ) {
        Column(
            Modifier
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) { Text("🧠", fontSize = 20.sp) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "Smart Task Agent",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        "MCP-powered task agent",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                ConnectionPill(connection)
                Spacer(Modifier.width(8.dp))
                Pill(
                    text = "🧠 $brainName",
                    bg = Color.White.copy(alpha = 0.18f),
                    fg = Color.White
                )
            }
        }
    }
}

@Composable
private fun ConnectionPill(connection: ConnectionStatus) {
    val (label, dot) = when (connection) {
        ConnectionStatus.Connecting -> "Connecting…" to Color(0xFFFFD166)
        ConnectionStatus.Connected -> "Connected" to Color(0xFF7CF5A0)
        is ConnectionStatus.Error -> "Server offline" to Color(0xFFFF8A8A)
    }
    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.18f)) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun Pill(text: String, bg: Color, fg: Color) {
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Text(
            text,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ConnectionErrorBanner(message: String, onRetry: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "⚠️  Can't reach the MCP server.\n$message",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

// --- Welcome -------------------------------------------------------------

@Composable
private fun WelcomeState(enabled: Boolean, onPick: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(HeaderGradient),
            contentAlignment = Alignment.Center
        ) { Text("🧠", fontSize = 38.sp) }
        Spacer(Modifier.height(14.dp))
        Text(
            "Hi! I'm your Task Agent",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Ask in plain English — I'll choose the right tools and show every step of my thinking.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(20.dp))
        Text(
            "TRY ONE OF THESE",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 8.dp)
        )
        SuggestionPrompts.forEach { prompt ->
            SuggestionChip(prompt, enabled) { onPick(prompt) }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SuggestionChip(text: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("💬", fontSize = 16.sp)
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

// --- Task panel ----------------------------------------------------------

@Composable
private fun TaskPanel(tasks: List<TaskView>) {
    var expanded by remember { mutableStateOf(true) }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().padding(12.dp).animateContentSize()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Your Tasks",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(8.dp))
                    CountBadge(tasks.size)
                }
                Text(
                    if (expanded) "Hide ▴" else "Show ▾",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (expanded) {
                Spacer(Modifier.height(10.dp))
                if (tasks.isEmpty()) {
                    Text(
                        "No tasks yet — add one below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    tasks.forEachIndexed { i, task ->
                        TaskRow(task)
                        if (i < tasks.lastIndex) Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CountBadge(count: Int) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
        Text(
            "$count",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun TaskRow(task: TaskView) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(task.isComplete)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (task.isComplete) FontWeight.Normal else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textDecoration = if (task.isComplete) TextDecoration.LineThrough else null
            )
            Text(
                "id ${task.id}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        task.dueDate?.let { DueBadge(it) }
    }
}

@Composable
private fun StatusDot(complete: Boolean) {
    if (complete) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(SuccessGreen),
            contentAlignment = Alignment.Center
        ) { Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    } else {
        Box(
            Modifier.size(22.dp).clip(CircleShape)
                .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )
    }
}

@Composable
private fun DueBadge(due: String) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Text(
            "📅 $due",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

// --- Chat bubbles --------------------------------------------------------

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.sender == Sender.USER
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        if (!isUser) {
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(HeaderGradient),
                contentAlignment = Alignment.Center
            ) { Text("🧠", fontSize = 15.sp) }
            Spacer(Modifier.width(8.dp))
        }
        Column(horizontalAlignment = if (isUser) Alignment.End else Alignment.Start) {
            val shape = if (isUser) {
                RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
            } else {
                RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp)
            }
            Surface(
                color = if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                shape = shape,
                shadowElevation = 2.dp,
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Text(
                    message.text,
                    color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
            if (!isUser && message.trace.isNotEmpty()) CollapsedTrace(message.trace)
        }
    }
}

@Composable
private fun CollapsedTrace(trace: List<TraceStep>) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 4.dp).animateContentSize()) {
        Text(
            if (open) "Hide steps ▴" else "⚙ Show ${trace.size} steps ▾",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { open = !open }.padding(vertical = 3.dp)
        )
        if (open) ActivityTraceCard(trace, live = false)
    }
}

// --- Activity trace ------------------------------------------------------

@Composable
private fun ActivityTraceCard(steps: List<TraceStep>, live: Boolean) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth().animateContentSize()
    ) {
        Column(Modifier.padding(14.dp)) {
            if (live) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Agent is working…",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            steps.forEach { step -> TraceLine(step) }
        }
    }
}

@Composable
private fun TraceLine(step: TraceStep) {
    val (emoji, tint) = when (step.kind) {
        TraceKind.THINKING -> "🤔" to MaterialTheme.colorScheme.primary
        TraceKind.TOOL_START -> "🔧" to Color(0xFFF59E0B)
        TraceKind.TOOL_DONE -> "✅" to SuccessGreen
        TraceKind.CANCELLED -> "🚫" to MaterialTheme.colorScheme.error
        TraceKind.FINAL -> "💬" to MaterialTheme.colorScheme.tertiary
        TraceKind.ERROR -> "⚠️" to MaterialTheme.colorScheme.error
    }
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) { Text(emoji, fontSize = 12.sp) }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                step.title,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
            step.detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.07f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

// --- Input bar -----------------------------------------------------------

@Composable
private fun InputBar(enabled: Boolean, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.weight(1f)
            ) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                    if (text.isEmpty()) {
                        Text(
                            "Ask me to add or show tasks…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        enabled = enabled,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 16.sp
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            SendButton(active = enabled && text.isNotBlank()) {
                onSend(text)
                text = ""
            }
        }
    }
}

@Composable
private fun SendButton(active: Boolean, onClick: () -> Unit) {
    val brush = if (active) HeaderGradient
    else Brush.linearGradient(listOf(Color(0xFFBFBFD0), Color(0xFFBFBFD0)))
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(brush)
            .clickable(enabled = active, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(20.dp)) {
            val w = size.width
            val h = size.height
            val sw = 2.4.dp.toPx()
            // Upward "send" arrow.
            drawLine(Color.White, Offset(w / 2f, h * 0.82f), Offset(w / 2f, h * 0.20f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(Color.White, Offset(w * 0.27f, h * 0.45f), Offset(w / 2f, h * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(Color.White, Offset(w * 0.73f, h * 0.45f), Offset(w / 2f, h * 0.18f), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}
