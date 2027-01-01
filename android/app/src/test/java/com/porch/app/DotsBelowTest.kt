package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.porch.app.data.*
import com.porch.app.ui.chats.MessageBubble
import com.porch.app.ui.components.LocalDotsBelow
import com.porch.app.ui.components.Looks
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What is drawn below someone's last bubble stays while they type on: it vanished as the dots came (the owner's video, 2 Jan 2027). */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w400dp-h800dp-xxhdpi")
class DotsBelowTest {
    @get:Rule val rule = createComposeRule()
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    @androidx.compose.runtime.Composable
    private fun Bubble(who: String, words: String, first: Boolean, last: Boolean) = MessageBubble(
        Message(1L, "c", who, words, createdAt = "2026-12-26T10:00:00Z"), false, first = first, last = last,
        senderName = null, senderAvatar = null, showAvatar = true, quoted = null, quotedName = "", reactions = emptyList(),
        onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})

    private fun wear(item: ShopItem): String { Looks.learn(listOf(item)); val who = "w${item.id}"; Looks.set(who, ProfileLook(who, mapOf("bubble" to item.id))); return who }

    @Test fun drawingsStayWhileTheyType() {
        fakeApp(); Fake.signIn()
        val who = wear(json.decodeFromString(ShopItem.serializer(), """{"id":"dots","name":"P","kind":"bubble","price":1,"colors":["#ffffff","#eeeeee","#111111","#111111"],
            "style":"20 10 20 20 100|tl 40 -8 -20|br 40 10 0","art":[{"d":"M0 0"},{"d":"M0 0","g":1}]}"""))
        val tall = IntArray(2)
        rule.setContent { Column { listOf(false, true).forEachIndexed { i, dots -> Column(Modifier.onSizeChanged { tall[i] = it.height }) {
            CompositionLocalProvider(LocalDotsBelow provides dots) { Bubble(who, "I hope you will", first = false, last = false) } } } } }
        rule.waitForIdle()
        assertTrue("room for the drawing below: ${tall.toList()}", tall[1] > tall[0])
    }

    /** To look at: DOTS_ITEMS is a file with things from the shop. */
    @Test fun looks() {
        val items = json.decodeFromString(ListSerializer(ShopItem.serializer()), java.io.File(System.getenv("DOTS_ITEMS") ?: return).readText())
        fakeApp(); Fake.signIn()
        shot("dots-below", true) { Column(Modifier.padding(12.dp)) { for (item in items) { val who = wear(item)
            Bubble(who, "See you tomorrow", first = true, last = false)
            CompositionLocalProvider(LocalDotsBelow provides true) { Bubble(who, "ok", first = false, last = false) }
            Spacer(Modifier.height(2.dp))
            com.porch.app.ui.chats.ChatFoot(null, emptyList(), com.porch.app.ui.chats.SeenPlaces(), false, { "Nadia" }) { com.porch.app.ui.chats.TypingBubble(listOf(com.porch.app.ui.chats.Typer("Nadia", null)), follows = true) }
            Spacer(Modifier.height(18.dp)) } } }
    }
}
