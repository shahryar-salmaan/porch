package com.porch.app

import androidx.compose.ui.geometry.Offset
import com.porch.app.data.ChatSummary
import com.porch.app.data.NotificationRow
import com.porch.app.ui.chats.matches
import com.porch.app.ui.home.pieceMove
import com.porch.app.ui.people.groupNotifications
import com.porch.app.ui.people.notificationSections
import com.porch.app.ui.people.searchSnippet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class UpgradeTest {
    private fun n(id: Long, at: String, read: Boolean = true, kind: String = "like") = NotificationRow(id, kind, read, at, postId = 1)

    @Test fun notificationsAreSortedByDayInYourTimeZone() {
        val now = Instant.parse("2026-12-23T10:00:00Z")
        val s = notificationSections(listOf(
            n(6, "2026-12-23T09:00:00Z", read = false), n(5, "2026-12-22T19:00:00Z"), n(4, "2026-12-22T10:00:00+00:00"),
            n(3, "2026-12-18T10:00:00Z"), n(2, "2026-11-01T10:00:00Z"), n(1, "not a date"),
        ), now, ZoneId.of("Asia/Dhaka"))
        // 19:00 UTC on the 22nd is already the 23rd in Dhaka
        assertEquals(listOf("New" to listOf(6L), "Today" to listOf(5L), "Yesterday" to listOf(4L), "This week" to listOf(3L), "Earlier" to listOf(2L, 1L)),
            s.map { (name, rows) -> name to rows.map { it.id } })
    }

    @Test fun repliesOnOnePostBecomeOneRow() =
        assertEquals(1, groupNotifications(listOf(n(2, "", kind = "comment_reply"), n(1, "", kind = "comment_reply"))).size)

    @Test fun searchShowsTheWordsThatFit() {
        assertEquals("Meet @lumi_bot She posts", searchSnippet("Meet @lumi_bot\n\nShe posts", "lumi"))
        val far = "word ".repeat(60) + "Lumi said hello"
        val s = searchSnippet(far, "@lumi")
        assertTrue(s, s.startsWith("…") && s.endsWith("Lumi said hello") && s.indexOf("Lumi") < 60)
    }

    @Test fun aTurnedPieceStillFollowsTheFinger() {
        // turned a quarter: moving right along the piece is moving down the picture
        val m = pieceMove(Offset(10f, 0f), 2f, 90f)
        assertEquals(0f, m.x, 0.01f); assertEquals(20f, m.y, 0.01f)
    }

    @Test fun chatsAreFoundByNameNicknameOrUsername() {
        val c = ChatSummary("1", "direct", otherNickname = "Boss", otherName = "Nadia Rahman", otherUsername = "nadia_r")
        listOf("boss", "rahman", "@nadia_", " NADIA ").forEach { assertTrue(it, c.matches(it)) }
        assertFalse(c.matches("rafi"))
    }
}
