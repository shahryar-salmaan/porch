package com.porch.app

import com.porch.app.data.ChatMember
import com.porch.app.ui.chats.Heard
import com.porch.app.ui.chats.withSeen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** "Seen" heard straight from the other person. The website's read-marks.test.mjs has the same examples. */
class SeenTest {
    private val list = listOf(ChatMember(profileId = "me", lastReadId = 9, requestState = "open"), ChatMember(profileId = "sam", lastReadId = 4, requestState = "open"), ChatMember(profileId = "new", lastReadId = 0, requestState = "pending"))
    private fun read(vararg h: Pair<String, Heard>, newest: Long = 8) = list.withSeen(mapOf(*h), newest, 20_000).map { it.lastReadId }

    @Test fun movesOnlyThatPersonAndOnlyForwards() {
        assertEquals(listOf(9L, 7L, 0L), read("sam" to Heard(7, 19_000)))
        assertSame(list, list.withSeen(mapOf("sam" to Heard(2, 19_000)), 8, 20_000))
        assertSame(list, list.withSeen(mapOf("stranger" to Heard(7, 19_000)), 8, 20_000))
    }

    @Test fun neverAheadOfWhatIsHere() {
        assertEquals(listOf(9L, 8L, 0L), read("sam" to Heard(999, 19_000)))
        assertEquals(listOf(9L, 4L, 0L), read("sam" to Heard(999, 5_000)))   // heard too long ago
        assertSame(list, list.withSeen(mapOf("sam" to Heard(7, 19_000)), 0, 20_000))
    }

    @Test fun anUnansweredRequestStaysQuiet() = assertEquals(listOf(9L, 4L, 0L), read("new" to Heard(8, 19_000)))
}
