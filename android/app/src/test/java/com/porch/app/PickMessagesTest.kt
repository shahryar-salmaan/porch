package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.data.Message
import com.porch.app.ui.chats.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The same examples as the website's tests/pick-messages.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class PickMessagesTest {
    @get:Rule val rule = createComposeRule()
    private fun m(id: Long, who: String, body: String = "", kind: String = "text") = Message(id, "c", who, body, createdAt = "2027-01-01T10:00:0${id % 10}Z", kind = kind)

    @Test fun whichCanBePicked() {
        assertTrue(canBePicked(m(1, "a", "Hi")))
        assertFalse(canBePicked(m(-5, "a", "On its way")))
        assertFalse(canBePicked(m(2, "a", "Nadia added Dip", kind = "system")))
        assertFalse(canBePicked(m(3, "a").copy(deletedAt = "2027-01-01T10:00:00Z")))
        assertFalse(canBePicked(m(4, "a", "Gone").copy(expiresAt = "2020-01-01T10:00:00Z")))
    }

    @Test fun wordsToCopy() {
        val name = { id: String? -> if (id == "a") "Nadia" else "Dip" }
        assertEquals("Hi\nAre you there?", pickedWords(listOf(m(1, "a", "Hi"), m(2, "a", "Are you there?")), name))
        assertEquals("Nadia: Hi\nDip: Hello", pickedWords(listOf(m(1, "a", "Hi"), m(2, "b"), m(3, "b", "Hello")), name))
        assertEquals("", pickedWords(listOf(m(2, "b")), name))
    }

    @Test fun picking() {
        val p = MessagePicker()
        assertFalse(p.on)
        p.start(1); assertTrue(p.tap(2)); assertEquals(setOf(1L, 2L), p.ids)
        p.tap(1); assertTrue(p.on)
        p.tap(2); assertFalse(p.on)          // the last one taken off ends it
        p.start(1); (2L..MOST_PICKED.toLong()).forEach { assertTrue(p.tap(it)) }
        assertFalse(p.tap(99)); assertEquals(MOST_PICKED, p.ids.size)
        assertTrue(p.tap(1))                 // one off, and there is room again
        assertTrue(p.tap(99))
    }

    private val chat = listOf(
        m(1, "a", "Assalamu alaikum! Are you coming to the book fair?"), m(2, "a", "We're meeting at 4"),
        m(3, "me", "Yes! I'll be there"), m(4, "me", "Should I bring anything?"), m(5, "a", "Just yourself"))

    @androidx.compose.runtime.Composable
    private fun Screen(p: MessagePicker, copied: (List<Message>) -> Unit = {}, unsent: (List<Message>) -> Unit = {}) = Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            chat.forEachIndexed { i, x ->
                Box {
                    MessageBubble(x, x.senderId == "me", first = !sameGroup(chat.getOrNull(i - 1), x), last = !sameGroup(x, chat.getOrNull(i + 1)), senderName = null, senderAvatar = null,
                        showAvatar = x.senderId != "me", quoted = null, quotedName = null, reactions = emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
                    PickOver(p, x, x.senderId == "me")
                }
            }
        }
        PickBar(p, chat, "me", androidx.compose.material3.MaterialTheme.colorScheme.surface, copied, {}, unsent)
    }

    @Test fun tapToPick() {
        val p = MessagePicker(); var copied = emptyList<Message>(); var unsent = emptyList<Message>()
        p.start(4)
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Screen(p, { copied = it }, { unsent = it }) } }
        rule.onAllNodesWithContentDescription("Select message")[2].performClick()
        rule.onNodeWithText("2 selected").assertExists()
        rule.onNodeWithText("Unsend").performClick()
        assertEquals(listOf(3L, 4L), unsent.map { it.id })
        unsent = emptyList()
        rule.onAllNodesWithContentDescription("Select message")[0].performClick()   // someone else's: can't be unsent
        rule.onNodeWithText("Unsend").performClick()
        assertTrue(unsent.isEmpty())
        rule.onNodeWithText("Copy").performClick()
        assertEquals(listOf(1L, 3L, 4L), copied.map { it.id })
        assertFalse(p.on)
    }

    @Test fun picture() = listOf(false, true).forEach { dark ->
        Fake.signIn()
        val p = MessagePicker(); p.start(1); p.tap(3)
        shot("pick-messages", dark) { Screen(p) }
    }
}
