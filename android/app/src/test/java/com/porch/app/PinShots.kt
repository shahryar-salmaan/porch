package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatSummary
import com.porch.app.data.DeclinedRequest
import com.porch.app.data.Message
import com.porch.app.ui.chats.DeclinedBar
import com.porch.app.ui.chats.DeclinedRow
import com.porch.app.ui.chats.PinnedBar
import com.porch.app.ui.chats.PinnedMessagesScreen
import com.porch.app.ui.chats.RequestBar
import com.porch.app.ui.chats.RequestCard
import com.porch.app.ui.chats.WaitingBar
import com.porch.app.ui.chats.nextPin
import com.porch.app.ui.chats.pinWords
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PinShots {
    @get:Rule val rule = createComposeRule()
    private fun m(id: Long, body: String, who: String = "a") = Message(id = id, chatId = "c", senderId = who, body = body, createdAt = java.time.Instant.now().minusSeconds(90_000L * (10 - id)).toString())
    private val pins = listOf(m(9, "Bus leaves at 7:30 from Gabtoli.\nDon't be late!"), m(6, "", "me").copy(audioUrl = "chat-media/x"), m(4, "Where do we eat on Friday?", "b").copy(poll = com.porch.app.data.ChatPoll()), m(2, "Address: Road 5, Dhanmondi"))
    private fun nameOf(id: String?) = mapOf("a" to "Sam Hasan", "b" to "Ritz", "me" to "Dip")[id]

    @Test fun pictures() { Fake.signIn(); listOf(false, true).forEach { dark ->
        shot("pins-bar", dark) { Column {
            PinnedBar(pins, 9, MaterialTheme.colorScheme.surface, {}, {})
            PinnedBar(pins, 4, MaterialTheme.colorScheme.surface, {}, {})
            PinnedBar(pins.take(1), null, MaterialTheme.colorScheme.surface, {}, {})
        } }
        shot("pins-list", dark) { PinnedMessagesScreen(pins, "me", ::nameOf, { null }, {}, {}, false) {} }
        shot("pins-none", dark) { PinnedMessagesScreen(emptyList(), "me", ::nameOf, { null }, {}, {}, false) {} }
        shot("requests", dark) { Column {
            RequestCard(ChatSummary("1", "direct", otherId = "x", otherName = "Nadia Rahman", otherUsername = "nadia", lastBody = "Hi! We met at the book fair, I have the photos you asked about.", lastSender = "x", unread = 1, lastMessageAt = "2026-12-17T10:50:00Z", requestState = "pending"), "me", false, {}, {})
            Text("Declined"); DeclinedRow(DeclinedRequest("2", "y", "arif", "Arif Hossain"), false, {}, {})
            Box(Modifier.height(16.dp)); RequestBar("Nadia Rahman", false, {}, {})
            Box(Modifier.height(16.dp)); DeclinedBar("Arif Hossain", false) {}
            Box(Modifier.height(16.dp)); WaitingBar("Arif Hossain")
        } }
    } }

    @Test fun whatIsShown() {
        assertEquals(listOf("Bus leaves at 7:30 from Gabtoli. Don't be late!", "Voice message", "Poll: Where do we eat on Friday?", "Address: Road 5, Dhanmondi"), pins.map { pinWords(it) })
        assertEquals("2 photos", pinWords(m(1, "").copy(imageUrl = "chat-media/a.jpg", additionalImageUrls = listOf("chat-media/b.jpg"))))
        // tapping goes from the newest to the oldest and round again
        assertEquals(listOf(6L, 4L, 2L, 9L), pins.map { nextPin(pins, it.id) })
        assertEquals(null, nextPin(emptyList(), 3))
        assertEquals(6L, nextPin(pins, null))
    }

    @Test fun tapsDoWhatTheySay() {
        Fake.signIn()
        val did = mutableListOf<String>()
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Column {
            PinnedBar(pins, 4, MaterialTheme.colorScheme.surface, { did += "go ${it.id}" }, { did += "all" })
            RequestBar("Nadia", false, { did += "answer $it" }, { did += "block" })
            DeclinedBar("Arif", false) { did += "after all" }
        } } }
        rule.onNodeWithText("Pinned message 3 of 4", useUnmergedTree = true).performClick()
        rule.onNodeWithContentDescription("All pinned messages").performClick()
        rule.onNodeWithText("Decline").performClick(); rule.onNodeWithText("Accept").performClick()
        rule.onNodeWithText("Block Nadia").performClick(); rule.onNodeWithText("Accept Arif").performClick()
        rule.runOnIdle { assertEquals(listOf("go 4", "all", "answer false", "answer true", "block", "after all"), did) }
    }
}
