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
