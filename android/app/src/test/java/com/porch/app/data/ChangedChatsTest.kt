package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** The chats list is put together from only what changed (the same examples as tests/changed-chats.test.mjs). */
class ChangedChatsTest {
    private fun chat(id: String, at: Int, state: String = "open", unread: Long = 0) =
        ChatSummary(id, "direct", lastMessageAt = "2026-12-25T10:%02d:00+00:00".format(at), requestState = state, unread = unread)
    private val first = KnownChats("me").with(ChatChanges(listOf(chat("a", 3), chat("b", 2), chat("r", 9, "pending")), mapOf("a" to "1", "b" to "1", "r" to "1")))

    @Test fun requestsWaitAtTheBottom() = assertEquals(listOf("a", "b", "r"), first.chats.map { it.id })

    @Test fun aNewMessageMovesOnlyItsChat() {
        val next = first.with(ChatChanges(listOf(chat("b", 5, unread = 1)), mapOf("b" to "2")))
        assertEquals(listOf("b", "a", "r"), next.chats.map { it.id })
        assertEquals(1L, next.chats[0].unread)
        assertEquals(mapOf("a" to "1", "b" to "2", "r" to "1"), next.marks)
    }

    @Test fun aChatThatLeftIsForgotten() {
        val next = first.with(ChatChanges(gone = listOf("a")))
        assertEquals(listOf("b", "r"), next.chats.map { it.id })
        assertEquals(setOf("b", "r"), next.marks.keys)
    }

    @Test fun nothingNewChangesNothing() = assertSame(first, first.with(ChatChanges()))
}
