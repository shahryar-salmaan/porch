package com.porch.app.data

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
}
