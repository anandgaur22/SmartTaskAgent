package com.aimobilecoders.smarttaskagent.mcp

import kotlinx.serialization.json.JsonObject

/**
 * A flattened view of one MCP tool, decoupled from the SDK types so the rest of
 * the app (the agent, the brains) never imports MCP classes directly.
 *
 * [inputSchema] is the JSON Schema object the model needs to build valid
 * arguments: `{ "type": "object", "properties": { ... }, "required": [ ... ] }`.
 */
data class ToolInfo(
    val name: String,
    val description: String,
    val inputSchema: JsonObject
)
