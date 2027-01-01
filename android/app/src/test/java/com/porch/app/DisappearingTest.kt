package com.porch.app

import com.porch.app.data.NotificationRow
import com.porch.app.ui.chats.TimerNews
import com.porch.app.ui.chats.timeLeft
import com.porch.app.ui.people.groupNotifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same examples as tests/disappearing.test.js. */
class DisappearingTest {
    @Test fun `the timer line and how long is left`() {
        assertEquals(TimerNews("Nadia R", "1 hour"), TimerNews.of("Nadia R set new text messages to disappear after 1 hour"))
        assertEquals(TimerNews("Nadia R", null), TimerNews.of("Nadia R turned off disappearing messages"))
        assertNull(TimerNews.of("Nadia added Sam"))
        listOf(0L to "1 sec", 45_900L to "45 sec", 60_000L to "1 min", 3_590_000L to "60 min", 3_600_000L to "1 h", 3_604_000L to "1 h", 303_000L to "5 min", 7_900_000L to "3 h", 86_430_000L to "24 h", 604_830_000L to "7 days", 86_400_000L to "24 h", 172_800_000L to "2 days", 600_000_000L to "7 days")
            .forEach { (ms, words) -> assertEquals(words, timeLeft(ms)) }
    }

    @Test fun `hearts on one story are one row, a super heart has its own`() {
        fun n(id: Long, r: String, story: Long = 7) = NotificationRow(id = id, kind = "story_reaction", createdAt = "2026-12-27T07:42:00+00:00", reaction = r, storyId = story)
        assertEquals(listOf(listOf(4L, 1L), listOf(3L), listOf(2L)), groupNotifications(listOf(n(4, "❤️"), n(3, "💖"), n(2, "❤️", 8), n(1, "😂"))).map { g -> g.map { it.id } })
    }
}
