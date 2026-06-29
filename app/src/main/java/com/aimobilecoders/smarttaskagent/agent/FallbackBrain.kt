package com.aimobilecoders.smarttaskagent.agent

import com.aimobilecoders.smarttaskagent.mcp.ToolInfo
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/**
 * The offline, rule-based brain (Component 3, fallback).
 *
 * No API key, no network to an LLM — just keyword matching. It drives the *exact
 * same* agent loop, MCP tool calls, and UI events as the real model, so the demo
 * always runs end-to-end. It chains multiple steps:
 *   "add ... and show pending this week"  -> add_task, then list_tasks
 *   "mark the bank task as done"          -> search_tasks, then complete_task
 *
 * It is deliberately forgiving: anything that isn't clearly a list/complete/delete/
 * search command (and isn't a question) is treated as a NEW task to add — just like
 * most task apps. That avoids the "I didn't understand" dead end.
 *
 * Because it is stateless per call, it reconstructs "where am I" by inspecting the
 * transcript: which tools have already run since the latest user message.
 */
class FallbackBrain : Brain {

    override val displayName: String = "Offline"

    override suspend fun respond(history: List<AgentMessage>, tools: List<ToolInfo>): BrainResponse {
        val lastUserIndex = history.indexOfLast { it is AgentMessage.User }
        if (lastUserIndex == -1) return BrainResponse.FinalAnswer("How can I help with your tasks?")

        val userText = (history[lastUserIndex] as AgentMessage.User).text
        val since = history.drop(lastUserIndex + 1)
        val doneTools = since.filterIsInstance<AgentMessage.AssistantToolCalls>()
            .flatMap { it.calls.map { call -> call.name } }
            .toSet()
        val results = since.filterIsInstance<AgentMessage.ToolResult>()

        val intent = Intent.parse(userText)

        // 1) Creating a task comes first (also handles the implicit "this is a task" case).
        if (intent.add && "add_task" !in doneTools) {
            return single("add_task") {
                put("title", intent.addTitle)
                intent.addDue?.let { put("due_date", it) }
            }
        }

        // 2) Completing / deleting needs an id, so search by name first.
        if (intent.complete || intent.delete) {
            if ("search_tasks" !in doneTools) {
                return single("search_tasks") { put("query", intent.nameHint) }
            }
            val id = firstId(results)
            if (id == null) {
                return BrainResponse.FinalAnswer("I couldn't find a task matching \"${intent.nameHint}\".")
            }
            if (intent.complete && "complete_task" !in doneTools) {
                return single("complete_task") { put("id", id) }
            }
            if (intent.delete && "delete_task" !in doneTools) {
                return single("delete_task") { put("id", id) }
            }
        }

        // 3) Searching by text.
        if (intent.search && "search_tasks" !in doneTools) {
            return single("search_tasks") { put("query", intent.query) }
        }
        if (intent.search) {
            val found = results.lastOrNull { it.name == "search_tasks" }
                ?.let { TaskJson.parseTasks(it.content) } ?: emptyList()
            return BrainResponse.FinalAnswer(
                if (found.isEmpty()) "No tasks match \"${intent.query}\"."
                else "Found ${found.size} task(s):" + bulletList(found)
            )
        }

        // 4) Listing / showing tasks.
        if (intent.list && "list_tasks" !in doneTools) {
            return single("list_tasks") { put("filter", intent.filter) }
        }

        // 5) Nothing left to do — summarize what happened.
        return BrainResponse.FinalAnswer(buildAnswer(results))
    }

    private fun single(name: String, args: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) =
        BrainResponse.ToolRequests(
            listOf(ToolCall(id = UUID.randomUUID().toString().take(6), name = name, arguments = buildJsonObject(args)))
        )

    private fun firstId(results: List<AgentMessage.ToolResult>): String? {
        val source = results.lastOrNull { it.name == "search_tasks" || it.name == "list_tasks" } ?: return null
        return TaskJson.parseTasks(source.content).firstOrNull()?.id
    }

    private fun buildAnswer(results: List<AgentMessage.ToolResult>): String {
        if (results.isEmpty()) {
            return "I'm the offline assistant. Try: \"add buy milk tomorrow\", " +
                "\"show my tasks\", or \"mark the bank task as done\"."
        }
        val parts = mutableListOf<String>()
        for (r in results) {
            when (r.name) {
                "add_task" -> TaskJson.parseTasks(r.content).firstOrNull()?.let { t ->
                    parts += "Added \"${t.title}\"${t.dueDate?.let { d -> " (due $d)" } ?: ""}."
                }
                "list_tasks" -> parts += renderList(TaskJson.parseTasks(r.content))
                "complete_task", "delete_task" -> parts += r.content.lineSequence().first()
                "search_tasks" -> { /* internal step for complete/delete, not surfaced */ }
            }
        }
        return parts.joinToString("\n").ifBlank { "Done." }
    }

    private fun renderList(tasks: List<TaskView>): String =
        if (tasks.isEmpty()) "You have no matching tasks." else "Here are your tasks:" + bulletList(tasks)

    private fun bulletList(tasks: List<TaskView>): String = buildString {
        tasks.forEach { t ->
            append("\n• ${t.title}")
            t.dueDate?.let { append(" — due $it") }
            if (t.isComplete) append(" ✓")
        }
    }
}

/** Parsed user intent for the offline brain. Heuristic on purpose and easy to read. */
private data class Intent(
    val add: Boolean,
    val list: Boolean,
    val complete: Boolean,
    val delete: Boolean,
    val search: Boolean,
    val filter: String,
    val addTitle: String,
    val addDue: String?,
    val nameHint: String,
    val query: String
) {
    companion object {
        private val DATE_WORDS = listOf(
            "today", "tomorrow", "yesterday", "next week",
            "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"
        )
        private val QUESTION_STARTS = listOf(
            "what", "which", "how", "when", "where", "who", "do i", "is there", "are there", "show", "list"
        )

        fun parse(raw: String): Intent {
            val lower = raw.lowercase().trim()

            val explicitAdd = listOf(
                "add", "create", "new task", "remind me", "schedule", "need to",
                "have to", "got to", "to-do", "todo", "note to", "jot"
            ).any { it in lower }

            val complete = listOf("done", "complete", "finish", "mark ", "tick off", "check off")
                .any { it in lower } && !lower.contains("completed task")
            val delete = listOf("delete", "remove", "cancel", "clear").any { it in lower }
            val search = listOf("search", "find", "look for", "look up", "any task")
                .any { it in lower }
            val list = listOf(
                "show", "list", "what task", "what do i", "pending",
                "completed", "today", "this week", "due", "everything", "all task", "my task"
            ).any { it in lower }

            val isQuestion = lower.endsWith("?") || QUESTION_STARTS.any { lower.startsWith(it) }

            // The forgiving default: if it's not any recognized command and not a
            // question, assume the user is dictating a new task to add.
            val add = explicitAdd || (!list && !complete && !delete && !search && !isQuestion)

            val filter = when {
                "today" in lower -> "today"
                "this week" in lower || "week" in lower -> "this_week"
                "pending" in lower -> "pending"
                "completed" in lower -> "completed"
                else -> "all"
            }

            val (title, due) = extractAdd(raw)
            return Intent(
                add = add,
                list = list,
                complete = complete,
                delete = delete,
                search = search,
                filter = filter,
                addTitle = title,
                addDue = due,
                nameHint = extractNameHint(lower),
                query = extractQuery(lower)
            )
        }

        private fun extractAdd(raw: String): Pair<String, String?> {
            val triggers = listOf(
                "add a task to", "add task to", "add a reminder to", "remind me to",
                "create a task to", "i need to", "i have to", "need to", "have to",
                "add a task", "add task", "add", "create", "schedule", "note to", "jot down"
            )
            val lower = raw.lowercase()
            val start = triggers.firstNotNullOfOrNull { t ->
                val i = lower.indexOf(t)
                if (i != -1) i + t.length else null
            } ?: 0

            // Cut the clause at the first "and/then/," that starts a second instruction.
            var clause = raw.substring(start)
            val cutMarkers = listOf(", and then", " and then", ", then", " then ", ", and ", " and show", " and list", ",")
            val cut = cutMarkers.mapNotNull { m -> clause.lowercase().indexOf(m).takeIf { it >= 0 } }.minOrNull()
            if (cut != null) clause = clause.substring(0, cut)
            clause = clause.trim().removePrefix("to ").trim()

            // Pull a trailing date word out of the clause if present.
            var due: String? = null
            val cl = clause.lowercase()
            for (d in DATE_WORDS) {
                if (cl.contains(d)) {
                    due = d
                    clause = Regex(d, RegexOption.IGNORE_CASE).replace(clause, "").trim()
                    break
                }
            }
            val title = clause.trim(' ', ',', '.').ifBlank { "New task" }
            return title to due
        }

        private fun extractNameHint(lower: String): String {
            Regex("the (.+?) task").find(lower)?.groupValues?.get(1)?.let { return it.trim() }
            val stop = setOf(
                "mark", "as", "done", "complete", "completed", "finish", "finished",
                "delete", "remove", "the", "task", "please", "my", "a", "to", "is", "off",
                "tick", "check", "cancel", "clear"
            )
            return lower.split(' ', ',', '.').filter { it.isNotBlank() && it !in stop }
                .joinToString(" ").trim().ifBlank { lower.trim() }
        }

        private fun extractQuery(lower: String): String {
            val stop = setOf(
                "search", "find", "look", "for", "up", "any", "task", "tasks",
                "the", "my", "a", "is", "there", "do", "i", "have", "with"
            )
            return lower.split(' ', ',', '.', '?').filter { it.isNotBlank() && it !in stop }
                .joinToString(" ").trim().ifBlank { lower.trim() }
        }
    }
}
