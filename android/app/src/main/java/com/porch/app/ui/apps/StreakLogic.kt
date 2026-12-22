package com.porch.app.ui.apps

import com.porch.app.data.MiniStreak
import com.porch.app.data.StreakLog
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * The counting behind the Streaks app, kept apart from the screens so it can be tested.
 * A streak's clean time runs from when it started, or from the last relapse after that.
 */
object StreakMath {
    /** Days at which a milestone is celebrated (then every year after 365). */
    val milestones = listOf(1, 3, 7, 14, 30, 60, 90, 180, 365)

    fun instant(s: String?): Instant? = s?.let {
        runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() ?: runCatching { Instant.parse(it) }.getOrNull()
    }

    /** This streak's relapses, oldest first (deleted ones left out). */
    fun relapses(streak: MiniStreak, logs: List<StreakLog>): List<Instant> =
        logs.filter { it.streakId == streak.id && it.kind == "relapse" && !it.deleted }.mapNotNull { instant(it.happenedAt) }.sorted()

    fun started(streak: MiniStreak): Instant = instant(streak.startedAt) ?: Instant.now()

    /** When the current clean time began: the start, or the last relapse after it. */
    fun currentStart(streak: MiniStreak, logs: List<StreakLog>): Instant {
        val start = started(streak)
        return relapses(streak, logs).lastOrNull { it > start } ?: start
    }

    fun current(streak: MiniStreak, logs: List<StreakLog>, now: Instant = Instant.now()): Duration =
        Duration.between(currentStart(streak, logs), now).coerceAtLeast(Duration.ZERO)

    /** One try: from the start or a relapse to the next relapse (or now, for the one going on). */
    data class Attempt(val from: Instant, val to: Instant, val ongoing: Boolean) {
        val length: Duration get() = Duration.between(from, to).coerceAtLeast(Duration.ZERO)
    }

    /** Every try, newest first. */
    fun attempts(streak: MiniStreak, logs: List<StreakLog>, now: Instant = Instant.now()): List<Attempt> {
        val start = started(streak)
        val marks = listOf(start) + relapses(streak, logs).filter { it > start }
        return marks.mapIndexed { i, from ->
            val next = marks.getOrNull(i + 1)
            Attempt(from, next ?: now.coerceAtLeast(from), next == null)
        }.reversed()
    }

    fun longest(streak: MiniStreak, logs: List<StreakLog>, now: Instant = Instant.now()): Duration =
        attempts(streak, logs, now).maxOfOrNull { it.length } ?: Duration.ZERO

    /** Relapses since the streak started. */
    fun relapseCount(streak: MiniStreak, logs: List<StreakLog>): Int = relapses(streak, logs).count { it > started(streak) }

    /** What a day was like in the calendar. */
    enum class Day { Clean, Relapse, Before, Future }

    fun day(streak: MiniStreak, logs: List<StreakLog>, date: LocalDate, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): Day {
        val startDay = started(streak).atZone(zone).toLocalDate()
        return when {
            date > today -> Day.Future
            date < startDay -> Day.Before
            relapses(streak, logs).any { it.atZone(zone).toLocalDate() == date } -> Day.Relapse
            else -> Day.Clean
        }
    }

    /** Days without a relapse from the start to today. */
    fun cleanDays(streak: MiniStreak, logs: List<StreakLog>, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): Int {
        val startDay = started(streak).atZone(zone).toLocalDate()
        if (startDay > today) return 0
        val all = java.time.temporal.ChronoUnit.DAYS.between(startDay, today).toInt() + 1
        val bad = relapses(streak, logs).map { it.atZone(zone).toLocalDate() }.filter { it in startDay..today }.toSet().size
        return all - bad
    }

    /** The next milestone in days after [days] (every year after 365). */
    fun nextMilestone(days: Long): Int = milestones.firstOrNull { it > days } ?: (((days / 365) + 1) * 365).toInt()

    /** The milestone just before the next one (0 at the very start). */
    fun previousMilestone(days: Long): Int = (listOf(0) + milestones).lastOrNull { it <= days }?.let { m ->
        if (days >= 365) ((days / 365) * 365).toInt() else m
    } ?: 0

    /** Milestones reached in the current try. */
    fun reached(days: Long): List<Int> = milestones.filter { it <= days } + (2..(days / 365).toInt()).map { it * 365 }

    /** "12 days", "1 day", "5 hours", "20 minutes" */
    fun short(d: Duration): String {
        val days = d.toDays()
        return when {
            days >= 1 -> plural(days, "day")
            d.toHours() >= 1 -> plural(d.toHours(), "hour")
            else -> plural(d.toMinutes().coerceAtLeast(0), "minute")
        }
    }

    /** "1 year 2 months", "3 weeks 2 days", "12 days 4 hours"... for the longest streak and past tries. */
    fun long(d: Duration): String {
        val days = d.toDays()
        val hours = d.toHours() % 24
        return when {
            days >= 365 -> plural(days / 365, "year") + ((days % 365) / 30).let { if (it > 0) " " + plural(it, "month") else "" }
            days >= 60 -> plural(days / 30, "month") + (days % 30).let { if (it > 0) " " + plural(it, "day") else "" }
            days >= 1 -> plural(days, "day") + if (hours > 0) " " + plural(hours, "hour") else ""
            d.toHours() >= 1 -> plural(d.toHours(), "hour") + (d.toMinutes() % 60).let { if (it > 0) " $it min" else "" }
            else -> plural(d.toMinutes().coerceAtLeast(0), "minute")
        }
    }

    fun plural(n: Long, word: String) = "$n $word" + if (n == 1L) "" else "s"

    /** Kind words for a milestone. */
    fun cheer(days: Int): String = when (days) {
        1 -> "The first day is the hardest. You did it."
        3 -> "Three days. Your body is already starting to thank you."
        7 -> "A whole week! That takes real strength."
        14 -> "Two weeks. New habits are taking root."
        30 -> "One month. Look how far you've come."
        60 -> "Two months. You're proving it to yourself every day."
        90 -> "Ninety days. This is a new you."
        180 -> "Half a year. Truly something to be proud of."
        365 -> "A full year. Amazing."
        else -> "${days / 365} years. You are an inspiration."
    }

    /** What to say after a relapse: never shaming. */
    fun afterRelapse(previous: Duration): String =
        if (previous.toDays() >= 1) "Starting again counts. You were clean for ${long(previous)}, and that progress is still yours."
        else "Starting again counts. Be kind to yourself; every try teaches something."

    /** Did this streak get a check-in on [date]? */
    fun checkedIn(streak: MiniStreak, logs: List<StreakLog>, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        logs.any { it.streakId == streak.id && it.kind == "checkin" && !it.deleted && instant(it.happenedAt)?.atZone(zone)?.toLocalDate() == date }

    /** Check-ins in a row up to today (or up to yesterday, if today's isn't done yet). */
    fun checkInRun(streak: MiniStreak, logs: List<StreakLog>, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): Int {
        val days = logs.filter { it.streakId == streak.id && it.kind == "checkin" && !it.deleted }
            .mapNotNull { instant(it.happenedAt)?.atZone(zone)?.toLocalDate() }.toSet()
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) { n++; d = d.minusDays(1) }
        return n
    }

    /** Money not spent during the current clean time. */
    fun saved(streak: MiniStreak, logs: List<StreakLog>, now: Instant = Instant.now()): Double? =
        streak.dailyCost?.let { it * current(streak, logs, now).toMinutes() / (24.0 * 60) }
}
