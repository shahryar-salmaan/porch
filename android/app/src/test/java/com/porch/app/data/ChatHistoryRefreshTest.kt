package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryRefreshTest {
    @Test fun newMessageSurvivesAConflatedReceiptOrReaction() {
        val pending = PendingChatHistoryChange()
        assertTrue(pending.consume() == null)
        pending.record("a")
        pending.record("a")
        assertTrue(pending.consume() != null)
        assertTrue(pending.consume() == null)
    }

    @Test fun onlyTheChatWithTheMessageRefreshes() {
        val pending = PendingChatHistoryChange()
        pending.record("a"); pending.record("b", edit = true)
        val marks = applyHistoryChanges(emptyMap(), pending.consume()!!)
        assertTrue(marks.markFor("a") == ChatHistoryMark(1, 0))      // a new message: fetch only what's new
        assertTrue(marks.markFor("b") == ChatHistoryMark(1, 1))      // an edit: check the recent messages too
        assertTrue(marks.markFor("c") == ChatHistoryMark())          // another chat: nothing to do
        // an event without a chat: every chat checks fully
        pending.record(null)
        val after = applyHistoryChanges(marks, pending.consume()!!)
        assertTrue(after.markFor("c") == ChatHistoryMark(1, 1))
        assertTrue(after.markFor("a") == ChatHistoryMark(2, 1))
    }

    @Test fun receiptAndReactionWithoutMessageDoNotReloadHistory() {
        assertFalse(shouldRefreshChatHistory(true, 4, 4, 1, 1))
        assertFalse(shouldRefreshChatHistory(true, 4, 4, 2, 2))
    }

    @Test fun newMessagesAndForegroundReturnsStillReloadHistory() {
        assertTrue(shouldRefreshChatHistory(true, 5, 4, 1, 1))
        assertTrue(shouldRefreshChatHistory(true, 4, 4, 2, 1))
        assertFalse(shouldRefreshChatHistory(false, 5, 4, 2, 1))
    }

    private fun m(ids: Iterable<Int>) = ids.map { Message(id = it.toLong(), chatId = "c", createdAt = "2026-12-27T00:00:00Z") }

    /** 27 Dec 2026: after hours away in another account, a busy chat opened on the evening's messages and moved on 100 at a time. */
    @Test fun afterALongAbsenceTheNewestShowAndNothingIsMissingBetween() {
        val evening = m(1..80)
        val far = joinNews(evening, m(401..500), NEWS_MOST, 80)
        assertTrue(far.map { it.id } == (401L..500L).toList())
        val near = joinNews(evening, m(81..130), NEWS_MOST, 80)
        assertTrue(near.map { it.id } == (1L..130L).toList())
        // the newest 40 reach back into what we had: all stays
        assertTrue(joinNews(evening, m(61..100), 40, 80).size == 100)
        // yours, still being sent, stays
        assertTrue(joinNews(m(listOf(-5)) + evening, m(401..500), NEWS_MOST, 80).first().id == -5L)
        assertFalse(leavesHole(emptyList(), NEWS_MOST, 80))
    }

    /** A "seen" from the other side made the unseen chat write its old copy over what a push had just brought (31 Dec 2026). */
    @Test fun `an unseen chat never writes over newer messages`() {
        fun m(vararg ids: Long) = ids.map { Message(id = it, chatId = "c", createdAt = "2026-12-31T10:00:00Z") }
        fun ids(l: List<Message>) = l.map { it.id }
        assertEquals(listOf(1L, 2L, 3L, 4L), ids(keepNewer(m(1, 2, 3), m(2, 3, 4))))
        assertEquals("nothing newer: what the chat has, also when it dropped one", listOf(1L, 3L), ids(keepNewer(m(1, 3), m(1, 2, 3))))
        assertEquals("no hidden hole", listOf(90L, 91L), ids(keepNewer(m(1, 2, 3), m(90, 91))))
        assertEquals(listOf(5L), ids(keepNewer(emptyList(), m(5)))); assertEquals(listOf(5L), ids(keepNewer(m(5), emptyList())))
    }

    @org.junit.Test fun aNewPictureComesWithTheMessage() {
        fun m(id: String, url: String?) = com.porch.app.data.ChatMember(profileId = id, profile = com.porch.app.data.MiniProfile(id, avatarUrl = url))
        val old = listOf(m("a", "1.jpg"), m("b", null))
        org.junit.Assert.assertEquals(listOf("2.jpg", null), com.porch.app.data.withPicture(old, "a", "2.jpg")!!.map { it.profile?.avatarUrl })
        org.junit.Assert.assertEquals("3.jpg", com.porch.app.data.withPicture(old, "b", "3.jpg")!![1].profile?.avatarUrl)
        listOf("a" to "1.jpg", "a" to null, "a" to "", "x" to "2.jpg", null to "2.jpg").forEach { (who, url) -> org.junit.Assert.assertNull(com.porch.app.data.withPicture(old, who, url)) }
    }

    @org.junit.Test fun chatHeadsAndConversationsShareOnePicture() {
        org.junit.Assert.assertEquals("still:u", com.porch.app.ui.components.faceKey("u", still = true))
        org.junit.Assert.assertNotEquals(com.porch.app.ui.components.faceKey("u", true), com.porch.app.ui.components.faceKey("u", false))
    }
}
