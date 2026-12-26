package com.porch.app

import com.porch.app.data.MyReactions
import com.porch.app.data.reactionEmoji
import com.porch.app.data.reactionKind
import com.porch.app.data.reactionName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same rules as the database (update 016): emojis pass, text does not. */
class ReactionsTest {
    @Test fun emojisPass() {
        listOf("👍", "❤️", "💙", "🫶", "👍🏽", "🏳️‍🌈", "🇧🇩", "✅", "⭐").forEach { assertTrue(it, MyReactions.isEmoji(it)) }
    }

    @Test fun textDoesNot() {
        listOf("", "a", "<b>", "অ", "👍 ", "love you").forEach { assertFalse(it, MyReactions.isEmoji(it)) }
    }

    @Test fun firstEmojiFromTyping() {
        assertEquals("🔥", MyReactions.firstEmoji("hot 🔥🔥"))
        assertEquals("👍🏽", MyReactions.firstEmoji("👍🏽"))
        assertNull(MyReactions.firstEmoji("no emoji here"))
    }

    @Test fun oldNamesStayCompatible() {
        assertEquals("love", reactionKind("❤️"))
        assertEquals("👍", reactionKind("👍"))
        assertEquals("😆", reactionEmoji("haha"))
        assertEquals("👍", reactionEmoji("👍"))
        assertEquals("❤️", reactionEmoji("like"))
        assertEquals("Haha", reactionName("haha"))
        assertEquals("👍", reactionName("👍"))
    }

    /** The usual reactions on a message end with a black tick; your own set stays yours. */
    @Test fun theTickComesLastOnMessages() {
        assertEquals(listOf("❤️", "😆", "😮", "😢", "😡", "✔️"), MyReactions.forMessages(MyReactions.DEFAULT, true))
        assertEquals(MyReactions.DEFAULT, MyReactions.forMessages(MyReactions.DEFAULT, false))   // you took the tick out yourself
        assertTrue(MyReactions.isEmoji(MyReactions.TICK))
    }
}
