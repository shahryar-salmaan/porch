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
        assertTrue(canUndo(line("verification.removed")))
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

    /** Your own bots: the list, what you can do with one, and its new key. */
    @Test fun ownBots() {
        val b = com.porch.app.data.OwnBot("1", canPost = "requested", profile = com.porch.app.data.BotFace("1", "weather_bot", "Weather Bot"))
        val later = java.time.Instant.now().plusSeconds(600).toString()
        assertEquals(listOf(false, true, true, false), listOf(b, b.copy(pausedAt = later), b.copy(pausedAt = later, pausedUntil = later), b.copy(pausedAt = later, pausedUntil = "2026-01-01T00:00:00+00:00")).map { it.paused() })
        assertEquals(listOf(true, true, false, false, false), listOf("weather_bot", "bot", "weather", "a__bot", "_bot").map(com.porch.app.data.OwnBots::goodName))
        listOf(false, true).forEach { dark -> shot("own-bots", dark) { androidx.compose.foundation.layout.Column {
            com.porch.app.ui.settings.SettingsCard("Your bots") {
                com.porch.app.ui.settings.BotLine(b) {}
                com.porch.app.ui.settings.BotLine(b.copy(id = "2", pausedAt = later, pauseReason = "Too many messages", profile = b.profile?.copy(username = "quiz_bot", name = "Quiz Bot"))) {}
            }
            com.porch.app.ui.components.SheetBody("Weather Bot", "@weather_bot") { com.porch.app.ui.settings.BotChoices(b, false, {}, {}, {}, {}) { com.porch.app.ui.settings.BotAppSwitches(setOf("tasks", "calendar")) { _, _ -> } } }
        } } }
        shot("own-bot-key", true) { com.porch.app.ui.settings.KeyDialog(com.porch.app.data.BotKey("weather_bot", "porchbot_example")) {} }
    }

    @Test fun bots() = listOf(false, true).forEach { dark -> shot("bots", dark) { androidx.compose.foundation.layout.Column {
        val b = StaffBot("x", "helperbot", "Helper", maker = "rafi", canPost = "requested", note = "A quote every morning", running = true, chats = 4, today = mapOf("messages" to 120, "reactions" to 1), week = mapOf("messages" to 1840, "group changes" to 2))
        com.porch.app.ui.settings.BotsNumbers(BotsNow(true, 30, 1, 1, 420, listOf(b, b)), {})
        com.porch.app.ui.settings.BotCard(b, false, {}, {}, {}, { _, _ -> })
        com.porch.app.ui.settings.BotCard(b.copy(name = "Loud", username = "loudbot", canPost = "yes", running = false, paused = true, pausedByItself = true, pausedUntil = at, pauseReason = "it kept going as fast as it may", reports = 1, blocks = 3), false, {}, {}, {}, { _, _ -> })
    } } }

    @Test fun badges() {
        fun b(name: String, icon: String) = com.porch.app.data.BadgeInfo(icon, name, "Found and reported a real problem in Porch", icon)
        val all = listOf(b("Founder", "crown"), b("Bot developer", "bot"), b("Porch Staff", "shield"), b("Bug hunter", "bug"), b("Creator", "sparkles"), b("Porch Legend", "trophy"), b("Early supporter", "sprout"), b("Star", "no such picture"))
        listOf(true, false).forEach { dark -> shot("badges", dark) { androidx.compose.foundation.layout.Column {
            com.porch.app.ui.profile.BadgeStrip(all) {}
            com.porch.app.ui.components.SheetBody("Your badges", null) { com.porch.app.ui.profile.BadgeCollection(all, {}) }
            com.porch.app.ui.profile.BadgeRow(all[3], true, true) {}
        } } }
    }

    @Test fun whatABotDid() {
        val b = StaffBot("x", "b_bot", "B", today = mapOf("messages" to 1200, "updates" to 50), week = mapOf("messages" to 1300, "group changes" to 2))
        org.junit.Assert.assertEquals(listOf(Triple("Messages", 1200, 1300), Triple("Changes in groups", 0, 2)), com.porch.app.ui.settings.botDid(b))
    }

    @Test fun findingABot() {
        // the same examples as in bot-numbers.test.mjs
        val bots = listOf(StaffBot("a", "sky_bot", "Weather Bot", maker = "rafi"), StaffBot("b", "quizbot", "Quiz", maker = "nadia"), StaffBot("c", "lostbot", "Lost"))
        org.junit.Assert.assertEquals(listOf(3, 1, 1, 1, 1, 0, 3), listOf("", "WEATHER", "@sky", "rafi", "bot nadia", "zzz", " @ ").map { com.porch.app.ui.settings.findBots(bots, it).size })
    }

    @Test fun rules() {
        fun r(label: String, help: String, value: Int, def: Int, grp: String = "New accounts", max: Int = 1000) = com.porch.app.data.AppRule(label + grp, grp, label, help, value, def, 0, max)
        val w = com.porch.app.ui.settings.RuleWords
        val hours = r("An account counts as new for (hours)", "New accounts get the limits below. 0 turns this off.", 24, 24)
        val posts = r("Posts per hour (new accounts)", "Spam accounts post first. 0 = no limit.", 0, 20)
        org.junit.Assert.assertEquals(listOf("An account counts as new for", "24 hours", "New accounts get the limits below."), listOf(w.label(hours), w.value(hours), w.help(hours)))
        org.junit.Assert.assertEquals(listOf("Off", "1 hour", "Posts per hour", "No limit", "Spam accounts post first."), listOf(w.value(hours.copy(value = 0)), w.value(hours.copy(value = 1)), w.label(posts), w.value(posts), w.help(posts)))
        org.junit.Assert.assertEquals("2 rules · 1 changed", w.about(listOf(hours, posts)))
        shot("rules", true) { com.porch.app.ui.settings.RulesBody(listOf(r("New sign-ups open", "Turn off to pause them.", 1, 1, "Sign-up", 1), hours, posts, r("Friend requests per hour (new accounts)", "", 40, 40), r("Sharing videos", "", 1, 1, "Videos", 1), r("Bots", "", 1, 1, "Bots", 1)), true, "New accounts", { _, _ -> }, {}) }
    }

    @Test fun problems() = listOf(false, true).forEach { dark -> shot("problems", dark) { androidx.compose.foundation.layout.Column {
        val p = Problem(1, "problem", "The app closes when I open Notes and press the pin.", "Porch 1.0.228, Android 14, Samsung A15", listOf("a", "b"), "new", "", at, "x", "rafi", "Rafi Ahmed")
        com.porch.app.ui.settings.GenderCardBody({}, {})
        com.porch.app.ui.settings.ReportProblemBody("problem", {}, "", {}, emptyList(), {}, {}, false, null, listOf(p.copy(status = "done", answer = "Fixed in the next version. Thank you!"))) {}
        com.porch.app.ui.settings.ProblemCard(p, false, {}, { _, _ -> }, {})
        com.porch.app.ui.settings.ProblemCard(p.copy(id = 2, body = "Porch closed unexpectedly\nPorch 1.0.249 (10000249), Android 16\nThread: main\n\njava.lang.IllegalArgumentException: Max items must be higher than 1\niy1.q(:3)", files = emptyList()), false, {}, { _, _ -> }, {})
    } } }
}
