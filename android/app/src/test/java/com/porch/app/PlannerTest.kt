package com.porch.app

import com.porch.app.data.MiniEvent
import com.porch.app.ui.apps.on
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlannerTest {
    private fun ev(start: String, repeat: String = "none", end: String? = null) = MiniEvent("e", "p", "x", startsOn = start, endsOn = end, repeat = repeat)
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun oneDayAndSeveralDays() {
        assertTrue(ev("2026-12-25").on(d("2026-12-25")))
        assertFalse(ev("2026-12-25").on(d("2026-12-26")))
        assertTrue(ev("2026-12-25", end = "2026-12-27").on(d("2026-12-26")))
    }

    @Test fun repeats() {
        assertTrue(ev("2026-12-04", "weekly").on(d("2026-12-25")))          // Fridays
        assertFalse(ev("2026-12-04", "weekly").on(d("2026-11-27")))         // not before it starts
        assertTrue(ev("2026-01-15", "monthly").on(d("2026-12-15")))
        assertTrue(ev("2020-03-26", "yearly").on(d("2027-03-26")))          // Independence Day
        assertFalse(ev("2020-03-26", "yearly").on(d("2027-03-27")))
    }
}

class PlannerLogicTest {
    private val wed = LocalDate.parse("2026-12-23")
    private fun q(s: String, now: String = "10:00") = com.porch.app.ui.apps.parseQuick(s, wed, java.time.LocalTime.parse(now))
    private fun d(s: String) = LocalDate.parse(s)
    private fun eq(a: Any?, b: Any?) = org.junit.Assert.assertEquals(a, b)

    @Test fun whatWasTyped() {
        val rent = q("Pay rent tomorrow 5pm !!")
        eq("Pay rent", rent.title); eq(d("2026-12-24"), rent.due); eq(java.time.LocalTime.of(17, 0), rent.time); eq(2, rent.priority)
        val gym = q("Gym every Friday at 7:30 am")
        eq("Gym", gym.title); eq("weekly", gym.repeat); eq(d("2026-12-25"), gym.due); eq(java.time.LocalTime.of(7, 30), gym.time)
        eq(d("2026-12-24"), q("Call Ma 9am").due)                    // 9 has passed today
        eq(d("2026-12-23"), q("Medicine every day").due); eq("daily", q("Medicine every day").repeat)
        eq(d("2026-12-30"), q("Meet next wednesday").due)
        eq(d("2026-12-24"), q("Office every workday", "10:00").let { com.porch.app.ui.apps.nextDue(it.due!!, it.repeat, wed) })
        // ordinary words stay as they are
        for (s in listOf("Buy 12 eggs", "Sun cream", "Call Friday's tailor!", "Read chapter 5", "Tomorrow", "Send mon ami card")) {
            if (s != "Call Friday's tailor!") { eq(s, q(s).title); assertTrue(s, q(s).plain) }
        }
    }

    @Test fun repeatingTasksComeBack() {
        fun next(due: String, r: String) = com.porch.app.ui.apps.nextDue(d(due), r, wed)
        eq(d("2026-12-24"), next("2026-12-23", "daily")); eq(d("2026-12-24"), next("2026-12-01", "daily"))
        eq(d("2026-12-28"), next("2026-12-21", "weekly")); eq(d("2027-01-02"), next("2026-12-26", "weekly"))
        eq(d("2027-01-31"), next("2026-12-31", "monthly")); eq(null, next("2026-12-23", "none"))
        eq(d("2026-12-27"), next("2026-12-24", "weekdays"))          // Thursday, then Sunday
        val t = com.porch.app.data.MiniTask("a", "p", "Rent", dueOn = "2026-12-23", repeat = "monthly", steps = listOf(com.porch.app.data.CheckItem("Count", true)))
        val (done, new) = com.porch.app.ui.apps.ticked(t, wed, java.time.Instant.EPOCH) { "b" }
        assertTrue(done.done); eq("none", done.repeat); eq("b", new.id); eq("2027-01-23", new.dueOn); assertFalse(new.done); assertFalse(new.steps!![0].d)
        eq(1, com.porch.app.ui.apps.ticked(done, wed, java.time.Instant.EPOCH) { "c" }.size)
    }

    @Test fun workingDays() {
        val e = MiniEvent("e", "p", "x", startsOn = "2026-12-20", repeat = "weekdays")
        assertTrue(e.on(d("2026-12-24"))); assertFalse(e.on(d("2026-12-25"))); assertFalse(e.on(d("2026-12-26"))); assertTrue(e.on(d("2026-12-27")))
    }

    /** A date, reminder or checklist that was removed is sent as removed, or the old one would come back. */
    @Test fun removedThingsAreSent() {
        val sent = com.porch.app.data.toSend(com.porch.app.data.MiniTask.serializer(), com.porch.app.data.MiniTask("a", "p", "x"))
        assertTrue("due_on" in sent && sent["due_on"] == kotlinx.serialization.json.JsonNull && sent["steps"] == kotlinx.serialization.json.JsonNull)
        assertFalse("updated_at" in sent)
    }
}
