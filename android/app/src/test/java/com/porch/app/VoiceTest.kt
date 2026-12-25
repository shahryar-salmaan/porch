package com.porch.app

import com.porch.app.data.Message
import com.porch.app.ui.chats.deleteOne
import com.porch.app.ui.chats.insert
import com.porch.app.ui.chats.voiceAfter
import com.porch.app.ui.chats.voiceTime
import com.porch.app.ui.chats.waveBars
import com.porch.app.ui.chats.waveOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same examples as tests/voice-wave.test.mjs on the website: both must draw the same shape. */
class VoiceTest {
    @Test fun shape() {
        assertNull(waveOf(emptyList()))
        assertEquals("f".repeat(48), waveOf(listOf(0.5f)))
        assertEquals("7".repeat(24) + "f".repeat(24), waveOf(List(96) { if (it < 48) 0.1f else 0.4f }))
        assertEquals("4".repeat(48), waveOf(List(100) { 0.004f }))
        assertEquals("0".repeat(48), waveOf(List(100) { 0f }))
        assertTrue(Regex("[0-9a-f]{48}").matches(waveOf(List(777) { (it % 13) / 13f })!!))
    }

    @Test fun bars() {
        assertEquals(listOf(1f, 1f, 1f, 1f), waveBars("0f0f0f0f", 4))
        assertEquals(listOf(0f, 1f), waveBars("00000000ffffffff", 2))
        assertEquals(30, waveBars(null, 30).size)
        assertEquals(20, waveBars("0f0f0f0f", 20).size)
        assertEquals("1:05", voiceTime(65_900))
    }

    @Test fun next() {
        fun m(id: Long, who: String, at: String? = null) = Message(id, "c", who, createdAt = "2026-12-25T10:00:00Z", body = if (at == null) "hi" else "", audioUrl = at)
        val list = listOf(m(1, "a", "x/1"), m(2, "a", "x/2"), m(3, "me", "x/3"), m(4, "me", "x/4"), m(5, "a", "x/5"), m(6, "a"), m(7, "a", "x/7"))
        fun next(ref: String, new: Boolean = true) = voiceAfter(list, ref, "me") { new }?.id
        assertEquals(2L, next("x/1"))
        listOf("x/2", "x/3", "x/5", "gone").forEach { assertNull(it, next(it)) }
        assertNull(next("x/1", new = false))
    }

    @Test fun forwarding() {
        val voice = Message(1, "c", "a", createdAt = "2026-12-25T10:00:00Z", audioUrl = "chat-media/a/c/1.m4a", audioMs = 5000)
        assertTrue(voice.canBeForwarded())
        val photo = voice.copy(audioUrl = null, imageUrl = "chat-media/a/b/1.jpg", additionalImageUrls = listOf("chat-media/a/b/2.jpg"))
        assertTrue("photos too", photo.canBeForwarded())
        assertFalse("still being sent", photo.copy(sending = true).canBeForwarded())
        assertFalse("a disappearing one never", photo.copy(expiresAt = "2026-12-25T00:00:00Z").canBeForwarded())
        assertFalse(voice.copy(deletedAt = "2026-12-25T00:00:00Z").canBeForwarded())
        assertFalse(voice.copy(expiresAt = "2026-12-25T00:00:00Z").canBeForwarded())
        assertFalse(voice.copy(audioUrl = "/data/voice.m4a").canBeForwarded())   // still on its way
        assertTrue(Message(2, "c", "a", createdAt = "2026-12-25T10:00:00Z", body = "hi").canBeForwarded())
    }

    @Test fun emojiInTheText() {
        fun at(s: String, from: Int, to: Int = from) = androidx.compose.ui.text.input.TextFieldValue(s, androidx.compose.ui.text.TextRange(from, to))
        assertEquals(at("hi😂 there", 4), at("hi there", 2).insert("😂", 2000))
        assertEquals(at("❤️", 2), at("hello", 0, 5).insert("❤️", 2000))
        assertEquals("full", at("full", 4).insert("😂", 5).text)
        assertEquals(at("a", 1), at("a👨‍👩‍👧", 9).deleteOne())   // a whole family is one emoji
        assertEquals(at("ab", 1), at("a😂b", 3).deleteOne())
        assertEquals(at("", 0), at("", 0).deleteOne())
        assertEquals(at("ad", 1), at("abcd", 1, 3).deleteOne())
    }
}
