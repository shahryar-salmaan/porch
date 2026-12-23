package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.porch.app.data.Message
import com.porch.app.ui.chats.MessageBubble
import com.porch.app.ui.chats.TypingBubble
import com.porch.app.ui.chats.dotLift
import com.porch.app.ui.components.GrowIn
import com.porch.app.ui.components.LastSeen
import com.porch.app.ui.profile.AboutForm
import com.porch.app.ui.profile.keepAbout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ReplyMotionTest {
    @get:Rule val rule = createComposeRule()

    /** The quote above the message box only grows upwards: full width all the way, and its words stay until it has closed. */
    @Test fun quoteGrowsOnlyInHeight() {
        var quote by mutableStateOf<String?>(null)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Column(Modifier.width(300.dp)) { GrowIn(quote, Modifier.testTag("strip")) { Text("Replying to $it", Modifier.fillMaxWidth().padding(20.dp)) } }
        }
        fun box() = rule.onNodeWithTag("strip").getUnclippedBoundsInRoot()
        rule.runOnUiThread { quote = "Nadia"; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeBy(80)
        val half = box()
        rule.mainClock.advanceTimeBy(400)
        val full = box()
        assertEquals(300f, half.width.value, 0.5f)
        assertTrue("grows: ${half.height} then ${full.height}", half.height > 0.dp && half.height < full.height)
        rule.runOnUiThread { quote = null; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeBy(60)
        rule.onNodeWithText("Replying to Nadia").assertIsDisplayed()
        assertEquals(300f, box().width.value, 0.5f)
        rule.mainClock.advanceTimeBy(400)
        rule.onNodeWithTag("strip").assertDoesNotExist()
    }

    /** A new message is in view from the very first frame, and the others glide up to make room instead of jumping. */
    @Test fun newMessageNeverStartsOutOfSight() {
        var list by mutableStateOf((1..30).toList())
        val state = androidx.compose.foundation.lazy.LazyListState()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            com.porch.app.ui.chats.BeforeDrawing(list.last()) { state.requestScrollToItem(0) }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.width(300.dp).height(400.dp), state, reverseLayout = true) {
                items(list.size, key = { list[list.lastIndex - it] }) { i ->
                    Text("row ${list[list.lastIndex - i]}", Modifier.animateItem(placementSpec = androidx.compose.animation.core.tween(140), fadeOutSpec = null).height(40.dp))
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        fun top(t: String) = rule.onNodeWithText(t).getUnclippedBoundsInRoot().top.value
        val before = top("row 30")
        rule.runOnUiThread { list = list + 31; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        val seen = mutableListOf<Float>()
        repeat(14) {
            rule.mainClock.advanceTimeByFrame()
            rule.runOnUiThread { if (state.layoutInfo.totalItemsCount == 31) assertEquals(31, state.layoutInfo.visibleItemsInfo.first().key) }
            seen += top("row 30")
        }
        assertEquals(before - 40f, seen.last(), 0.5f)
        assertTrue("glides, not one jump: $seen", seen.count { it < before - 2 && it > before - 38 } >= 4)
        assertTrue("never the wrong way: $seen", seen.zipWithNext().all { (a, b) -> b <= a + 0.1f })
    }

    /** Someone reads your next message: their little picture starts where it was and glides there; the chat keeps its height. */
    @Test fun seenPictureGlides() {
        val nadia = com.porch.app.data.ChatMember(profileId = "x", profile = com.porch.app.data.MiniProfile("x", "nadia", "Nadia"))
        val places = com.porch.app.ui.chats.SeenPlaces()
        var at by mutableStateOf(1)
        rule.mainClock.autoAdvance = false
        fun MutableList<Float>.look() { add(rule.onNodeWithText("N", useUnmergedTree = true).getUnclippedBoundsInRoot().top.value) }
        rule.setContent {
            Column(Modifier.width(300.dp)) {
                for (i in 1..2) androidx.compose.runtime.key(i) {
                    androidx.compose.foundation.layout.Spacer(Modifier.height(40.dp))
                    if (at == i) com.porch.app.ui.chats.SeenBy(listOf(nadia), places, move = true) { "Nadia" }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        val tops = mutableListOf<Float>(); tops.look()
        rule.runOnUiThread { at = 2; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        repeat(20) { rule.mainClock.advanceTimeByFrame(); tops.look() }
        assertEquals(tops.first() + 40f, tops.last(), 0.5f)
        assertTrue("glides: $tops", tops.zipWithNext().all { (a, b) -> b - a < 9f && b >= a - 0.1f })
    }

    /** "Sent" fits in the room kept for it while the message was on its way. */
    @Test fun sentDoesNotPushTheChatUp() {
        var status by mutableStateOf("")
        rule.setContent { Column(Modifier.width(300.dp).testTag("m")) {
            MessageBubble(Message(id = 1, chatId = "c", senderId = "me", body = "Hi", createdAt = "2026-12-23T04:00:00Z"), true, true, true, null, null, false,
                null, null, emptyList(), footer = status, onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
        } }
        val before = rule.onNodeWithTag("m").getUnclippedBoundsInRoot().height
        rule.runOnIdle { status = "Sent" }
        rule.onNodeWithText("Sent").assertIsDisplayed()
        assertEquals(before.value, rule.onNodeWithTag("m").getUnclippedBoundsInRoot().height.value, 0.5f)
    }

    /** All three dots rest low, rise one after another, and end where they began (no jump when it starts over). */
    @Test fun dotsRunAsOneWave() {
        for (i in 0..2) { assertEquals(0f, dotLift(0f, i), 0.001f); assertEquals(0f, dotLift(1f, i), 0.001f) }
        assertEquals(1f, dotLift(0.25f, 0), 0.001f)
        assertTrue(dotLift(0.25f, 0) > dotLift(0.25f, 1) && dotLift(0.25f, 1) > dotLift(0.25f, 2))
    }

    /** Someone who has written nothing about themselves yet doesn't wait for that every time they open Edit profile. */
    @Test fun emptyAboutIsRememberedToo() {
        Fake.signIn()
        val me = com.porch.app.data.AppState.me?.id
        keepAbout(me, "p8", null)
        val f = AboutForm("p8")
        assertEquals(listOf(true, false), listOf(f.loaded, f.changed))
        LastSeen.clear()
        assertEquals(false, AboutForm("p8").loaded)
    }

    @Test fun chatBottom() = shot("chat-bottom", true) {
        Column(Modifier.width(411.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
            @androidx.compose.runtime.Composable fun b(id: Long, text: String, mine: Boolean, last: Boolean, quote: Message? = null) = MessageBubble(
                Message(id = id, chatId = "c", senderId = if (mine) "me" else "x", body = text, createdAt = "2026-12-23T04:00:00Z"), mine, true, last, null, null, true,
                quote, "Junayed", emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}, onOpenQuote = {})
            b(1, "Good morning", true, true, Message(id = 9, chatId = "c", senderId = "x", body = "Gd morning", createdAt = "2026-12-23T03:59:00Z"))
            b(2, "Are you coming to the lake?", false, true)
            TypingBubble(null, "Nadia", seen = { com.porch.app.ui.components.Avatar(null, "Nadia", 16.dp) })
        }
    }

    @Test fun editProfileStillAsking() = shot("profile-edit-waiting", true) {
        Fake.signIn(); LastSeen.clear()
        Column { com.porch.app.ui.profile.AboutEditor(AboutForm("p7")) }
    }
}
