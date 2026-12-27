package com.porch.app

import com.porch.app.data.Message
import com.porch.app.data.VideoRef
import com.porch.app.data.Videos
import com.porch.app.data.VideosCleaned
import com.porch.app.ui.components.Cut
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideosTest {
    private val video = VideoRef("a/b/c.mp4", 9, 720, 1280, "2026-12-03T00:00:00+00:00")
    private fun message(body: String, v: VideoRef? = video) = Message(id = 1, chatId = "b", senderId = "a", body = body, createdAt = "2026-12-01T00:00:00+00:00", imageUrl = "chat-media/a/b/1.jpg", video = v)

    @Test fun whatTheFingerTakes() {
        val at = { x: Float -> com.porch.app.ui.components.heldAt(x, 100f, 300f, 40f) }
        assertEquals(listOf("Start", "Start", "Line", "End", "End", "Line"), listOf(60f, 130f, 200f, 270f, 340f, 700f).map { at(it).name })
        // a very short part: its middle still moves the line, its outer sides the ends
        assertEquals(listOf("Start", "Line", "End"), listOf(95f, 115f, 135f).map { com.porch.app.ui.components.heldAt(it, 100f, 130f, 40f).name })
        assertEquals("1:07.4", com.porch.app.ui.components.fineClock(67_450))
    }

    @Test fun smallerEachTime() {
        assertEquals(listOf(1280 to 720, 856 to 482, 640 to 360, 434 to 244), Videos.STEPS.map { it.size(1280, 720) })
        assertEquals(false, Videos.tooBigSoon(10, 9_000_000, 10_000_000)); assertEquals(true, Videos.tooBigSoon(20, 3_000_000, 10_000_000))
        assertEquals(false, Videos.tooBigSoon(50, 6_000_000, 10_000_000))   // a little over: it may still fit
    }

    @Test fun ownWords() {
        assertEquals("", Videos.words(message(Videos.WORDS)))
        assertEquals("Look!", Videos.words(message("Look!")))
        assertEquals(Videos.WORDS, Videos.words(message(Videos.WORDS, null)))
        assertFalse(message("").canBeForwarded()); assertTrue(message("", null).canBeForwarded())
    }

    @Test fun lastDay() {
        assertTrue(video.ended(java.time.Instant.parse("2026-12-04T00:00:00Z").toEpochMilli()))
        assertFalse(video.ended(java.time.Instant.parse("2026-12-02T00:00:00Z").toEpochMilli()))
        assertFalse(video.copy(until = null).ended())
    }

    @Test fun smallEnough() {
        assertEquals(Triple(1280, 720, 966_557), Videos.shrunk(3840, 2160, 60))
        assertEquals(720 to 1280, Videos.shrunk(1080, 1920, 10).let { it.first to it.second })
        assertEquals(480 to 360, Videos.shrunk(481, 361, 10).let { it.first to it.second })   // never made bigger, always even
        for (s in listOf(1, 5, 30, 45, 60)) for ((w, h) in listOf(3840 to 2160, 1080 to 2400, 640 to 640, 4000 to 300)) {
            val (a, b, rate) = Videos.shrunk(w, h, s)
            assertTrue(a % 2 == 0 && b % 2 == 0 && maxOf(a, b) <= 1280 && minOf(a, b) <= 720)
            assertTrue("$s s", (rate + 96_000L) * s / 8 < 8.5 * 1024 * 1024)
        }
    }

    @Test fun theCut() {
        val long = Cut.first(150_000)
        assertEquals(0L to 60_000L, long.from to long.to)
        val later = long.moved(40_000, 60_000, 150_000)
        assertEquals(40_000L to 60_000L, later.from to later.to); assertEquals(40_000L, later.cover)
        val end = later.moved(40_000, 140_000, 150_000)     // never longer than a minute: the start comes along
        assertEquals(80_000L to 140_000L, end.from to end.to)
        val start = end.moved(10_000, 140_000, 150_000)
        assertEquals(10_000L to 70_000L, start.from to start.to)
        val tiny = Cut.first(5_000).moved(4_900, 5_000, 5_000)
        assertEquals(1_000L, tiny.ms)
        assertEquals(400L, Cut.first(400).moved(0, 100, 400).ms)
    }

    @Test fun sizesAndClock() {
        assertEquals(listOf("1 KB", "4.2 MB", "1.3 GB"), listOf(900L, 4404019L, 1395864371L).map(Videos::size))
        assertEquals("0:09", Videos.clock(9)); assertEquals("1:00", Videos.clock(60))
        assertEquals(2, Json { ignoreUnknownKeys = true }.decodeFromString<VideosCleaned>("""{"count":2,"bytes":10,"names":["a"]}""").count)
    }

    // The same examples are in tests/videos.test.mjs.
    @Test fun byThemselvesWhen() {
        val may = com.porch.app.ui.components.AutoPlay::may
        assertEquals(listOf(true, false, true, false, true, false),
            listOf(may("wifi", false, false), may("wifi", true, false), may("always", true, false), may("always", true, true), may("always", false, true), may("never", false, false)))
    }

    @Test fun byThemselvesWhich() {
        fun pick(vararg p: Pair<String, List<Int>>) = com.porch.app.ui.components.AutoPlay.pick(
            p.associate { (k, v) -> k to com.porch.app.ui.components.AutoPlay.Place(v[0].toFloat(), v[1].toFloat(), v[2].toFloat()) }, 1000f)
        assertEquals("a", pick("a" to listOf(100, 500, 400), "b" to listOf(600, 1000, 600)))
        assertEquals("b", pick("a" to listOf(0, 100, 400), "b" to listOf(700, 1000, 400)))
        assertEquals(null, pick("a" to listOf(0, 200, 400)))
        assertEquals("a", pick("a" to listOf(0, 700, 2000)))
        assertEquals(null, pick("a" to listOf(0, 0, 400)))
        assertEquals(null, pick())
    }
}
