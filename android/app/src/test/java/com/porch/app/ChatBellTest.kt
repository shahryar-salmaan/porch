package com.porch.app

import com.porch.app.data.ChatSummary
import com.porch.app.data.parseInstant
import com.porch.app.ui.chats.ChatBell
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same examples as tests/chat-bell.test.mjs. */
class ChatBellTest {
    private fun chat(id: String, unread: Long, at: String?) = ChatSummary(id = id, kind = "direct", unread = unread, lastMessageAt = at)
    private val list = listOf(chat("a", 2, "2026-12-26T20:00:00.5+00:00"), chat("b", 1, "2026-12-26T19:00:00+00:00"), chat("c", 0, "2026-12-26T18:00:00+00:00"))

    @Test fun `never looked - every unread chat counts`() = assertEquals(2, ChatBell.fresh(list, null))

    @Test fun `looked - the number goes, the chats stay unread`() {
        val seen = ChatBell.newest(list)
        assertEquals(parseInstant("2026-12-26T20:00:00.5+00:00"), seen)
        assertEquals(0, ChatBell.fresh(list, seen))
        assertEquals(2, list.count { it.unread > 0 })
    }

    @Test fun `something new brings it back, only for that chat`() {
        val seen = ChatBell.newest(list)
        val later = listOf(chat("b", 2, "2026-12-26T20:00:00.6+00:00")) + list.filter { it.id != "b" }
        assertEquals(1, ChatBell.fresh(later, seen))
        assertEquals(0, ChatBell.fresh(later.map { it.copy(unread = 0) }, seen))
    }

    @Test fun `an empty list`() { assertEquals(null, ChatBell.newest(emptyList())); assertEquals(0, ChatBell.fresh(emptyList(), null)) }
}
