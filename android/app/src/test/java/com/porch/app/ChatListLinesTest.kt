package com.porch.app

import com.porch.app.data.ChatSummary
import com.porch.app.data.Message
import com.porch.app.ui.chats.ChatCache
import com.porch.app.ui.chats.chatPreview
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatListLinesTest {
    private val group = ChatSummary(id = "g", kind = "group", lastSender = "r", lastSenderName = "Rafi Khan", lastKind = "text", memberCount = 4)

    @Test fun `groups say who wrote`() {
        assertEquals("Rafi: see you there", chatPreview(group.copy(lastBody = "see you there"), "me"))
        assertEquals("Rafi sent a photo", chatPreview(group.copy(lastBody = "", lastHasImage = true), "me"))
        assertEquals("You: ok", chatPreview(group.copy(lastBody = "ok", lastSender = "me", lastSenderName = null), "me"))
        // before database update 118: no name yet
        assertEquals("hello", chatPreview(group.copy(lastBody = "hello", lastSenderName = null), "me"))
    }

    @Test fun `a sticker is not a photo`() {
        val c = ChatSummary(id = "d", kind = "direct", lastBody = "", lastSender = "me", lastHasImage = true, lastSticker = true)
        assertEquals("You sent a sticker", chatPreview(c, "me"))
        assertEquals("Sent a sticker", chatPreview(c.copy(lastSender = "x"), "me"))
    }

    @Test fun `a message that came by push stays in the kept chat`() {
        fun m(id: Long) = Message(id = id, chatId = "d", createdAt = "2026-12-24T10:00:00Z")
        val old = ChatCache.Loaded(null, emptyList(), listOf(m(1), m(2)))
        val pushed = old.copy(messages = listOf(m(1), m(2), m(3)))
        assertEquals(listOf(1L, 2L, 3L), old.withNewer(pushed).messages.map { it.id })
        assertEquals(old, old.withNewer(old))
        assertEquals(old, old.withNewer(null))
        val empty = old.copy(messages = emptyList())   // the chat was cleared: nothing comes back
        assertEquals(empty, empty.withNewer(pushed))
    }
}
