package com.porch.app.ui.apps

import com.porch.app.data.MiniApps
import com.porch.app.data.MiniEvent
import com.porch.app.data.MiniTask
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

// What Tasks and Calendar work out without drawing anything. The website does the same (src/lib/apps/planner.js).

/** A task made from a note: its title or first line, its list as steps (what is ticked stays ticked), the rest as details. Null when the note is empty. */
internal fun taskFrom(n: com.porch.app.data.MiniNote, id: String): MiniTask? {
    val lines = n.body.trim().lines(); val steps = n.checklist?.filter { it.t.isNotBlank() }?.takeIf { it.isNotEmpty() }
    val named = n.title.isNotBlank()
    val title = (if (named) n.title else if (n.checklist != null) steps?.first()?.t.orEmpty() else lines.first()).trim().take(300)
    if (title.isEmpty()) return null
    return MiniTask(id, n.profileId, title, notes = if (n.checklist != null) "" else (if (named) n.body.trim() else lines.drop(1).joinToString("\n").trim()).take(2000), steps = if (named) steps?.take(50) else steps?.drop(1)?.take(50)?.takeIf { it.isNotEmpty() })
}

/** Working days in Bangladesh: Sunday to Thursday. */
internal fun workday(d: LocalDate) = d.dayOfWeek != DayOfWeek.FRIDAY && d.dayOfWeek != DayOfWeek.SATURDAY

internal val repeatNames = listOf("none" to "Never", "daily" to "Daily", "weekdays" to "Sun–Thu", "weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly")
internal fun everyLabel(repeat: String) = when (repeat) {
    "daily" -> "every day"; "weekdays" -> "Sunday to Thursday"; "weekly" -> "every week"; "monthly" -> "every month"; "yearly" -> "every year"; else -> null
}

/** Does a (maybe repeating) event happen on this day? */
fun MiniEvent.on(d: LocalDate): Boolean {
    val start = parseDate(startsOn) ?: return false
    if (d.isBefore(start)) return false
    val end = parseDate(endsOn) ?: start
    if (!d.isAfter(end)) return true
    return when (repeat) {
        "daily" -> true
        "weekdays" -> workday(d)
        "weekly" -> d.dayOfWeek == start.dayOfWeek
        "monthly" -> d.dayOfMonth == start.dayOfMonth
        "yearly" -> d.dayOfMonth == start.dayOfMonth && d.month == start.month
        else -> false
    }
}

/** The next day of a repeating task: the first one after both its date and today, so a late one doesn't come back late. */
internal fun nextDue(due: LocalDate, repeat: String, today: LocalDate): LocalDate? {
    val after = maxOf(due, today)
    fun step(n: Long) = when (repeat) {
        "daily", "weekdays" -> due.plusDays(n); "weekly" -> due.plusWeeks(n); "monthly" -> due.plusMonths(n); "yearly" -> due.plusYears(n); else -> null
    }
    var n = when (repeat) {   // start near the answer, for a task that is years late
        "daily", "weekdays" -> java.time.temporal.ChronoUnit.DAYS.between(due, after)
        "weekly" -> java.time.temporal.ChronoUnit.WEEKS.between(due, after)
        "monthly" -> java.time.temporal.ChronoUnit.MONTHS.between(due, after)
        "yearly" -> java.time.temporal.ChronoUnit.YEARS.between(due, after)
        else -> return null
    }.coerceAtLeast(0) + if (after == due) 1 else 0
    while (true) {
        val d = step(n++) ?: return null
        if (d.isAfter(after) && (repeat != "weekdays" || workday(d))) return d
    }
}

/** What ticking a task changes: the task itself and, when it repeats, the next one (the ticked one stops repeating). */
internal fun ticked(task: MiniTask, today: LocalDate, now: Instant, newId: () -> String): List<MiniTask> {
    if (task.done) return listOf(task.copy(done = false, doneAt = null))
    val done = task.copy(done = true, doneAt = now.toString(), repeat = "none")
    val next = nextDue(parseDate(task.dueOn) ?: today, task.repeat, today) ?: return listOf(done)
    return listOf(done, task.copy(id = newId(), dueOn = next.toString(), steps = task.steps?.map { it.copy(d = false) }, createdAt = null, updatedAt = null))
}

/** Ticks or unticks a task; gives back how to undo it. */
internal fun tick(task: MiniTask): () -> Unit {
    val rows = ticked(task, LocalDate.now(), Instant.now(), MiniApps::newId)
    MiniApps.tasks.putAll(rows)
    return { MiniApps.tasks.putAll(listOf(task) + rows.drop(1).map { it.copy(deleted = true) }) }
}

/** What was typed in "Add a task", understood: "Pay rent tomorrow 5pm !!" is a title, a day, a time and high priority. */
internal data class Quick(val title: String, val due: LocalDate? = null, val time: LocalTime? = null, val priority: Int = 0, val repeat: String = "none") {
    val plain get() = due == null && time == null && priority == 0 && repeat == "none"
}

private val dayNames = mapOf("sunday" to 7, "sun" to 7, "monday" to 1, "mon" to 1, "tuesday" to 2, "tue" to 2, "wednesday" to 3, "wed" to 3,
    "thursday" to 4, "thu" to 4, "friday" to 5, "fri" to 5, "saturday" to 6, "sat" to 6)
private const val DAYS = "sunday|monday|tuesday|wednesday|thursday|friday|saturday"
private val everyDay = Regex("\\bevery ?day\\b|\\bdaily\\b", RegexOption.IGNORE_CASE)
private val everyOther = Regex("\\bevery (week|month|year|workday|weekday|$DAYS)\\b", RegexOption.IGNORE_CASE)
private val dayWord = Regex("\\b(today|tonight|tomorrow|(?:on |next )(?:$DAYS|sun|mon|tue|wed|thu|fri|sat)|$DAYS)\\b", RegexOption.IGNORE_CASE)
private val clockWord = Regex("\\b(?:at )?(1[0-2]|0?[1-9])(?:[:.]([0-5]\\d))? ?(am|pm)\\b|\\b(?:at )?([01]?\\d|2[0-3]):([0-5]\\d)\\b", RegexOption.IGNORE_CASE)
private val bangs = Regex("(?:^|\\s)(!{1,2})(?=\\s|$)")

internal fun parseQuick(text: String, today: LocalDate, now: LocalTime = LocalTime.MIN): Quick {
    var left = text
    var due: LocalDate? = null; var time: LocalTime? = null; var priority = 0; var repeat = "none"
    fun comingDay(name: String) = DayOfWeek.of(dayNames.getValue(name)).let { w -> (0L..6L).map { today.plusDays(it) }.first { it.dayOfWeek == w } }
    fun take(r: Regex, use: (MatchResult) -> Unit) { r.find(left)?.let { use(it); left = left.removeRange(it.range) } }
    take(bangs) { priority = it.groupValues[1].length }
    take(everyDay) { repeat = "daily" }
    if (repeat == "none") take(everyOther) {
        when (val w = it.groupValues[1].lowercase()) {
            "week" -> repeat = "weekly"; "month" -> repeat = "monthly"; "year" -> repeat = "yearly"; "workday", "weekday" -> repeat = "weekdays"
            else -> { repeat = "weekly"; due = comingDay(w) }
        }
    }
    take(clockWord) {
        val g = it.groupValues
        time = if (g[1].isNotEmpty()) LocalTime.of(g[1].toInt() % 12 + (if (g[3].equals("pm", true)) 12 else 0), g[2].ifEmpty { "0" }.toInt())
        else LocalTime.of(g[4].toInt(), g[5].toInt())
    }
    if (due == null) take(dayWord) {
        val w = it.groupValues[1].lowercase()
        due = when (w) {
            "today", "tonight" -> today
            "tomorrow" -> today.plusDays(1)
            else -> { val d = comingDay(w.substringAfterLast(' ')); if (w.startsWith("next ") && d == today) d.plusDays(7) else d }
        }
        if (w == "tonight" && time == null) time = LocalTime.of(20, 0)
    }
    if (due == null && (time != null || repeat != "none")) {
        due = if (time != null && time!!.isBefore(now)) today.plusDays(1) else today
        if (repeat == "weekdays") while (!workday(due!!)) due = due!!.plusDays(1)
    }
    val title = left.replace(Regex("\\s+"), " ").trim()
    // only a date and nothing to do ("Tomorrow"): then that is the task's name
    return if (title.isEmpty()) Quick(text.trim()) else Quick(title, due, time, priority, repeat)
}

/** The same few days every year in Bangladesh. Days that follow the moon move, and are not guessed here. */
internal fun holiday(d: LocalDate): String? = when (d.monthValue * 100 + d.dayOfMonth) {
    221 -> "International Mother Language Day"; 326 -> "Independence Day"; 414 -> "Pohela Boishakh"; 501 -> "May Day"; 1216 -> "Victory Day"; 1225 -> "Christmas Day"; else -> null
}

/** Event colours by the name kept in the database ('' is red, as events always were). */
internal val eventColors = listOf("" to 0xFFE5484D, "orange" to 0xFFF2711C, "yellow" to 0xFFD9A300, "green" to 0xFF1FA35B, "teal" to 0xFF0E8C8C, "purple" to 0xFF8E4EC6, "gray" to 0xFF8B8D98)
internal fun eventColor(name: String) = androidx.compose.ui.graphics.Color(eventColors.firstOrNull { it.first == name }?.second ?: 0xFFE5484D)
