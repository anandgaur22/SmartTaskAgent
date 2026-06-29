package com.aimobilecoders.smarttaskagent.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** A task as the app understands it (parsed from the server's JSON tool results). */
data class TaskView(
    val id: String,
    val title: String,
    val dueDate: String?,
    val isComplete: Boolean
)

/**
 * Helpers for reading the JSON our MCP tools return. The server returns either a
 * single task object, an array of tasks, or a plain confirmation sentence; these
 * helpers tolerate all three.
 */
object TaskJson {
    private val json = Json { ignoreUnknownKeys = true }

    fun parseTasks(content: String): List<TaskView> {
        val element = runCatching { json.parseToJsonElement(content) }.getOrNull() ?: return emptyList()
        return when (element) {
            is JsonArray -> element.mapNotNull { (it as? JsonObject)?.let(::toTask) }
            is JsonObject -> listOfNotNull(toTask(element))
            else -> emptyList()
        }
    }

    private fun toTask(obj: JsonObject): TaskView? {
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        return TaskView(
            id = id,
            title = obj["title"]?.jsonPrimitive?.contentOrNull ?: "(untitled)",
            dueDate = obj["dueDate"]?.jsonPrimitive?.contentOrNull,
            isComplete = obj["isComplete"]?.jsonPrimitive?.booleanOrNull ?: false
        )
    }

    /** A short, human summary of a tool result for the activity trace. */
    fun summarize(toolName: String, content: String): String {
        val tasks = parseTasks(content)
        return when {
            tasks.size == 1 && toolName == "add_task" -> "created '${tasks.first().title}' (id ${tasks.first().id})"
            tasks.isNotEmpty() -> "${tasks.size} task(s)"
            else -> content.lineSequence().firstOrNull()?.take(80).orEmpty()
        }
    }
}
