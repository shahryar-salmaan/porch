package com.porch.app

import com.porch.app.ui.apps.PrayerTimes
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs

class PrayerTimesTest {
    private fun near(actual: LocalTime, h: Int, m: Int, slack: Int = 4) {
        val diff = abs(actual.toSecondOfDay() / 60 - (h * 60 + m))
        assertTrue("$actual is not near $h:$m", diff <= slack)
    }

    // Dhaka, 22 December 2026 (Islamic Foundation timetable for late December, rounded).
    @Test fun dhakaInDecember() {
        val t = PrayerTimes.forDay(LocalDate.of(2026, 12, 22), 23.8103, 90.4125, ZoneId.of("Asia/Dhaka"))
        near(t[0], 5, 14)   // Fajr
        near(t[1], 6, 37)   // Sunrise
        near(t[2], 11, 57)  // Dhuhr
        near(t[3], 15, 39)  // Asr (Hanafi)
        near(t[4], 17, 17)  // Maghrib
        near(t[5], 18, 38)  // Isha
    }

    @Test fun inOrder() {
        val t = PrayerTimes.forDay(LocalDate.of(2026, 6, 21), 21.3891, 39.8579, ZoneId.of("Asia/Riyadh"))
        assertTrue(t.zipWithNext().all { (a, b) -> a < b })
    }
}
