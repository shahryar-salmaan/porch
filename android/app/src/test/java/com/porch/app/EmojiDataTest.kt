package com.porch.app

import com.porch.app.data.EmojiData
import com.porch.app.data.MyReactions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The full emoji sheet: every emoji can be saved as a reaction, and search finds them by name. */
class EmojiDataTest {
    @Test fun everyEmojiIsAllowed() {
        val all = EmojiData.groups.flatMap { g -> g.emojis.map { it.first } }
        val bad = all.filterNot { MyReactions.isEmoji(it) }
        assertEquals("not allowed by the database rule: $bad", emptyList<String>(), bad)
    }

    @Test fun searchByName() {
        assertTrue("🤍" in EmojiData.search("white heart"))
        assertTrue("😂" in EmojiData.search("laugh"))
        assertTrue("🇧🇩" in EmojiData.search("bangladesh"))
        assertTrue(EmojiData.search("   ").isEmpty())
        assertTrue(EmojiData.search("zzqq").isEmpty())
    }
}
