package com.porch.app

import com.porch.app.data.ChatSummary
import com.porch.app.ui.home.callName
import com.porch.app.ui.home.greeting
import com.porch.app.ui.home.homeChats
import com.porch.app.ui.home.homeToday
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalTime

/** Your own Home; the same examples in tests/home-page.test.mjs. */
class HomePageTest {
    @Test fun `hello`() {
        assertEquals(listOf("Good evening", "Good morning", "Good afternoon", "Good evening"), listOf(3, 4, 12, 17).map(::greeting))
        assertEquals(listOf("Salma", "Md. Rahim", "Nadia"), listOf("Salma Khatun", "Md. Rahim", " Nadia ").map(::callName))
    }

    @Test fun `chats with something new, without muted ones and requests`() {
        val now = Instant.parse("2026-12-31T12:00:00Z")
        fun c(id: String, unread: Long, at: String?, muted: String? = null, state: String = "open") = ChatSummary(id, "direct", unread = unread, lastMessageAt = at, mutedUntil = muted, requestState = state)
        val h = homeChats(listOf(c("a", 1, "2026-12-31T01"), c("b", 2, "2026-12-31T05"), c("c", 9, "2026-12-31T06", muted = "2027-01-01T00:00:00+00:00"), c("d", 1, "2026-12-31T07", state = "pending"),
            c("e", 1, "2026-12-31T03", muted = "2026-12-30T00:00:00+00:00"), c("f", 1, "2026-12-31T02")), now)
        assertEquals("b e f +1 []", h.news.joinToString(" ") { it.id } + " +${h.more} ${h.recent}")
        assertEquals(listOf("y", "x"), homeChats(listOf(c("x", 0, "2026-12-30"), c("y", 0, "2026-12-31"), c("z", 0, null)), now).recent.map { it.id })
    }

    @Test fun `the day in numbers`() {
        fun t(s: String) = LocalTime.parse(s)
        fun day(tasks: Int, late: Int, events: List<LocalTime?>, bills: Int) = homeToday(tasks, late, events, t("15:00"), bills).map { "${it.first.name}: ${it.second}" }
        assertEquals(emptyList<String>(), day(0, 0, emptyList(), 0))
        assertEquals(listOf("Tasks: 1 task for today", "Calendar: 1 event today, at 8:00 PM", "Wallet: 1 bill to pay"), day(1, 0, listOf(t("20:00")), 1))
        assertEquals(listOf("Tasks: 3 tasks, 1 late", "Calendar: 3 events today, next at 8:00 PM", "Wallet: 2 bills to pay"), day(3, 1, listOf(null, t("09:00"), t("20:00")), 2))
        assertEquals(listOf("Tasks: 2 tasks, late", "Calendar: 1 event today"), day(2, 2, listOf(t("09:00")), 0))
    }
}
