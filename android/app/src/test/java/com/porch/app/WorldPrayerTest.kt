package com.porch.app

import com.porch.app.ui.apps.PrayerTimes
import com.porch.app.ui.apps.WorldCities
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Prayer times everywhere. The website has the same examples (tests/prayer.test.mjs). */
class WorldPrayerTest {
    private val all = File("src/main/assets/cities.tsv").useLines { WorldCities.parse(it) }
    private fun city(country: String, name: String) = all.first { it.code == country }.places.first { it.city.name == name }.city

    // From api.aladhan.com, which follows each country's published convention (earlier Asr), 25 December 2026 and 21 June 2026.
    @Test fun asTheCountriesPublish() = listOf(
        Triple("MA", "2026-12-25", "34.0209 -6.8416 05:56 07:31 12:32 15:06 17:29 18:49"), Triple("MA", "2026-06-21", "34.0209 -6.8416 04:25 06:16 13:34 17:14 20:47 22:20"),
        Triple("DZ", "2026-12-25", "36.7538 3.0588 06:25 07:58 12:48 15:19 17:37 19:05"), Triple("DZ", "2026-06-21", "36.7538 3.0588 03:37 05:29 12:50 16:41 20:10 21:54"),
        Triple("TN", "2026-12-25", "36.8065 10.1815 05:57 07:30 12:19 14:51 17:09 18:42"), Triple("TR", "2026-06-21", "41.0082 28.9784 03:24 05:25 13:11 17:11 20:47 22:38"),
        Triple("AE", "2026-12-25", "25.2048 55.2708 05:39 07:02 12:22 15:16 17:39 18:59"), Triple("JO", "2026-06-21", "31.95 35.93 03:51 05:31 12:38 16:18 19:50 21:26"),
        Triple("MY", "2026-12-25", "3.139 101.687 05:51 07:15 13:13 16:37 19:11 20:26"),
    ).forEach { (land, day, line) ->
        val f = line.split(' ')
        val zone = ZoneId.of(all.first { it.code == land }.places[0].city.zone)
        val got = PrayerTimes.forDay(LocalDate.parse(day), f[0].toDouble(), f[1].toDouble(), zone, shafi = true, method = PrayerTimes.methodOf(land))
        got.forEachIndexed { i, t ->
            val (h, m) = f[i + 2].split(':').map(String::toInt)
            assertTrue("$land $day ${PrayerTimes.names[i]}: $t, published ${f[i + 2]}", abs(t.hour * 60 + t.minute - h * 60 - m) <= 2)
        }
    }

    @Test fun everyCityHasTimesInOrder() {
        val days = listOf("2026-06-21", "2026-12-21", "2027-02-20").map(LocalDate::parse)
        all.forEach { c -> val m = PrayerTimes.methodOf(c.code); c.places.take(40).forEach { p -> days.forEach { d ->
            val t = PrayerTimes.moments(d, p.city.lat, p.city.lng, ZoneId.of(p.city.zone), !PrayerTimes.hanafi(c.code), m)
            assertTrue("${p.city} $d $t", t.zipWithNext().all { (a, b) -> a < b } && t[5] < t[0].plusDays(1))
            assertEquals("${p.city} $d", d, t[2].toLocalDate())
        } } }
    }
    @Test fun makkahInRamadan() {
        val m = PrayerTimes.methodOf("SA"); val c = city("SA", "Makkah")
        fun gap(d: String) = PrayerTimes.moments(LocalDate.parse(d), c.lat, c.lng, ZoneId.of(c.zone), true, m).let { java.time.Duration.between(it[4], it[5]).toMinutes() }
        assertEquals(90, gap("2026-12-25")); assertEquals(120, gap("2027-02-20"))
    }
    @Test fun findsCities() {
        fun first(q: String) = WorldCities.search(all, q).first().let { "${it.city.name}, ${it.country}" }
        assertEquals("Casablanca, Morocco", first("casa")); assertEquals("Algiers, Algeria", first("Alger")); assertEquals("Algiers, Algeria", first("algiers"))
        assertEquals("Casablanca, Morocco", first("maroc")); assertEquals("Casablanca, Morocco", first("الدار البيضاء"))
        assertEquals("Paris, France", first("paris")); assertEquals("London, United Kingdom", first("london")); assertEquals("Dhaka, Bangladesh", first("dhaka"))
        assertTrue(WorldCities.search(all, "morocco").all { it.country == "Morocco" })
        assertTrue(WorldCities.search(all, "zzqq").isEmpty()); assertTrue(all.size > 240)
    }
    @Test fun startsWithTheCityOfThePhonesClock() {
        assertEquals("Casablanca", WorldCities.biggestIn(all, "Africa/Casablanca")?.name); assertEquals("Algiers", WorldCities.biggestIn(all, "Africa/Algiers")?.name)
        assertEquals("Dhaka", WorldCities.biggestIn(all, "Asia/Dhaka")?.name); assertEquals("Paris", WorldCities.biggestIn(all, "Europe/Paris")?.name)
        val c = city("MA", "Rabat"); assertEquals(c, PrayerTimes.read(PrayerTimes.write(c)))
    }
    @Test fun yourOwnMinutes() {
        val c = city("MA", "Rabat"); val m = PrayerTimes.methodOf("SA"); val day = LocalDate.parse("2026-12-25"); val zone = ZoneId.of(c.zone)
        val plain = PrayerTimes.moments(day, c.lat, c.lng, zone, true, m)
        val mine = PrayerTimes.moments(day, c.lat, c.lng, zone, true, m.copy(mine = PrayerTimes.readMine("-2,0,0,5,3,0")))
        assertEquals(listOf(-2L, 0L, 0L, 5L, 3L, 0L), plain.zip(mine).map { (a, b) -> java.time.Duration.between(a, b).toMinutes() })   // Isha stays, also where it follows Maghrib
        assertEquals(listOf(30, 0, 0, 0, 0, -30), PrayerTimes.readMine("99,0,x,0,0,-99")); assertEquals(PrayerTimes.NONE, PrayerTimes.readMine("1,2"))
    }
}
