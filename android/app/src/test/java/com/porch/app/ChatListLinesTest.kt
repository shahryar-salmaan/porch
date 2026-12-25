package com.porch.app

import com.porch.app.data.ChatSummary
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

    @Test fun `new lines leave no space in the list`() = assertEquals("- Photos on comments - Pins", com.porch.app.ui.chats.oneLine("- Photos on comments\n\n- Pins\n"))

    @Test fun `the time in the list`() {
        val now = java.time.ZonedDateTime.of(2026, 12, 25, 13, 18, 0, 0, java.time.ZoneId.of("Asia/Dhaka"))
        fun at(iso: String) = com.porch.app.ui.chats.listTime(iso, now)
        assertEquals("12:36 PM", at("2026-12-25T06:36:00+00:00"))
        assertEquals("Thu", at("2026-12-24T17:59:00+00:00"))
        assertEquals("18 Dec", at("2026-12-18T06:00:00+00:00"))
        assertEquals("25 Dec 2025", at("2025-12-25T06:00:00+00:00"))
    }
}
