package com.porch.app

import com.porch.app.data.MiniEvent
import com.porch.app.data.MiniTask
import com.porch.app.notify.Reminders
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class RemindersTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val now = Instant.parse("2026-12-22T04:00:00Z")   // 10:00 in Dhaka

    @Test fun tasksWithATimeAndNotDone() {
        val list = Reminders.upcoming(listOf(
            MiniTask("a", "p", "Pay rent", dueOn = "2026-12-22", dueTime = "18:30:00"),
            MiniTask("b", "p", "Earlier today", dueOn = "2026-12-22", dueTime = "09:00:00"),
            MiniTask("c", "p", "No time", dueOn = "2026-12-23"),
            MiniTask("d", "p", "Done", dueOn = "2026-12-23", dueTime = "10:00", done = true),
        ), emptyList(), emptyList(), now, zone)
        assertEquals(listOf("Pay rent"), list.map { it.title })
        assertEquals(Instant.parse("2026-12-22T12:30:00Z").toEpochMilli(), list[0].at)
    }

    @Test fun eventsRemindOnTheirFirstDayAndRepeat() {
        val list = Reminders.upcoming(emptyList(), listOf(
            MiniEvent("x", "p", "Trip", startsOn = "2026-12-24", endsOn = "2026-12-26"),
            MiniEvent("y", "p", "Class", startsOn = "2026-12-01", startTime = "15:00:00", repeat = "weekly"),
        ), emptyList(), now, zone)
        assertEquals(1, list.count { it.title == "Trip" })                        // not every day of the trip
        assertEquals(Instant.parse("2026-12-24T02:00:00Z").toEpochMilli(), list.first { it.title == "Trip" }.at)   // 8 am
        assertEquals(listOf("2026-12-22", "2026-12-29", "2027-01-05"), list.filter { it.title == "Class" }.map { it.key.substringAfterLast(':') })
    }

    @Test fun eventsRemindBefore() {
        fun e(id: String, min: Int?) = MiniEvent(id, "p", id, startsOn = "2026-12-24", startTime = "15:00", remindMin = min)
        val list = Reminders.upcoming(emptyList(), listOf(e("day", 1440), e("half", 30), e("never", -1)), emptyList(), now, zone)
        assertEquals(listOf("day" to "Tomorrow", "half" to "Starts in 30 minutes"), list.map { it.title to it.text })
        assertEquals(Instant.parse("2026-12-24T08:30:00Z").toEpochMilli(), list[1].at)
    }
}
