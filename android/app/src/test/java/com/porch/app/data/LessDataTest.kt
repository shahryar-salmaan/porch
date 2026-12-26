package com.porch.app.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LessDataTest {
    private fun message(id: Long) = Message(id = id, chatId = "chat", createdAt = "2026-10-01T00:00:00Z")

    @Test fun omittedNullsMeanTheSameAsExplicitNulls() {
        val fields = """"id":17,"chat_id":"a","body":"Hello","created_at":"2026-10-01T00:00:00Z","forwarded":false"""
        assertEquals(
            Json.decodeFromString<Message>("""{$fields,"image_url":null,"deleted_at":null,"audio_url":null,"reply_to":null}"""),
            Json.decodeFromString<Message>("""{$fields}"""),
        )
        val notice = """"id":7,"kind":"like","created_at":"2026-10-01T00:00:00Z","read":false"""
        assertEquals(
            Json.decodeFromString<NotificationRow>("""{$notice,"post_id":null,"actor":null,"notice":null}"""),
            Json.decodeFromString<NotificationRow>("""{$notice}"""),
        )
    }

    @Test fun changesAccumulateUntilASuccessfulRead() {
        val asked = ReactionsAsked()
        val messages = (1L..200L).map(::message)
        val ids = asked.needed(1, messages)
        assertEquals(200, ids.size)
        asked.done(1, ids)
        asked.changed(7)
        assertEquals(listOf(7L), asked.needed(1, messages))
        asked.changed(12)
        assertEquals(listOf(7L, 12L), asked.needed(1, messages))
        asked.done(1, listOf(7L, 12L), ids.toSet())
        assertTrue(asked.needed(1, messages).isEmpty())
        assertEquals(ids, asked.needed(2, messages))
        asked.changed(null)
        assertEquals(ids, asked.needed(1, messages))
    }

    @Test fun removalKeepsOtherReactions() {
        val old = mapOf(1L to listOf(MessageReaction(1, "a", "A")), 2L to listOf(MessageReaction(2, "b", "B")))
        assertEquals(old - 1L, old.replaceReactions(old.keys, listOf(1L), emptyList()))
    }

    @Test fun oneReadIncludesEditsAndNeverSkipsAnUnseenMessage() {
        val local = (1L..60L).map(::message)
        assertEquals(20L, historyAfter(60, local + message(-1)))
        assertEquals(60L, historyAfter(60, (80L..139L).map(::message)))
        assertEquals(0L, historyAfter(0, emptyList()))
        val server = (1L..200L).map(::message)
        fun read(end: Int) = server.take(end).filter { it.id > historyAfter(60, local) }.takeLast(NEWS_MOST)
        assertEquals(server.take(159), joinNews(local, read(159), NEWS_MOST, 60))
        assertTrue(leavesHole(read(200), NEWS_MOST, 60))
        assertEquals(server.takeLast(100), joinNews(local, read(200), NEWS_MOST, 60))
    }
}
