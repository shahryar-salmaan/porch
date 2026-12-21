package com.porch.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MessageExpiryTest {
    @Test
    fun deadlineIncludesItsExactTimeAndParsesOffsets() {
        val message = Json.decodeFromString<Message>(
            """{"id":1,"chat_id":"room","created_at":"2026-12-21T03:00:00Z","expires_at":"2026-12-21T10:00:00+06:00"}"""
        )
        val deadline = Instant.parse("2026-12-21T04:00:00Z").toEpochMilli()
        assertFalse(message.isExpired(deadline - 1))
        assertTrue(message.isExpired(deadline))
    }

    @Test
    fun permanentMessagesRemainVisibleAndInvalidDeadlinesDoNot() {
        val message = Message(id = 1, chatId = "room", createdAt = "2026-12-21T03:00:00Z")
        assertFalse(message.isExpired(Long.MAX_VALUE))
        assertTrue(message.copy(expiresAt = "invalid").isExpired())
    }
}
