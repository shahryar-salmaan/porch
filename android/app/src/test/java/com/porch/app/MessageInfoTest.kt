package com.porch.app

import com.porch.app.data.ChatMember
import com.porch.app.data.Message
import com.porch.app.data.MiniProfile
import com.porch.app.ui.chats.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The same examples as the website's tests/message-info.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class MessageInfoTest {
    private val names = mapOf("nadia" to "Nadia Rahman", "dip" to "Dip", "tanvir" to "Tanvir Ahmed", "mim" to "Mim Akter", "lumi" to "Lumi")
    private fun who(id: String, read: Long, got: Long, state: String = "open") =
        ChatMember(requestState = state, profileId = id, lastReadId = read, lastDeliveredId = got, profile = MiniProfile(id, id, names[id] ?: "Salma", isBot = id == "lumi"))
    private fun m(id: Long, from: String, kind: String = "text") = Message(id, "c", from, "Hi", createdAt = "2027-01-01T10:06:00+00:00", kind = kind)
    private val group = listOf(who("me", 10, 10), who("nadia", 10, 10), who("dip", 4, 10), who("tanvir", 4, 4), who("lumi", 0, 0), who("mim", 10, 10, "pending"))
    private fun ids(r: Reached) = listOf(r.seen, r.delivered, r.notYet).map { l -> l.map { it.profileId } }

    @Test fun whoHasSeenIt() {
        assertEquals(listOf(listOf("nadia"), listOf("dip"), listOf("tanvir", "mim")), ids(reached(m(10, "me"), group, "me")))
        assertEquals(listOf(listOf("dip", "tanvir"), emptyList(), listOf("mim")), ids(reached(m(3, "nadia"), group, "me")))
    }

    @Test fun forWhichMessages() {
        assertTrue(hasInfo(m(1, "me"), "me", false))
        assertFalse(hasInfo(m(1, "nadia"), "me", false))
        assertTrue(hasInfo(m(1, "nadia"), "me", true))
        assertFalse(hasInfo(m(-1, "me"), "me", true))
        assertFalse(hasInfo(m(1, "me", "system"), "me", true))
    }

    @Test fun theTime() = assertEquals("Friday, 1 January 2027 at 4:06 PM", fullTime("2027-01-01T10:06:00+00:00", java.time.ZoneId.of("Asia/Dhaka")))

    @Test fun picture() = listOf(false, true).forEach { dark ->
        Fake.signIn()
        shot("message-info", dark) { com.porch.app.ui.components.SheetBody("Message info", null) { MessageInfoBody(m(10, "me"), reached(m(10, "me"), group, "me"), { names[it] }) {} } }
    }
}
