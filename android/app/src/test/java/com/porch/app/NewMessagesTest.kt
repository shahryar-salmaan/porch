package com.porch.app

import com.porch.app.data.Message
import com.porch.app.ui.chats.NewHere
import com.porch.app.ui.chats.newHere
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same examples as in the website's tests/new-messages.test.mjs. */
class NewMessagesTest {
    private fun msg(id: Long, who: String = "nadia", kind: String = "text") = Message(id, "c", who, "hi", kind = kind, createdAt = "2026-12-31T10:00:00Z")
    private val list = listOf(msg(8), msg(9, "me"), msg(10, kind = "system"), msg(11), msg(12), msg(13), msg(14), msg(15))

    @Test fun aLineAboveTheFirstOfSeveral() {
        assertEquals(NewHere(4, 11, false), newHere(list, 9, 14, "me", false))
        assertEquals(null, newHere(list, 11, 14, "me", false))   // only three: all in sight
        assertEquals(null, newHere(list, 0, 15, "me", true))     // never read: everything is new
    }

    @Test fun whenTheyStartFurtherBackThanWhatIsLoaded() {
        assertEquals(NewHere(5, null, true), newHere(list.drop(3), 9, 15, "me", false))
        assertEquals("5+ new messages", newHere(list.drop(3), 9, 15, "me", false)?.words)
        assertEquals(NewHere(5, 11, false), newHere(list.drop(3), 9, 15, "me", true))
    }
}
