package com.aimobilecoders.smarttaskagent.server

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * The in-memory source of truth for tasks.
 *
 * A demo store on purpose: a [MutableList] guarded by a lock. Swapping this for
 * SQLite later would not change any of the MCP tool code — the tools only talk
 * to this interface.
 */
class TaskStore {

    private val lock = ReentrantLock()
    private val tasks = mutableListOf<Task>()

    init {
        // Seed a few tasks so the demo has data on first launch.
        val today = LocalDate.now()
        addInternal("Call the dentist", today.plusDays(2).toString())
        addInternal("Submit expense report", today.plusDays(1).toString())
        addInternal("Buy groceries", today.toString())
    }

    fun add(title: String, dueDateRaw: String?): Task = lock.withLock {
        addInternal(title, dueDateRaw)
    }

    private fun addInternal(title: String, dueDateRaw: String?): Task {
        val iso = dueDateRaw?.let { NaturalDate.toIsoOrNull(it) }
        val task = Task(
            id = UUID.randomUUID().toString().take(8), // short id keeps the demo readable
            title = title.trim(),
            dueDate = dueDateRaw?.trim(),
            dueDateIso = iso,
            isComplete = false,
            createdAt = Instant.now().toString()
        )
        tasks.add(task)
        return task
    }

    fun list(filter: TaskFilter): List<Task> = lock.withLock {
        val today = LocalDate.now()
        val endOfWeek = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        tasks.filter { task ->
            when (filter) {
                TaskFilter.ALL -> true
                TaskFilter.PENDING -> !task.isComplete
                TaskFilter.COMPLETED -> task.isComplete
                TaskFilter.TODAY -> task.dueDateIso?.let { LocalDate.parse(it) == today } == true
                TaskFilter.THIS_WEEK -> task.dueDateIso?.let {
                    val d = LocalDate.parse(it)
                    !d.isBefore(today) && !d.isAfter(endOfWeek)
                } == true
            }
        }
    }

    fun complete(id: String): Task? = lock.withLock {
        val idx = tasks.indexOfFirst { it.id == id }
        if (idx == -1) return@withLock null
        val updated = tasks[idx].copy(isComplete = true)
        tasks[idx] = updated
        updated
    }

    fun delete(id: String): Boolean = lock.withLock {
        tasks.removeIf { it.id == id }
    }

    fun search(query: String): List<Task> = lock.withLock {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else tasks.filter { it.title.lowercase().contains(q) }
    }
}

/**
 * Tiny natural-language → ISO date helper so filters like `today` / `this_week`
 * work even when the user typed "tomorrow" instead of a date.
 */
object NaturalDate {
    private val isoFormatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun toIsoOrNull(raw: String): String? {
        val text = raw.trim().lowercase()
        val today = LocalDate.now()
        val resolved: LocalDate? = when (text) {
            "today" -> today
            "tomorrow" -> today.plusDays(1)
            "yesterday" -> today.minusDays(1)
            "next week" -> today.plusWeeks(1)
            else -> dayOfWeek(text)?.let { today.with(TemporalAdjusters.next(it)) }
                ?: runCatching { LocalDate.parse(text, isoFormatter) }.getOrNull()
        }
        return resolved?.toString()
    }

    private fun dayOfWeek(text: String): DayOfWeek? = when (text) {
        "monday" -> DayOfWeek.MONDAY
        "tuesday" -> DayOfWeek.TUESDAY
        "wednesday" -> DayOfWeek.WEDNESDAY
        "thursday" -> DayOfWeek.THURSDAY
        "friday" -> DayOfWeek.FRIDAY
        "saturday" -> DayOfWeek.SATURDAY
        "sunday" -> DayOfWeek.SUNDAY
        else -> null
    }
}
