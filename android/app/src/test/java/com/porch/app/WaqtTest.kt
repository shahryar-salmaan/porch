package com.porch.app

import com.porch.app.ui.apps.PrayerTimes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class WaqtTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val lat = 23.8103; private val lng = 90.4125
    private val day = LocalDate.of(2026, 12, 22)

    @Test fun eachWaqtEndsWhereTheNextBegins() {
        val t = PrayerTimes.forDay(day, lat, lng, zone)
        val w = PrayerTimes.waqts(day, lat, lng, zone)
        assertEquals(listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"), w.map { it.name })
        assertEquals(t[1], w[0].end.toLocalTime())                         // Fajr ends at sunrise
        assertEquals(w[2].start, w[1].end)                                   // Dhuhr ends when Asr starts
        assertEquals(t[4], w[2].end.toLocalTime())                         // Asr ends at sunset
        assertEquals(day.plusDays(1), w[4].end.toLocalDate())              // Isha ends at the next Fajr
        assertEquals(PrayerTimes.forDay(day.plusDays(1), lat, lng, zone)[0], w[4].end.toLocalTime())
    }

    @Test fun theWaqtYouAreIn() {
        val w = PrayerTimes.waqts(day, lat, lng, zone)
        assertEquals("Asr", PrayerTimes.current(w[2].start.plusMinutes(5), lat, lng, zone)?.name)
        assertEquals("Isha", PrayerTimes.current(LocalDateTime.of(2026, 12, 23, 1, 0), lat, lng, zone)?.name)   // after midnight, still Isha
        assertNull(PrayerTimes.current(w[0].end.plusMinutes(30), lat, lng, zone))                              // after sunrise, before Dhuhr
    }
}
