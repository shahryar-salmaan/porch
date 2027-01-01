package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatCall
import com.porch.app.data.ChatCoins
import com.porch.app.data.Message
import com.porch.app.data.VideoRef
import com.porch.app.ui.chats.MessageBubble
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Double tap reacts on every kind of message, not only on words; holding still opens the options. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp-mdpi", application = android.app.Application::class)
class DoubleTapTest {
    @get:Rule val rule = createComposeRule()
    @Before fun ready() { fakeApp(); Fake.signIn() }

    @Test fun everyKind() {
        val twice = mutableListOf<String>(); val held = mutableListOf<String>()
        fun m(id: Long) = Message(id = id, chatId = "c", senderId = "b", createdAt = "2026-12-23T04:00:00Z")
        val a = "https://example.com/a.jpg"; val b = "https://example.com/b.jpg"
        val kinds = linkedMapOf(
            "words" to m(1).copy(body = "Hello there"), "photo" to m(2).copy(imageUrl = a), "photos" to m(3).copy(imageUrl = a, additionalImageUrls = listOf(b, "$b?2", "$b?3")),
            "photo with words" to m(4).copy(imageUrl = a, body = "Look"), "video" to m(5).copy(imageUrl = a, video = VideoRef("v.mp4", 12, 9, 16)),
            "link" to m(6).copy(body = "https://example.com/tea"), "emoji" to m(8).copy(body = "😂"),
            "voice" to m(9).copy(audioUrl = "chat-media/a/b", audioMs = 4000), "coins" to m(10).copy(coins = ChatCoins(amount = 5, to = "a")), "call" to m(11).copy(call = ChatCall("answered", 60)),
            "post" to m(12).copy(body = com.porch.app.ui.components.postLink(7)), "profile" to m(13).copy(body = "https://porch-alpha.vercel.app/#/u/nadia"), "group" to m(14).copy(body = "https://porch.bd/j/ab12ab12ab12ab12ab12"),
        )
        rule.setContent { Column(Modifier.width(400.dp)) {
            for ((name, msg) in kinds) MessageBubble(msg, false, true, true, null, null, false, null, null, emptyList(), onLongPress = { held += name }, onDoubleTap = { twice += name },
                onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}, modifier = Modifier.testTag(name))
        } }
        for (name in kinds.keys) {
            // near the left edge of what is drawn, in the middle of its height
            rule.onNodeWithTag(name).performTouchInput { doubleClick(androidx.compose.ui.geometry.Offset(if (name == "voice") 130f else 75f, height / 2f)) }; rule.waitForIdle()
            rule.onNodeWithTag(name).performTouchInput { longClick(androidx.compose.ui.geometry.Offset(if (name == "voice") 130f else 75f, height / 2f)) }; rule.waitForIdle()
        }
        assertEquals(kinds.keys.toList(), twice)
        assertEquals(kinds.keys.toList(), held)
    }
}
