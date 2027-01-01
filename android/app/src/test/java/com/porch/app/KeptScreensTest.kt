package com.porch.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The chat heads window: going between two people must not build a chat again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class KeptScreensTest {
    @get:Rule val rule = createComposeRule()

    @Test fun keepsTheOnesUsedLast() {
        assertEquals(listOf("a", "b"), keepScreen(listOf("a"), "b"))
        assertEquals(listOf("b", "a"), keepScreen(listOf("a", "b"), "a"))
        assertEquals(listOf("b", "c", "d", "e"), keepScreen(listOf("a", "b", "c", "d"), "e"))
    }

    /** Like Messenger's: no movement on the way back, only on the way in. */
    @Test fun backToTheListIsAtOnce() {
        assertEquals(true, leaves("a", BubbleActivity.LIST)); assertEquals(false, leaves(BubbleActivity.LIST, "a")); assertEquals(false, leaves("a", "b"))
    }

    @Test fun goingBackToAChatDoesNotBuildItAgain() {
        val kept = mutableStateListOf("a")
        var current by mutableStateOf("a")
        val built = HashMap<String, Int>()
        val lives = HashMap<String, Lifecycle>()
        rule.setContent {
            KeptScreens(kept, current, windowOpen = true, windowSettled = true) { id, _ ->
                lives[id] = LocalLifecycleOwner.current.lifecycle
                DisposableEffect(Unit) { built.merge(id, 1, Int::plus); onDispose { } }
                Text("chat $id")
            }
        }
        fun show(id: String) { rule.runOnIdle { val n = keepScreen(kept, id); kept.clear(); kept.addAll(n); current = id }; rule.waitForIdle() }
        rule.onNodeWithText("chat a").assertIsDisplayed()
        show("b")
        rule.onNodeWithText("chat b").assertIsDisplayed()
        // the other person's chat is asleep: it takes no live updates and marks nothing as read
        assertEquals(Lifecycle.State.CREATED, lives["a"]!!.currentState)
        assertEquals(Lifecycle.State.RESUMED, lives["b"]!!.currentState)
        show("a"); show("b"); show("a")
        rule.onNodeWithText("chat a").assertIsDisplayed()
        assertEquals(Lifecycle.State.RESUMED, lives["a"]!!.currentState)
        assertEquals(mapOf("a" to 1, "b" to 1), built.toMap())
    }

    @Test fun closingAndOpeningTheWindowKeepsTheChat() {
        val shown = androidx.compose.animation.core.MutableTransitionState(true)
        var built = 0
        rule.setContent {
            FloatingChatFrame(shown, {}, headAt = { androidx.compose.ui.geometry.Offset(600f, 300f) }) { DisposableEffect(Unit) { built++; onDispose { } }; Text("hello") }
        }
        rule.onNodeWithText("hello").assertIsDisplayed()
        rule.runOnIdle { shown.targetState = false }; rule.waitForIdle()
        assertEquals(true, shown.isIdle && !shown.currentState)
        rule.runOnIdle { shown.targetState = true }; rule.waitForIdle()
        assertEquals(1, built)
    }

    /** The top bar still takes taps (the handle lies over it), and dragging it down closes the window. */
    @Test fun theTopBarTakesTapsAndDragsTheWindowAway() {
        var taps = 0; var closed = 0
        rule.setContent {
            FloatingChatFrame(androidx.compose.animation.core.MutableTransitionState(true), { closed++ }) {
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxWidth().height(56.dp).testTag("bar").clickable { taps++ }) { Text("name") }
            }
        }
        rule.onNodeWithTag("bar").performTouchInput { click(androidx.compose.ui.geometry.Offset(centerX, 12f)) }
        assertEquals(1, taps)
        rule.onNodeWithTag("bar").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(0f, 60.dp.toPx())) }
        assertEquals(0, closed)
        rule.onNodeWithTag("bar").performTouchInput { swipe(center, center + androidx.compose.ui.geometry.Offset(0f, 260.dp.toPx())) }
        rule.waitForIdle()
        assertEquals(1, closed); assertEquals(1, taps)
    }
}
