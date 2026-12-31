package com.porch.app

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.data.AppState
import com.porch.app.ui.components.MessagePlaces
import com.porch.app.ui.components.MessagesHere
import com.porch.app.data.Sending
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The chat heads window shrinks into the heads, and whole-screen things show Porch's messages themselves. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class WindowMoveTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theWindowShrinksIntoTheHeads() {
        val shown = MutableTransitionState(true)
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFFCFD8DC))) {
                FloatingChatFrame(shown, {}, 76.dp, { Offset(740f, 500f) }) {
                    Column(Modifier.fillMaxSize().background(Color(0xFF17324D)).padding(24.dp)) { repeat(20) { Text("Message number $it", Modifier.padding(8.dp), color = Color.White) } }
                }
            }
        }
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { shown.targetState = false }
        rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame()
        for (n in 1..5) { rule.mainClock.advanceTimeBy(32); rule.onRoot().captureRoboImage("build/shots/window-closing-$n.png") }
        rule.mainClock.advanceTimeBy(200)
        assertTrue(shown.isIdle && !shown.currentState)
    }

    /** Opened from a head: the chat grows out of it, not an empty sheet with the chat fading in on it. */
    @Test fun theChatGrowsOutOfTheHead() {
        val grown = androidx.compose.runtime.mutableFloatStateOf(0f)
        rule.setContent {
            Box(Modifier.fillMaxSize().background(Color.White)) {
                FloatingChatFrame(MutableTransitionState(true), {}, 76.dp, { Offset(740f, 500f) }, sheetUp = true, grown = { grown.floatValue }) { Box(Modifier.fillMaxSize().background(Color.Red)) }
            }
        }
        fun red() = rule.onRoot().captureToImage().toPixelMap().let { p -> (0 until p.width step 8).sumOf { x -> (0 until p.height step 8).count { y -> p[x, y].run { red > 0.9f && green < 0.1f } } } }
        val sizes = listOf(0f, 0.6f, 0.8f, 1f).map { rule.runOnUiThread { grown.floatValue = it }; rule.waitForIdle(); red() }
        assertTrue("$sizes", sizes[0] == 0 && sizes.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun aMessageShowsOverWhatCoversTheScreen() {
        var open by mutableStateOf(true)
        rule.setContent { Box(Modifier.fillMaxSize()) { if (open) MessagesHere() } }
        rule.waitForIdle()
        assertEquals(false, MessagePlaces.none)
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { AppState.toast("Couldn't share it") }
        rule.mainClock.advanceTimeBy(600)
        rule.onNodeWithText("Couldn't share it").assertIsDisplayed()
        // closed while it is up: the screen underneath shows it on
        var told: String? = null
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { told = AppState.messages.first() }
        rule.runOnUiThread { open = false }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        job.cancel()
        assertEquals(true, MessagePlaces.none); assertEquals("Couldn't share it", told)
    }

    @Test fun aStorySaysWhyItWasntShared() =
        assertTrue(Sending.trouble(IllegalStateException("file_too_big")).startsWith("This video is still too big"))
}
