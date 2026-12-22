package com.porch.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryRefreshTest {
    @Test fun newMessageSurvivesAConflatedReceiptOrReaction() {
        val pending = PendingChatHistoryChange()
        assertFalse(pending.consume())
        pending.record()
        pending.record()
        assertTrue(pending.consume())
        assertFalse(pending.consume())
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
