package com.aimobilecoders.smarttaskagent.server

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private val json = Json { prettyPrint = false; encodeDefaults = true }

/** A JSON-schema `{ "type": "string", "description": ... }` fragment for one argument. */
private fun stringProperty(description: String): JsonObject = buildJsonObject {
    put("type", "string")
    put("description", description)
}

/**
 * Pull a string argument out of an MCP `tools/call` request (null if absent/blank).
 * `request.arguments` is nullable in the SDK, so this is an extension on `JsonObject?`.
 */
private fun JsonObject?.arg(name: String): String? =
    this?.get(name)?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }

private fun text(message: String) = CallToolResult(content = listOf(TextContent(message)))

private fun Task.toJsonText(): String = json.encodeToString(Task.serializer(), this)
private fun List<Task>.toJsonText(): String =
    json.encodeToString(ListSerializer(Task.serializer()), this)

/**
 * Registers all five task tools on [server]. Each tool gets:
 *  - a clear, action-oriented name and description written FOR AN LLM,
 *  - a JSON-schema input so the model knows exactly what arguments to send,
 *  - a handler that mutates [store] and returns the result as JSON text.
 *
 * [onCall] lets the entry point log every invocation to the console.
 */
fun Server.registerTaskTools(store: TaskStore, onCall: (String) -> Unit) {

    // 1) add_task -----------------------------------------------------------
    addTool(
        name = "add_task",
        description = "Create a new task. Use this whenever the user wants to add, " +
            "create, schedule, or remember something to do. Returns the created task " +
            "including its generated id.",
        // NOTE: requiredness is stated in the description and enforced in the handler.
        // We keep the schema to `properties` only so it compiles across SDK point
        // releases (the SDK README documents `properties`; `required` varies).
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                put("title", stringProperty("REQUIRED. Short description of the task, e.g. 'Call the bank'."))
                put("due_date", stringProperty("Optional due date. Accepts ISO (2026-06-20) or words like 'today'/'tomorrow'/'friday'."))
            }
        )
    ) { request ->
        val title = request.arguments.arg("title")
            ?: return@addTool text("Error: 'title' is required to add a task.")
        val dueDate = request.arguments.arg("due_date")
        val created = store.add(title, dueDate)
        onCall("add_task(title=\"$title\", due_date=${dueDate ?: "—"}) -> id=${created.id}")
        text(created.toJsonText())
    }

    // 2) list_tasks ---------------------------------------------------------
    addTool(
        name = "list_tasks",
        description = "List tasks, optionally filtered. Use this to answer 'what do I " +
            "have to do', 'show pending tasks', 'what's due today/this week', etc. " +
            "filter is one of: all, pending, completed, today, this_week. Defaults to all.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                put("filter", stringProperty("Optional. One of: all, pending, completed, today, this_week."))
            }
        )
    ) { request ->
        val filter = TaskFilter.fromWire(request.arguments.arg("filter"))
        val results = store.list(filter)
        onCall("list_tasks(filter=${filter.wire}) -> ${results.size} task(s)")
        text(results.toJsonText())
    }

    // 3) complete_task ------------------------------------------------------
    addTool(
        name = "complete_task",
        description = "Mark a task as complete/done. Requires the task id (get it from " +
            "list_tasks or search_tasks first if you only know the title).",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                put("id", stringProperty("REQUIRED. The id of the task to complete."))
            }
        )
    ) { request ->
        val id = request.arguments.arg("id")
            ?: return@addTool text("Error: 'id' is required to complete a task.")
        val updated = store.complete(id)
        onCall("complete_task(id=$id) -> ${if (updated != null) "ok" else "not found"}")
        if (updated == null) text("No task found with id '$id'.")
        else text("Completed task '${updated.title}' (id: ${updated.id}).")
    }

    // 4) delete_task --------------------------------------------------------
    addTool(
        name = "delete_task",
        description = "Permanently delete a task by id. This is destructive and cannot " +
            "be undone. Requires the task id (look it up with list_tasks/search_tasks first).",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                put("id", stringProperty("REQUIRED. The id of the task to delete."))
            }
        )
    ) { request ->
        val id = request.arguments.arg("id")
            ?: return@addTool text("Error: 'id' is required to delete a task.")
        val removed = store.delete(id)
        onCall("delete_task(id=$id) -> ${if (removed) "deleted" else "not found"}")
        if (removed) text("Deleted task with id '$id'.")
        else text("No task found with id '$id'.")
    }

    // 5) search_tasks -------------------------------------------------------
    addTool(
        name = "search_tasks",
        description = "Find tasks whose title contains the given text (case-insensitive). " +
            "Use this when the user refers to a task by name, e.g. 'the bank task', so you " +
            "can discover its id before completing or deleting it.",
        inputSchema = ToolSchema(
            properties = buildJsonObject {
                put("query", stringProperty("REQUIRED. Text to search for within task titles."))
            }
        )
    ) { request ->
        val query = request.arguments.arg("query")
            ?: return@addTool text("Error: 'query' is required to search tasks.")
        val results = store.search(query)
        onCall("search_tasks(query=\"$query\") -> ${results.size} match(es)")
        text(results.toJsonText())
    }
}
