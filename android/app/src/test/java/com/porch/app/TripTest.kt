package com.porch.app

import com.porch.app.ui.apps.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** When the trip alarm rings, and finding places without internet. */
class TripTest {
    private val min = 60_000L
    // a stop, and places so many km north of it
    private val lat = 24.0; private val lng = 90.0
    private fun km(n: Double) = lat + n / 111.195
    private class Ride(radius: Int, val lat: Double, val lng: Double) { val w = TripWatch(lat, lng, radius, 0); var t = 0L }
    private fun Ride.at(km: Double, minutes: Double, accuracy: Float = 15f): TripRing? { t = (minutes * 60_000).toLong(); return w.found(km(km), lng, accuracy, t) }

    @Test fun ringsInsideTheCircleAndNotBefore() {
        val r = Ride(2_000, lat, lng)
        assertNull(r.at(60.0, 0.1)); assertNull(r.at(20.0, 45.0)); assertNull(r.at(2.1, 65.0))
        assertEquals(TripRing.Near, r.at(1.9, 65.2))
    }

    @Test fun aFastTrainThroughTheCircleStillRings() {
        val r = Ride(500, lat, lng)
        r.at(40.0, 0.1); assertNull(r.at(1.2, 30.0))
        assertEquals(TripRing.Near, r.at(-1.0, 31.0))
    }

    @Test fun aShortDistanceRingsALittleSooner() {
        val r = Ride(500, lat, lng)
        r.at(20.0, 0.1); assertNull(r.at(2.0, 20.0)); assertNull(r.at(1.4, 20.6))        // a kilometre a minute
        assertEquals(TripRing.Near, r.at(0.95, 21.1))
        val slow = Ride(500, lat, lng); slow.at(20.0, 0.1); slow.at(1.0, 60.0); slow.at(0.95, 61.0); assertNull(slow.at(0.9, 62.0))
    }

    @Test fun goesOnAfterThePhoneClosedIt() {
        val r = Ride(2_000, lat, lng); r.at(60.0, 0.1); r.at(20.0, 30.0)
        val s = r.w.save(31 * min); val b = TripWatch(lat, lng, 2_000, 500 * min); b.goOn(s, 4 * min, 500 * min)
        assertEquals(20_000.0, b.metres!!, 100.0); assertNull(b.waited(503 * min)); assertEquals(TripRing.Lost, b.waited(508 * min))
        // found again inside the circle: that is the stop, not where the trip began
        assertEquals(TripRing.Near, b.found(km(1.0), lng, 15f, 501 * min)); assertFalse(b.alreadyThere)
        val home = Ride(2_000, lat, lng); home.at(0.5, 0.1); val h = TripWatch(lat, lng, 2_000, 0); h.goOn(home.w.save(min), 0, min); assertTrue(h.alreadyThere)
    }

    @Test fun theSetTimeIsTheNextOne() {
        val now = java.time.ZonedDateTime.parse("2026-12-31T23:10:00+06:00[Asia/Dhaka]")
        assertEquals(java.time.Instant.parse("2026-12-31T23:30:00Z").toEpochMilli(), latestAt("05:30", now))
        assertEquals(java.time.Instant.parse("2026-12-31T17:40:00Z").toEpochMilli(), latestAt("23:40", now)); assertEquals(0, latestAt(null, now))
    }

    @Test fun goingPastRings() {
        val r = Ride(500, lat, lng)
        fun side(km: Double, minutes: Double) = r.w.found(km(km), lng + 0.02, 15f, (minutes * min).toLong())   // about 2 km beside it
        side(30.0, 0.1); assertNull(side(1.0, 20.0)); assertNull(side(-1.0, 22.0))
        assertEquals(TripRing.Passed, side(-6.0, 28.0))
        // setting off the wrong way first is not "past it"
        val s = Ride(500, lat, lng); s.at(3.0, 0.1); assertNull(s.at(7.0, 5.0))
    }

    @Test fun startingInsideWaitsUntilYouComeBack() {
        val r = Ride(2_000, lat, lng)
        assertNull(r.at(0.5, 0.1)); assertTrue(r.w.alreadyThere); assertNull(r.w.waited(60 * min))
        assertNull(r.at(3.0, 70.0)); assertFalse(r.w.alreadyThere); assertNull(r.at(9.0, 80.0))
        assertEquals(TripRing.Near, r.at(1.0, 95.0))
        // but found only after a long time, and inside: that was the trip
        assertEquals(TripRing.Near, Ride(2_000, lat, lng).at(0.5, 40.0))
    }

    @Test fun losingTheLocationRingsInTime() {
        val never = Ride(2_000, lat, lng)
        assertNull(never.w.waited(9 * min)); assertEquals(TripRing.Lost, never.w.waited(11 * min))
        val r = Ride(2_000, lat, lng); r.at(17.0, 0.0)     // 15 km left: 10 minutes at 90 km an hour
        assertNull(r.w.waited(9 * min)); assertEquals(TripRing.Lost, r.w.waited(11 * min))
        r.w.trust(11 * min); assertNull(r.w.waited(15 * min)); assertEquals(TripRing.Lost, r.w.waited(22 * min))
        val far = Ride(2_000, lat, lng); far.at(300.0, 0.0); assertEquals(TripRing.Lost, far.w.waited(46 * min))
    }

    @Test fun roughPlacesCountOnlyWithoutGps() {
        val r = Ride(1_000, lat, lng)
        r.at(20.0, 0.1); assertNull(r.at(0.5, 0.5, 1_500f)); assertEquals(20_000.0, r.w.metres!!, 100.0)
        assertNull(r.at(0.5, 5.0, 9_000f))                               // says nothing: could be anywhere around
        assertEquals(TripRing.Near, r.at(0.5, 5.0, 1_500f))
    }

    @Test fun looksOftenOnlyNearTheStop() {
        val r = Ride(2_000, lat, lng)
        r.at(100.0, 0.0); assertEquals(60_000L, r.w.nextLook()); r.at(5.0, 60.0); assertTrue(r.w.nextLook() in 30_000L..36_000L)
        r.at(2.1, 65.0); assertEquals(3_000L, r.w.nextLook())
    }

    @Test fun howLongIsLeft() {
        val r = Ride(2_000, lat, lng)
        r.at(60.0, 0.0); assertNull(r.w.minutes)
        for (m in 1..30) r.at(60.0 - m, m.toDouble())                    // a kilometre a minute
        assertEquals(30, r.w.minutes); assertEquals(60_000.0, r.w.longest, 50.0)
        for (m in 31..50) r.at(30.0, m.toDouble())                       // a long stop for tea
        assertNull(r.w.minutes)
    }

    @Test fun namesForAPin() {
        val all = readPlaces(File("src/main/assets/places_bd.tsv").readText())
        assertEquals("Sayedabad bus terminal", placeAt(all, 23.7155, 90.4277).name)
        assertTrue(placeAt(all, 22.4, 90.05).name.startsWith("Near "))
        assertEquals("Pinned place", placeAt(all, 19.0, 88.5).name); assertEquals("Pinned place", placeAt(emptyList(), 23.0, 90.0).name)
        listOf("gabtoli", "মহাখালী", "saidabad").forEach { assertEquals(it, 'b', searchPlaces(all, it).first().kind) }
    }

    @Test fun words() {
        assertEquals(listOf("500 m", "1 km", "2 km", "5 km", "10 km"), TripRadii.map { kmText(it.toDouble()) })
        assertEquals(listOf("850 m", "2.4 km", "214 km"), listOf(849.0, 2_420.0, 213_900.0).map(::kmText))
        assertEquals("under 1 min", minutesText(500)); assertEquals("6 min", minutesText(5_000))
        assertEquals(listOf("about 1 min", "about 8 min", "about 40 min", "about 1 h", "about 2 h 15 min"), listOf(0, 8, 41, 61, 133).map(::leftText))
        assertEquals(23.8103 to 90.4125, placeInText("https://www.google.com/maps/@23.8103,90.4125,15z")); assertNull(placeInText("Dhaka 1207, 12"))
        assertEquals(24.8949, mapLat(mapY(24.8949)), 1e-9); assertEquals(91.8687, mapLng(mapX(91.8687)), 1e-9)
    }

    @Test fun theListInsideTheApp() {
        val all = readPlaces(File("src/main/assets/places_bd.tsv").readText())
        assertTrue(all.size > 1_000); assertTrue(all.all { it.lat in 20.3..26.8 && it.lng in 87.9..92.8 })
        assertEquals(64, all.count { it.kind == 'c' })
        // towns are where the prayer times have them too
        PrayerTimes.cities.filter { it.zone == "Asia/Dhaka" }.forEach { c -> val p = all.first { it.kind == 'c' && it.name == c.name }
            assertTrue("${c.name} is ${metresBetween(c.lat, c.lng, p.lat, p.lng)} m off", metresBetween(c.lat, c.lng, p.lat, p.lng) < 13_000) }
        fun top(q: String) = searchPlaces(all, q).firstOrNull()?.name
        mapOf("dhaka" to "Dhaka", "Chittagong" to "Chattogram", "comilla" to "Cumilla", "সিলেট" to "Sylhet", "cox" to "Cox's Bazar", "jessore" to "Jashore", "sreemangal" to "Sreemangal").forEach { (q, name) -> assertEquals(name, top(q)) }
        assertTrue(searchPlaces(all, "sylhet station").any { it.kind == 'r' }); assertTrue(searchPlaces(all, "  ").isEmpty())
        assertTrue(abs(mapSpan(40_075_017.0, 0.0) - 1) < 1e-9)
    }
}
