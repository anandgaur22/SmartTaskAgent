package com.aimobilecoders.smarttaskagent.server

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import org.slf4j.LoggerFactory

private val log = LoggerFactory.getLogger("SmartTaskAgentServer")

// Bind on all interfaces so the Android emulator (via 10.0.2.2) and physical
// devices on the LAN can both reach it. Override the port with the first CLI arg.
private const val DEFAULT_PORT = 3001
private const val MCP_PATH = "/mcp"

/**
 * The Smart Task Agent MCP server.
 *
 * One shared [TaskStore] holds the data; one [Server] exposes the five task tools
 * over the Streamable HTTP transport. The same server instance is handed to every
 * client session, so all sessions see the same task list.
 */
fun main(args: Array<String>) {
    val port = args.firstOrNull()?.toIntOrNull() ?: DEFAULT_PORT

    val store = TaskStore()
    val mcpServer = buildServer(store)

    log.info("Starting Smart Task Agent MCP server on http://0.0.0.0:$port$MCP_PATH")
    log.info("Registered 5 tools: add_task, list_tasks, complete_task, delete_task, search_tasks")
    log.info("Emulator clients should connect to http://10.0.2.2:$port$MCP_PATH")

    embeddedServer(CIO, host = "0.0.0.0", port = port) {
        // mcpStreamableHttp installs ContentNegotiation itself; do not add it here.
        mcpStreamableHttp(path = MCP_PATH) { mcpServer }
    }.start(wait = true)
}

private fun buildServer(store: TaskStore): Server {
    val server = Server(
        serverInfo = Implementation(name = "smart-task-agent", version = "1.0.0"),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = false)
            )
        )
    )
    // Register tools once; log every call so `:server:run` shows the agent acting.
    server.registerTaskTools(store) { line -> log.info("tool call -> $line") }
    return server
}
