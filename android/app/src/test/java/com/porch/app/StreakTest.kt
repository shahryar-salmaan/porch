package com.porch.app

import com.porch.app.data.MiniStreak
import com.porch.app.data.StreakLog
import com.porch.app.ui.apps.StreakMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class StreakTest {
    private val zone = ZoneOffset.UTC
    private val start = Instant.parse("2026-12-01T10:00:00Z")
    private val now = Instant.parse("2026-12-22T10:00:00Z")
    private val s = MiniStreak("s1", "p", "Smoking", startedAt = "2026-12-01T10:00:00+00:00", dailyCost = 100.0)
    private fun log(kind: String, at: String, id: String = at, deleted: Boolean = false) =
        StreakLog(id, "p", "s1", kind, at, deleted = deleted)

    @Test fun noRelapseCountsFromTheStart() {
        assertEquals(21, StreakMath.current(s, emptyList(), now).toDays())
        assertEquals(0, StreakMath.relapseCount(s, emptyList()))
        assertEquals(2100.0, StreakMath.saved(s, emptyList(), now)!!, 0.01)
    }

    @Test fun aRelapseRestartsTheCountButKeepsTheLongest() {
        val logs = listOf(log("relapse", "2026-12-15T10:00:00Z"), log("checkin", "2026-12-20T09:00:00Z"))
        assertEquals(7, StreakMath.current(s, logs, now).toDays())
        assertEquals(14, StreakMath.longest(s, logs, now).toDays())
        assertEquals(1, StreakMath.relapseCount(s, logs))
        val tries = StreakMath.attempts(s, logs, now)
        assertEquals(2, tries.size)
        assertTrue(tries.first().ongoing)
        assertEquals(Duration.ofDays(14), tries.last().length)
    }

    @Test fun deletedRelapsesAndOnesBeforeTheStartDontCount() {
        val logs = listOf(log("relapse", "2026-12-15T10:00:00Z", deleted = true), log("relapse", "2026-11-20T10:00:00Z"))
        assertEquals(21, StreakMath.current(s, logs, now).toDays())
        assertEquals(0, StreakMath.relapseCount(s, logs))
    }

    @Test fun calendarDays() {
        val logs = listOf(log("relapse", "2026-12-15T10:00:00Z"))
        val today = LocalDate.of(2026, 12, 22)
        assertEquals(StreakMath.Day.Relapse, StreakMath.day(s, logs, LocalDate.of(2026, 12, 15), zone, today))
        assertEquals(StreakMath.Day.Clean, StreakMath.day(s, logs, LocalDate.of(2026, 12, 16), zone, today))
        assertEquals(StreakMath.Day.Before, StreakMath.day(s, logs, LocalDate.of(2026, 11, 30), zone, today))
        assertEquals(StreakMath.Day.Future, StreakMath.day(s, logs, LocalDate.of(2026, 12, 23), zone, today))
        assertEquals(21, StreakMath.cleanDays(s, logs, zone, today))   // 22 days, one with a relapse
    }

    @Test fun milestones() {
        assertEquals(1, StreakMath.nextMilestone(0))
        assertEquals(14, StreakMath.nextMilestone(7))
        assertEquals(7, StreakMath.previousMilestone(10))
        assertEquals(730, StreakMath.nextMilestone(400))
        assertEquals(365, StreakMath.previousMilestone(400))
        assertEquals(listOf(1, 3, 7), StreakMath.reached(10))
        assertTrue(730 in StreakMath.reached(800))
    }

    @Test fun checkIns() {
        val today = LocalDate.of(2026, 12, 22)
        val logs = listOf(log("checkin", "2026-12-21T09:00:00Z"), log("checkin", "2026-12-20T09:00:00Z"), log("checkin", "2026-12-18T09:00:00Z"))
        assertFalse(StreakMath.checkedIn(s, logs, today, zone))
        assertEquals(2, StreakMath.checkInRun(s, logs, zone, today))
        assertEquals(3, StreakMath.checkInRun(s, logs + log("checkin", "2026-12-22T08:00:00Z"), zone, today))
    }

    @Test fun words() {
        assertEquals("1 day", StreakMath.short(Duration.ofHours(30)))
        assertEquals("1 day 6 hours", StreakMath.long(Duration.ofHours(30)))
        assertEquals("2 months 5 days", StreakMath.long(Duration.ofDays(65)))
        assertTrue(StreakMath.afterRelapse(Duration.ofDays(3)).startsWith("Starting again counts"))
    }

    @Test fun remindersNeverNameTheHabit() {
        val st = s.copy(reminderTime = "21:00:00")
        val items = com.porch.app.notify.Reminders.upcoming(emptyList(), emptyList(), emptyList(), now, zone, listOf(st), emptyList())
        assertTrue(items.isNotEmpty())
        assertTrue(items.none { "Smoking" in it.title || "Smoking" in it.text })
        // 21 days clean on the 22nd: the 30-day milestone is on 31 December at 10:00
        assertTrue(items.any { it.text.contains("milestone") && it.at == Instant.parse("2026-12-31T10:00:00Z").toEpochMilli() })
        // nor how many days: it can show on the lock screen
        assertTrue(items.none { i -> (i.title + i.text).any(Char::isDigit) })
        // checked in today: no reminder today, one tomorrow
        val done = listOf(log("checkin", "2026-12-22T09:00:00Z"))
        val later = com.porch.app.notify.Reminders.upcoming(emptyList(), emptyList(), emptyList(), now, zone, listOf(st), done)
        assertTrue(later.none { it.key == "s:s1:2026-12-22" })
        assertTrue(later.any { it.key == "s:s1:2026-12-23" })
    }
}
