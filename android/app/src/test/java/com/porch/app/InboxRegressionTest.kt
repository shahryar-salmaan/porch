package com.porch.app

import com.porch.app.data.FeedPost
import com.porch.app.data.Message
import com.porch.app.ui.chats.canBePinned
import com.porch.app.ui.home.pageForNewPost
import org.junit.Assert.*
import org.junit.Test

class InboxRegressionTest {
    private fun post(id: Long) = FeedPost(id, createdAt = "2026-01-01", authorId = "p")

    @Test fun rankedRefreshRequiresANewVisiblePost() {
        val shown = listOf(post(1), post(2))
        assertNull(pageForNewPost(1, shown, shown.reversed()))
        assertNull(pageForNewPost(3, shown, shown))
        val fresh = pageForNewPost(3, shown, listOf(post(2), post(3), post(1)))
        assertEquals(listOf(3L, 2L, 1L), fresh?.map { it.id })
    }

    @Test fun onlyPermanentSentMessagesCanBePinned() {
        val m = Message(5, "room", "me", "Hi", createdAt = "2026-01-01")
        assertTrue(m.canBePinned())
        assertFalse(m.copy(id = -1).canBePinned())
        assertFalse(m.copy(kind = "system").canBePinned())
        assertFalse(m.copy(expiresAt = "2030-01-01").canBePinned())
        assertFalse(m.copy(deletedAt = "2026-01-01").canBePinned())
    }
}
