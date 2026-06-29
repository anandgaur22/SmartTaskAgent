# Smart Task Agent — an Android AI agent built on MCP

A runnable demo that accompanies the blog *"Building AI agents in Android with the
Model Context Protocol."* You type plain English — *"add a task to call the bank
tomorrow, and then show me everything pending this week"* — and an agent decides
which tools to call, calls them over **MCP**, and replies in natural language.

The point of this project is to make the **agent loop visible**. While the agent
works, the UI renders each step live:

```
🤔 Thinking…
🔧 Calling add_task   { title: "call the bank", due_date: "tomorrow" }
✅ add_task → created 'call the bank' (id 7f3a)
🔧 Calling list_tasks { filter: "this_week" }
✅ list_tasks → 3 task(s)
💬 Final answer
```

…and the task list on screen updates as the tools run — proving the agent *acts*,
not just talks.

## Screenshot

<p align="center">
  <img src="screenshot/Screenshot.png" alt="Smart Task Agent app screenshot" width="320"/>
</p>

---

## The three MCP roles, in one project

| Role       | Where                            | What it does                                              |
|------------|----------------------------------|-----------------------------------------------------------|
| **Host**   | the Android app (`:app`)         | runs the UI and the agent                                 |
| **Client** | `McpClientManager` inside `:app` | official Kotlin MCP SDK client over **Streamable HTTP**   |
| **Server** | `:server` (Kotlin + Ktor)        | exposes the five task tools and owns the task data        |

Plus the **agent loop** (`Agent.kt`) that ties an LLM "brain" to the MCP "hands".

```
smart-task-agent/
├── server/                       # Kotlin + Ktor MCP server  (./gradlew :server:run)
│   └── src/main/kotlin/.../server/
│       ├── Models.kt             # Task + TaskFilter
│       ├── TaskStore.kt          # in-memory store (seeded) + natural-date parsing
│       ├── TaskTools.kt          # the 5 MCP tools + JSON schemas
│       └── ServerMain.kt         # boots Streamable HTTP on :3001/mcp, logs tools
├── app/                          # Android app (open in Android Studio)
│   └── src/main/java/.../smarttaskagent/
│       ├── mcp/McpClientManager.kt   # MCP client: connect / discoverTools / callTool
│       ├── mcp/ToolInfo.kt
│       ├── agent/Agent.kt            # the reason→act loop (MAX_STEPS = 6) + events
│       ├── agent/Brain.kt-types      # AgentModel.kt: Brain interface, events, messages
│       ├── agent/GeminiBrain.kt      # real LLM via Gemini function calling
│       ├── agent/FallbackBrain.kt    # offline keyword brain (no API key needed)
│       ├── TaskAgentViewModel.kt     # MVVM: StateFlow, drives the loop, delete dialog
│       └── ui/ChatScreen.kt          # chat + live activity trace + task panel
├── README.md
├── local.properties.example
└── settings.gradle.kts           # includes :app and :server
```

---

## Prerequisites

- **Android Studio** (recent stable) with an emulator or a device on API 24+.
- **JDK 17** for the server module.
- That's it. **No API key is required** to run the demo (see *Brains* below).

---

## Run order (server first, then app)

> Start the server **before** launching the app, or the app will show a
> "can't reach the MCP server" banner (with a Retry button).

### 1. Start the MCP server

```bash
./gradlew :server:run
```

You should see:

```
Starting Smart Task Agent MCP server on http://0.0.0.0:3001/mcp
Registered 5 tools: add_task, list_tasks, complete_task, delete_task, search_tasks
Emulator clients should connect to http://10.0.2.2:3001/mcp
```

Every tool call is logged too, so you can watch the agent act from the terminal:

```
tool call -> add_task(title="call the bank", due_date=tomorrow) -> id=7f3a
tool call -> list_tasks(filter=this_week) -> 3 task(s)
```

**Optional:** verify the server independently with the MCP Inspector:

```bash
npx -y @modelcontextprotocol/inspector
# connect to http://localhost:3001/mcp
```

### 2. Run the Android app

Open the project in Android Studio and run the `app` configuration on an emulator.
On first connect it discovers the five tools and shows a green **● Connected** badge
plus a **🧠 brain** badge (Gemini or Offline).

---

## Emulator networking — the `10.0.2.2` note

The server runs on your development machine as plain HTTP. From inside the Android
**emulator**, your machine's loopback is reachable at the special address
**`10.0.2.2`**, *not* `localhost` (which would be the emulator itself). So the app
connects to `http://10.0.2.2:3001/mcp` (see `McpClientManager`).

- **Cleartext:** `res/xml/network_security_config.xml` permits HTTP only to
  `10.0.2.2` / `localhost` / `127.0.0.1`. Everything else stays on TLS.
- **Physical device:** the server binds `0.0.0.0`, so set `serverUrl` in
  `TaskAgentViewModel` to your machine's LAN IP (e.g. `http://192.168.1.20:3001/mcp`)
  and make sure both are on the same network.

---

## The two brains (and why it always runs)

The agent talks to a pluggable `Brain`. Two implementations sit behind the same
interface, and the loop is identical for both:

- **`GeminiBrain`** — the real LLM, using Google Gemini **function calling**. It is
  used automatically when a `GEMINI_API_KEY` is configured.
- **`FallbackBrain`** — an offline, rule-based brain (keyword matching). No key, no
  network to an LLM. It drives the *same* MCP tools and the *same* visible loop, so
  the demo runs end-to-end with **zero API keys**. It even chains steps
  (search → complete, add → list).

If Gemini is configured but errors at runtime (bad key, no Wi-Fi, API error), the
agent **transparently switches** to the offline brain mid-request and the badge
updates to reflect it.

### Setting a Gemini key (optional)

1. Copy the example file and add your key (get one at
   <https://aistudio.google.com/app/apikey>):

   ```bash
   cp local.properties.example local.properties   # if you don't already have one
   # then edit local.properties:
   GEMINI_API_KEY=your_key_here
   ```

2. Rebuild. The key is read in `app/build.gradle.kts` and exposed as
   `BuildConfig.GEMINI_API_KEY`. It is **never hard-coded** and `local.properties`
   is git-ignored.

> **Design note.** `GeminiBrain` calls the Gemini REST API directly through the same
> Ktor engine the MCP client uses, instead of the standalone Gemini Android SDK. The
> SDK is deprecated (superseded by Firebase AI Logic) and its Kotlin function-calling
> types have changed repeatedly between releases; calling the stable REST contract
> keeps the demo buildable and makes the
> `function_declarations → functionCall → functionResponse` flow explicit. Because
> everything is behind the `Brain` interface, swapping in Firebase AI Logic or the
> SDK only touches that one file.

---

## Demo script (read aloud)

1. **"Add a task to call the bank tomorrow, and then show me everything pending this
   week."**
   → Watch the trace: `add_task` runs, then `list_tasks` with a week filter, then a
   natural-language summary. The Tasks panel gains the new task.
2. **"What tasks do I have?"** → single `list_tasks` call.
3. **"Mark the bank task as done."** → `search_tasks` to find the id, then
   `complete_task`. The task shows a ✓.
4. **"Delete the dentist task."** → `search_tasks`, then a **confirmation dialog**
   appears (human-in-the-loop). Approve it and `delete_task` runs; the task
   disappears from the panel.

Tap **"Show N steps"** under any answer to re-open its collapsed trace.

---

## Safety & constraints (where to look in the code)

- **Human-in-the-loop for deletes** — `delete_task` is gated behind a confirmation
  dialog *before* the call executes (`Agent.handleUserMessage` →
  `confirmDeletion`, wired to the dialog in `TaskAgentViewModel` / `ChatScreen`).
- **Bounded loop** — `Agent.MAX_STEPS = 6`; hitting the cap returns a graceful
  message instead of looping forever.
- **Lifecycle-aware** — the loop runs in `viewModelScope`, so it cancels cleanly when
  you leave the screen.
- **No secrets in VCS** — key via `local.properties` → `BuildConfig`;
  `local.properties.example` is the template.
- **Graceful failure** — server unreachable, tool error, and LLM error each surface a
  clear message; none crash the app.

---

## Troubleshooting

| Symptom | Fix |
|---|---|
| App shows "Can't reach the MCP server" | Start `./gradlew :server:run` first, then tap **Retry**. Confirm the log shows port `3001`. |
| Works in terminal/Inspector but not the app | You're likely using `localhost` from the emulator. It must be `10.0.2.2` (already the default). |
| Physical device can't connect | Point `serverUrl` at your machine's LAN IP and bind/firewall accordingly. |
| Badge says **Offline** even with a key | Check `local.properties` has `GEMINI_API_KEY=…` and rebuild; an invalid key makes the agent fall back. |
| Port 3001 in use | `./gradlew :server:run --args="3002"` and update `serverUrl` in `TaskAgentViewModel`. |
| Gradle can't find SDK versions | These pin the latest verified releases (MCP `0.8.3`, Ktor `3.1.3`). Adjust in `gradle/libs.versions.toml` if your environment differs. |

---

## Versions verified at build time

- MCP Kotlin SDK: `io.modelcontextprotocol:kotlin-sdk:0.12.0`
  (Streamable HTTP transport via `mcpStreamableHttp`; `ToolSchema`-based tool
  registration). Note: the `mcpStreamableHttp` server helper was added after
  `0.8.3`, so use `0.12.0`+.
- Ktor: `3.1.3` (CIO server engine, OkHttp client engine).
- Kotlin `2.2.10`, AGP `9.1.1`, Compose BOM `2026.02.01`.

> SDKs in this space move fast. The MCP client/server APIs were written against the
> official SDK README, and the Gemini call is isolated in `GeminiBrain.kt`. If a
> signature drifts in a newer release, those are the two files to adjust.
