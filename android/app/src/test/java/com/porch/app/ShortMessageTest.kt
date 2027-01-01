package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.ui.components.MainMessages
import com.porch.app.ui.components.MessagePill
import com.porch.app.ui.components.Sign
import com.porch.app.ui.components.signOf
import com.porch.app.ui.components.staysFor
import com.porch.app.ui.home.PostListModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The same examples as tests/short-sign.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ShortMessageTest {
    @get:Rule val rule = createComposeRule()

    @Test fun signs() {
        listOf("Posted", "Post deleted", "Copied", "Saved to your photos", "Pinned to profile", "Sent to Rina", "Added to your story", "Chat heads are on").forEach { assertEquals(it, Sign.Done, signOf(it)) }
        listOf("Couldn't save it. Please try again.", "Your story wasn't shared. Tap your picture on Home to try again.", "No internet", "That didn't work on this phone.").forEach { assertEquals(it, Sign.Trouble, signOf(it)) }
        listOf("Write your question above.", "You can attach up to 10 photos.", "Porch is slow right now").forEach { assertEquals(it, Sign.None, signOf(it)) }
        assertEquals(listOf(2400L, 4000L, 6500L, 6000L), listOf(staysFor("Posted", false), staysFor("x".repeat(40), false), staysFor("x".repeat(200), false), staysFor("Posted", true)))
    }

    @Test fun theNewestTakesThePlace() {
        var undone = 0
        rule.setContent { com.porch.app.ui.theme.PorchTheme { MainMessages(Modifier) } }; rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        fun on(ms: Long) = rule.mainClock.advanceTimeBy(ms)
        AppState.toast("Copied"); on(500); rule.onNodeWithText("Copied").assertIsDisplayed()
        AppState.toast("Post hidden", "Undo") { undone++ }; on(500)
        rule.onNodeWithText("Copied").assertDoesNotExist(); rule.onNodeWithText("Post hidden").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick(); rule.waitForIdle(); on(600)
        assertEquals(1, undone); rule.onNodeWithText("Post hidden").assertDoesNotExist()
        AppState.toast("Posted"); on(500); rule.onNodeWithText("Posted").assertIsDisplayed(); on(3000); on(600); rule.onNodeWithText("Posted").assertDoesNotExist()
    }

    @Test fun yourPostStandsFirst() {
        fakeApp(); Fake.signIn()
        val page = Fake.posts.take(2); val own = Fake.posts[0].copy(id = 9001, body = "Just now")
        val model = PostListModel { page }
        rule.waitUntil(5000) { rule.runOnIdle { model.loadedOnce } }
        rule.runOnIdle { model.putFirst(own); model.showPage(page) }
        assertEquals(listOf(9001L) + page.map { it.id }, model.posts.map { it.id })
        rule.runOnIdle { model.showPage(page + own) }   // For You has it further down: still once, still first
        assertEquals(listOf(9001L) + page.map { it.id }, model.posts.map { it.id })
        rule.runOnIdle { AppState.postsGone.tryEmit(9001) }; rule.waitForIdle()
        rule.runOnIdle { model.showPage(page) }
        assertEquals(page.map { it.id }, model.posts.map { it.id })
    }
}

/** Apart: pictures make their own screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ShortMessageShots {
    @Test fun pictures() = listOf(false, true).forEach { dark -> shot("short-messages", dark) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            MessagePill("Posted"); MessagePill("Post deleted"); MessagePill("Posted", "View"); MessagePill("Rafi snoozed for 30 days", "Undo")
            MessagePill("Couldn't save it. Please try again."); MessagePill("Write your question above.")
            MessagePill("Your story wasn't shared. Tap your picture on Home to try again.")
        }
    } }
}
