package com.aimobilecoders.smarttaskagent.server

import kotlinx.serialization.Serializable

/**
 * A single task. This is the unit of state the MCP server owns.
 *
 * - [dueDate] is what we show humans (whatever the user typed, e.g. "tomorrow").
 * - [dueDateIso] is the normalized `yyyy-MM-dd` form (when we could parse one),
 *   used by the `today` / `this_week` filters. It may be null for tasks with no
 *   due date or an unparseable one.
 */
@Serializable
data class Task(
    val id: String,
    val title: String,
    val dueDate: String? = null,
    val dueDateIso: String? = null,
    val isComplete: Boolean = false,
    val createdAt: String
)

/** The filters accepted by the `list_tasks` tool. */
enum class TaskFilter(val wire: String) {
    ALL("all"),
    PENDING("pending"),
    COMPLETED("completed"),
    TODAY("today"),
    THIS_WEEK("this_week");

    companion object {
        fun fromWire(value: String?): TaskFilter =
            entries.firstOrNull { it.wire.equals(value?.trim(), ignoreCase = true) } ?: ALL
    }
}
