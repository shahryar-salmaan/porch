package com.porch.app

import com.porch.app.data.BotsNow
import com.porch.app.data.StaffBot
import com.porch.app.data.ActiveCounts
import com.porch.app.data.AuditRow
import com.porch.app.data.Counted
import com.porch.app.data.Insights
import com.porch.app.data.Problem
import com.porch.app.data.StaffWork
import com.porch.app.data.StayCounts
import com.porch.app.data.WeekCount
import com.porch.app.ui.settings.canUndo
import com.porch.app.ui.settings.hourName
import com.porch.app.ui.settings.percent
import com.porch.app.ui.settings.placeName
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Database update 151: who uses Porch, staff work, undo and problem reports. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h2600dp-420dpi")
class InsightsTest {
    @Before fun setUp() { fakeApp(); Fake.signIn() }

    // the same examples as tests/insights.test.mjs
    @Test fun names() {
        assertEquals("Bangladesh", placeName("BD"))
        assertEquals("Dhaka, Bangladesh", placeName("Dhaka, BD"))
        assertEquals("unknown", placeName("unknown"))
        assertEquals(listOf("12 am", "9 am", "12 pm", "9 pm"), listOf(0, 9, 12, 21).map(::hourName))
        assertEquals(listOf("33%", "<1%", "0%"), listOf(percent(1, 3), percent(1, 500), percent(0, 0)))
    }

    private val at = java.time.Instant.now().minusSeconds(900).toString()
    private fun line(action: String, undone: String? = null, vararg d: Pair<String, Any>) = AuditRow(1, at, "a", "moderator", action, "b",
        buildJsonObject { d.forEach { (k, v) -> put(k, if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString())) } }, "ok", undone)

    @Test fun whatCanBeUndone() {
        assertTrue(canUndo(line("user.suspended")))
        assertFalse(canUndo(line("user.suspended", at)))
        assertFalse(canUndo(line("notice.sent")))
        assertTrue(canUndo(line("report.remove", null, "post_id" to 4)))
        assertFalse(canUndo(line("report.remove", null, "message_id" to 4)))
    }

    @Test fun insights() = listOf(false, true).forEach { dark -> shot("insights", dark) {
        com.porch.app.ui.settings.InsightsBody(Insights(64, listOf(Counted("male", 30), Counted("female", 21), Counted("unknown", 13)), listOf(Counted("18-24", 40), Counted("25-34", 14), Counted("unknown", 10)),
            listOf(Counted("BD", 55), Counted("IN", 4), Counted("GB", 1), Counted("unknown", 4)), listOf(Counted("Dhaka Division, BD", 40)), listOf(Counted("Dhaka, BD", 38), Counted("Chattogram, BD", 9), Counted("Sylhet, BD", 5)),
            listOf(Counted("Android 1.0.228", 50), Counted("Website", 14)), listOf(Counted("Android 14", 30), Counted("Windows", 6)), listOf(Counted("en", 44), Counted("bn", 20)),
            ActiveCounts(22, 41, 58, 6), StayCounts(12, 9), listOf(Counted("Messages", 39), Counted("Posts", 20), Counted("Games", 11)),
            (0..7).map { WeekCount("2026-11-%02d".format(1 + it * 3), 3 + it * it % 9) }, (0..23).map { if (it < 7) it else 60 - (it - 21) * (it - 21) / 4 }))
    } }

    @Test fun staffWork() = listOf(false, true).forEach { dark -> shot("staff-work", dark) { androidx.compose.foundation.layout.Column {
        val nadia = StaffWork("n", "n", "nadia", "Nadia Rahman", null, "moderator", 48, 2, 11, at, listOf(Counted("content.post_removed", 20), Counted("report.dismiss", 18), Counted("user.suspended", 10)), 41_000)
        com.porch.app.ui.settings.StaffWorkBody(listOf(nadia, StaffWork("r", "r", "rafi", "Rafi Ahmed", null, null, 1, 0, 1, at, listOf(Counted("user.banned", 1)))), null) {}
        com.porch.app.ui.settings.StaffWorkDetails(nadia) {}
        com.porch.app.ui.settings.AuditDetails(listOf(line("content.post_removed", null, "reason" to "spam", "post_id" to 41)), mapOf("a" to "nadia", "b" to "rafi"), {}) {}
        com.porch.app.ui.settings.AuditDetails(listOf(line("user.suspended", at, "days" to 7)), mapOf("a" to "nadia", "b" to "rafi"), {}) {}
    } } }

    @Test fun bots() = listOf(false, true).forEach { dark -> shot("bots", dark) { androidx.compose.foundation.layout.Column {
        val b = StaffBot("x", "helperbot", "Helper", maker = "rafi", canPost = "requested", note = "A quote every morning", running = true, chats = 4, today = mapOf("messages" to 120, "reactions" to 1), week = mapOf("messages" to 1840, "group changes" to 2))
        com.porch.app.ui.settings.BotsNumbers(BotsNow(true, 30, 1, 1, 420, listOf(b, b)), {})
        com.porch.app.ui.settings.BotCard(b, false, {}, {}, {}, { _, _ -> })
        com.porch.app.ui.settings.BotCard(b.copy(name = "Loud", username = "loudbot", canPost = "yes", running = false, paused = true, pausedByItself = true, pausedUntil = at, pauseReason = "it kept going as fast as it may", reports = 1, blocks = 3), false, {}, {}, {}, { _, _ -> })
    } } }

    @Test fun whatABotDid() {
        org.junit.Assert.assertEquals("1,200 messages, 1 comment, 2 changes in groups", com.porch.app.ui.settings.botDid(mapOf("messages" to 1200, "comments" to 1, "updates" to 50, "group changes" to 2)))
        org.junit.Assert.assertEquals("1 change in a group", com.porch.app.ui.settings.botDid(mapOf("group changes" to 1)))
        org.junit.Assert.assertEquals("", com.porch.app.ui.settings.botDid(mapOf("updates" to 9)))
    }

    @Test fun problems() = listOf(false, true).forEach { dark -> shot("problems", dark) { androidx.compose.foundation.layout.Column {
        val p = Problem(1, "problem", "The app closes when I open Notes and press the pin.", "Porch 1.0.228, Android 14, Samsung A15", listOf("a", "b"), "new", "", at, "x", "rafi", "Rafi Ahmed")
        com.porch.app.ui.settings.GenderCardBody({}, {})
        com.porch.app.ui.settings.ReportProblemBody("problem", {}, "", {}, emptyList(), {}, {}, false, null, listOf(p.copy(status = "done", answer = "Fixed in the next version. Thank you!"))) {}
        com.porch.app.ui.settings.ProblemCard(p, false, {}, { _, _ -> }, {})
    } } }
}
