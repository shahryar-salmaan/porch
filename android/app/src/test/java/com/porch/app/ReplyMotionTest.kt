package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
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
import com.porch.app.ui.chats.riseIn
import com.porch.app.ui.components.GrowIn
import com.porch.app.ui.components.LastSeen
import com.porch.app.ui.profile.AboutForm
import com.porch.app.ui.profile.keepAbout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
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

    /** You answer by pulling a message towards the middle: theirs to the right, your own to the left. */
    @Test fun swipesTowardsTheMiddle() {
        val replies = mutableListOf<String>()
        rule.setContent { Column(Modifier.width(400.dp)) {
            @androidx.compose.runtime.Composable fun b(id: Long, who: String, mine: Boolean) = MessageBubble(
                Message(id = id, chatId = "c", senderId = who, body = "Hello", createdAt = "2026-12-23T04:00:00Z"), mine, true, true, null, null, !mine,
                null, null, emptyList(), onLongPress = {}, onReply = { replies += who }, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}, modifier = Modifier.testTag(who))
            b(1, "mine", true)
            b(2, "theirs", false)
        } }
        fun swipe(tag: String, left: Boolean) { rule.onNodeWithTag(tag).performTouchInput { if (left) swipeLeft() else swipeRight() }; rule.waitForIdle() }
        swipe("mine", left = false); swipe("theirs", left = true)
        assertEquals("away from the middle does nothing", emptyList<String>(), replies)
        swipe("mine", left = true); swipe("theirs", left = false)
        assertEquals(listOf("mine", "theirs"), replies)
    }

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
        val places = com.porch.app.ui.chats.SeenPlaces()
        var at by mutableStateOf(1)
        rule.mainClock.autoAdvance = false
        fun MutableList<Float>.look() { add(rule.onNodeWithText("N", useUnmergedTree = true).getUnclippedBoundsInRoot().top.value) }
        rule.setContent {
            Column(Modifier.width(300.dp)) {
                for (i in 1..2) androidx.compose.runtime.key(i) {
                    androidx.compose.foundation.layout.Spacer(Modifier.height(40.dp))
                    androidx.compose.foundation.layout.Box(Modifier.height(16.dp)) { if (at == i) com.porch.app.ui.chats.SeenBy(listOf(nadia), places, move = true) { "Nadia" } }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        val tops = mutableListOf<Float>(); tops.look()
        rule.runOnUiThread { at = 2; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        repeat(20) { rule.mainClock.advanceTimeByFrame(); tops.look() }
        assertEquals(tops.first() + 56f, tops.last(), 0.5f)
        assertTrue("glides: $tops", tops.zipWithNext().all { (a, b) -> b - a < 14f && b >= a - 0.1f })
    }

    private val nadia = com.porch.app.data.ChatMember(profileId = "x", profile = com.porch.app.data.MiniProfile("x", "nadia", "Nadia"))

    /** Sent, Delivered, seen: the line at the bottom is as tall every time, so the chat above it stays still. */
    @Test fun statusNeverMovesTheChat() {
        var status by mutableStateOf<String?>("")
        var read by mutableStateOf(false)
        val places = com.porch.app.ui.chats.SeenPlaces()
        rule.setContent { Column(Modifier.width(300.dp).testTag("m")) {
            com.porch.app.ui.chats.ChatFoot(status, if (read) listOf(nadia) else emptyList(), places, true, { "Nadia" })
        } }
        fun tall() = rule.onNodeWithTag("m").getUnclippedBoundsInRoot().height.value
        val before = tall()
        for (s in listOf("Sent", "Delivered")) { rule.runOnIdle { status = s }; rule.onNodeWithText(s).assertIsDisplayed(); assertEquals(before, tall(), 0.1f) }
        rule.runOnIdle { status = null; read = true }
        rule.onNodeWithText("N", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(before, tall(), 0.1f)
    }

    /** You send a message: it comes up from below while the others make room. They never cross, and nothing goes down first. */
    @Test fun newMessageAndOlderOnesMoveTogether() {
        var list by mutableStateOf((1..30).toList())
        val state = androidx.compose.foundation.lazy.LazyListState()
        val places = com.porch.app.ui.chats.SeenPlaces()
        rule.mainClock.autoAdvance = false
        rule.setContent {
            com.porch.app.ui.chats.BeforeDrawing(list.last()) { state.requestScrollToItem(0) }
            androidx.compose.foundation.lazy.LazyColumn(Modifier.width(300.dp).height(400.dp), state, reverseLayout = true) {
                item(key = "foot") { com.porch.app.ui.chats.ChatFoot("", if (list.size == 30) listOf(nadia) else emptyList(), places, true, { "Nadia" }) }
                items(list.size, key = { list[list.lastIndex - it] }) { i ->
                    val n = list[list.lastIndex - i]
                    androidx.compose.foundation.layout.Box(Modifier.animateItem(placementSpec = androidx.compose.animation.core.tween(com.porch.app.ui.chats.CHAT_MOVE_MS), fadeOutSpec = null)
                        .riseIn(n == 31)) {
                        Text("row $n", Modifier.fillMaxWidth().height(40.dp))
                        if (n == 30 && list.size == 31) com.porch.app.ui.chats.SeenBy(listOf(nadia), places, true, Modifier.align(androidx.compose.ui.Alignment.BottomEnd), beside = true) { "Nadia" }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        fun top(t: String) = rule.onNodeWithText(t).getUnclippedBoundsInRoot().top.value
        fun seen() = rule.onNodeWithText("N", useUnmergedTree = true).getUnclippedBoundsInRoot().top.value
        val old = mutableListOf(top("row 30")); val pic = mutableListOf(seen())
        rule.runOnUiThread { list = list + 31; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        repeat(20) {
            rule.mainClock.advanceTimeByFrame()
            old += top("row 30"); pic += seen()
            assertTrue("crossed at frame $it: ${top("row 31") - old.last()}", top("row 31") - old.last() >= 38f)
        }
        assertEquals(old.first() - 40f, old.last(), 0.5f)
        assertTrue("goes up only: $old", old.zipWithNext().all { (a, b) -> b <= a + 0.1f })
        assertTrue("the seen picture never jumps: $pic", pic.zipWithNext().all { (a, b) -> kotlin.math.abs(b - a) < 14f })
    }

    /** Their message is here: the dots are gone in that same moment, not one frame later. */
    @Test fun dotsGoWithTheMessage() {
        val who = mapOf("a" to 100L, "b" to 100L)
        assertEquals(listOf("a", "b"), com.porch.app.ui.chats.stillTyping(who, "a", 50))
        assertEquals(listOf("b"), com.porch.app.ui.chats.stillTyping(who, "a", 150))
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

    /** The dots: joined to the last message when the same person goes on, else on their own. */
    @Test fun typingDots() {
        val m = Message(id = 1, chatId = "c", senderId = "x", body = "Hi", createdAt = "2026-12-23T04:00:00Z")
        val at = java.time.Instant.parse("2026-12-23T04:01:00Z").toEpochMilli()
        assertEquals(listOf(true, false, false, false), listOf(
            com.porch.app.ui.chats.dotsFollow(m, listOf("x"), at), com.porch.app.ui.chats.dotsFollow(m, listOf("y"), at),
            com.porch.app.ui.chats.dotsFollow(m, listOf("x", "y"), at), com.porch.app.ui.chats.dotsFollow(m, listOf("x"), at + 600_000)))
        assertEquals(listOf("Nadia is typing", "Nadia and Rafi are typing", "Nadia and 2 others are typing"),
            listOf(listOf("Nadia"), listOf("Nadia", "Rafi"), listOf("Nadia", "Rafi", "Mim")).map { com.porch.app.ui.chats.typingWords(it) })
        val people = listOf("Nadia", "Rafi", "Mim").map { com.porch.app.ui.chats.Typer(it, null) }
        shot("chat-typing", true) { Column(Modifier.width(411.dp).padding(horizontal = 12.dp)) {
            for ((follows, n) in listOf(true to 1, false to 1, false to 3)) {
                MessageBubble(m.copy(body = "Are you coming to the lake?"), false, true, !follows, null, null, true,
                    null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
                androidx.compose.foundation.layout.Spacer(Modifier.height(2.dp))
                com.porch.app.ui.chats.ChatFoot(null, listOf(nadia), com.porch.app.ui.chats.SeenPlaces(), false, { "Nadia" }) { TypingBubble(people.take(n), follows = follows) }
                androidx.compose.foundation.layout.Spacer(Modifier.height(2.dp))
                androidx.compose.material3.HorizontalDivider()
                androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
            }
        } }
    }

    @Test fun chatBottom() = shot("chat-bottom", true) {
        Column(Modifier.width(411.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
            @androidx.compose.runtime.Composable fun b(id: Long, text: String, mine: Boolean, last: Boolean, quote: Message? = null) = MessageBubble(
                Message(id = id, chatId = "c", senderId = if (mine) "me" else "x", body = text, createdAt = "2026-12-23T04:00:00Z"), mine, true, last, null, null, true,
                quote, "Junayed", emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}, onOpenQuote = {})
            b(1, "Good morning", true, true, Message(id = 9, chatId = "c", senderId = "x", body = "Gd morning", createdAt = "2026-12-23T03:59:00Z"))
            b(2, "Are you coming to the lake?", false, true)
            com.porch.app.ui.chats.ChatFoot(null, listOf(nadia), com.porch.app.ui.chats.SeenPlaces(), false, { "Nadia" }) { TypingBubble(listOf(com.porch.app.ui.chats.Typer("Nadia", null))) }
        }
    }

    @Test fun signsStayWords() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        fun code(s: String) = com.porch.app.ui.components.EmojiImages.code(c, s)
        assertEquals(listOf(null, null, null), listOf(code("©"), code("™"), code("✔")))
        assertTrue(listOf("🔥", "😢", "❤️", "❤", "👏", "✔️").all { code(it) != null })
    }

    @Test fun coinAndGameCards() { for (dark in listOf(false, true)) shot("chat-cards", dark) {
        Column(Modifier.width(411.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
            @androidx.compose.runtime.Composable fun b(id: Long, text: String, mine: Boolean, coins: com.porch.app.data.ChatCoins? = null, to: String? = null) = MessageBubble(
                Message(id = id, chatId = "c", senderId = if (mine) "me" else "x", body = text, createdAt = "2026-12-23T04:00:00Z", coins = coins), mine, true, true, null, null, !mine,
                null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}, coinsTo = to)
            b(1, "🪙 Sent 50 Porch coins", true, com.porch.app.data.ChatCoins(50, "x", "For the tea yesterday, thank you!"))
            b(2, "🪙 Sent 1,200 Porch coins", false, com.porch.app.data.ChatCoins(1200, "me"))
            b(3, "🪙 Sent 1 Porch coin to Nadia", false, com.porch.app.data.ChatCoins(1, "n"), "Nadia")
            b(4, "🎲 Let's play Ludo! [game:0b6f2d3c-1a2b-4c5d-8e9f-001122334455]", false)
            com.porch.app.ui.components.SharedProfileBody("nadia", Fake.me.copy(username = "nadia", displayName = "Nadia Rahman", verified = "creator"), false, {})
            for (mine in listOf(false, true)) MessageBubble(Message(id = 5, chatId = "c", senderId = "x", body = "The bus leaves at 7", createdAt = "2026-12-23T04:00:00Z", forwarded = true), mine, true, true, null, null, !mine,
                null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
        }
    } }

    @Test fun chatSeenBeside() = shot("chat-seen", true) {
        Column(Modifier.width(411.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
            for ((i, w) in listOf("Hae", "Rest", "Nite parini").withIndex()) androidx.compose.foundation.layout.Box(Modifier.padding(top = 2.dp)) {
                Column(Modifier.padding(end = com.porch.app.ui.chats.SEEN_MARGIN)) { MessageBubble(Message(id = i + 1L, chatId = "c", senderId = "me", body = w, createdAt = "2026-12-23T04:00:00Z"), true, i == 0, i == 2,
                    null, null, false, null, null, emptyList(), onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {}) }
                if (i == 1) com.porch.app.ui.chats.SeenBy(listOf(nadia), com.porch.app.ui.chats.SeenPlaces(), false, Modifier.align(androidx.compose.ui.Alignment.BottomEnd), beside = true) { "Nadia" }
            }
            com.porch.app.ui.chats.ChatFoot("Sent", emptyList(), com.porch.app.ui.chats.SeenPlaces(), false, { "Nadia" }) { TypingBubble(listOf(com.porch.app.ui.chats.Typer("Nadia", null))) }
        }
    }

    @Test fun editProfileStillAsking() = shot("profile-edit-waiting", true) {
        Fake.signIn(); LastSeen.clear()
        Column { com.porch.app.ui.profile.AboutEditor(AboutForm("p7")) }
    }

    /** The + panel grows to its own height under the message box, and is gone again when closed. */
    @Test fun plusPanelOpensAndCloses() {
        var open by mutableStateOf(false)
        var tapped = 0
        rule.setContent { Column(Modifier.width(360.dp).testTag("p")) {
            com.porch.app.ui.chats.PlusPanel(open, androidx.compose.ui.graphics.Color.Gray,
                listOf(com.porch.app.ui.chats.PlusChoice(com.porch.app.ui.components.PorchIcons.Game, "Game") { tapped++ }), { open = false }, {})
        } }
        fun tall() = rule.onNodeWithTag("p").getUnclippedBoundsInRoot().height.value
        assertEquals(0f, tall(), 0.1f)
        rule.runOnIdle { open = true }
        rule.waitForIdle()
        assertTrue("fits: ${tall()}", tall() in 90f..160f)
        rule.onNodeWithText("Game").performClick()
        rule.runOnIdle { assertEquals(1, tapped); open = false }
        rule.waitForIdle()
        assertEquals(0f, tall(), 0.1f)
    }

    /** From the keyboard to the + panel and back: the message box above stays where it is in every frame. */
    @Test fun plusPanelTakesTheKeyboardsPlace() {
        var open by mutableStateOf(false)
        val board = 900
        val turn = com.porch.app.ui.chats.PlusTurn()
        lateinit var view: android.view.View
        rule.setContent { view = androidx.compose.ui.platform.LocalView.current; Column(Modifier.width(360.dp).testTag("p")) {
            com.porch.app.ui.chats.PlusPanel(open, androidx.compose.ui.graphics.Color.Gray,
                listOf(com.porch.app.ui.chats.PlusChoice(com.porch.app.ui.components.PorchIcons.Game, "Game") {}), { open = false }, {}, turn)
        } }
        fun keyboard(px: Int) = rule.runOnUiThread {
            androidx.core.view.ViewCompat.dispatchApplyWindowInsets(view.parent as android.view.View,
                androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.ime(), androidx.core.graphics.Insets.of(0, 0, 0, px)).build())
        }
        fun tall() = rule.onNodeWithTag("p").fetchSemanticsNode().size.height
        keyboard(board); rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { open = true }; rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        listOf(900, 640, 300, 40, 0).forEach { keyboard(it); rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame(); assertEquals("down at $it", board, tall() + it) }
        assertTrue(turn.overKeyboard && !turn.leaving)
        listOf(60, 500, 900).forEach { keyboard(it); rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame(); assertEquals("up at $it", board, tall() + it) }
        rule.mainClock.advanceTimeBy(100)
        assertTrue("the x is a + again at once", turn.leaving)
        rule.mainClock.advanceTimeBy(600)
        assertTrue(!open); assertEquals(0, tall())
    }

    /** Double tap to react: frame by frame, the message above never overlaps or leaves the bubble, and nothing jumps. */
    @Test fun reactionGlidesWithEverythingAbove() {
        var on by mutableStateOf(false)
        val growth = com.porch.app.ui.chats.ListGrowth()
        fun msg(id: Long, body: String) = Message(id = id, chatId = "c", senderId = "x", body = body, createdAt = "2026-12-23T04:00:00Z")
        val list = listOf(msg(3, "Newest"), msg(2, "Loved"), msg(1, "Above"))
        rule.mainClock.autoAdvance = false
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.porch.app.ui.chats.LocalListGrowth provides growth) {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.width(360.dp).height(400.dp), reverseLayout = true) {
                    items(list.size, key = { list[it].id }) { i ->
                        androidx.compose.foundation.layout.Box(Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null,
                            placementSpec = if (growth.busy) null else androidx.compose.animation.core.tween(180))) {
                            MessageBubble(list[i], false, true, true, null, null, false, null, null,
                                if (on && list[i].id == 2L) listOf(com.porch.app.data.MessageReaction(2, "me", "love")) else emptyList(),
                                onLongPress = {}, onReply = {}, onOpenReactions = {}, onOpenSender = {}, onOpenProfile = {})
                        }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(500)
        fun top(t: String) = rule.onNodeWithText(t).getUnclippedBoundsInRoot().top.value
        val gap = top("Loved") - top("Above"); val start = top("Loved"); val foot = top("Newest")
        for (shown in listOf(true, false)) {
            var before = top("Loved"); var steps = 0
            rule.runOnUiThread { on = shown }
            repeat(40) {
                rule.mainClock.advanceTimeByFrame()
                val now = top("Loved")
                assertEquals("frame $it", gap, now - top("Above"), 0.6f)
                assertEquals(foot, top("Newest"), 0.6f)
                assertTrue("jumped ${before - now} in frame $it", kotlin.math.abs(before - now) < 7f)
                if (before != now) steps++
                before = now
            }
            assertTrue("moved in $steps steps", steps > 5)
            assertEquals(if (shown) start - 20f else start, before, 0.6f)
        }
    }
}
