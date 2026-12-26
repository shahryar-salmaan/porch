package com.porch.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.porch.app.ui.settings.ReactionsEditorBody
import com.porch.app.ui.settings.moveReaction
import com.porch.app.ui.settings.putReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Customizing reacts is very hard sometimes" (26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class ReactionsEditorTest {
    @get:Rule val rule = createComposeRule()
    private var set by mutableStateOf(listOf("❤️", "😆", "😮", "😢", "😡", "✔️"))
    @Before fun app() { fakeApp(); Fake.signIn() }
    private fun open() = rule.setContent { com.porch.app.ui.theme.PorchTheme { androidx.compose.material3.Surface {
        ReactionsEditorBody(set, false, { set = it }, {}, Modifier.fillMaxSize()) } } }

    @Test fun picking() {
        val s = listOf("❤️", "😆", "😮")
        assertEquals(listOf("❤️", "🔥", "😮") to 1, putReaction(s, 1, "🔥"))
        assertEquals("already there: they change places", listOf("😮", "😆", "❤️") to 0, putReaction(s, 0, "😮"))
        assertEquals("nothing chosen: added", (s + "🔥") to null, putReaction(s, null, "🔥"))
        assertEquals("the + stays chosen while there is room", (s + "🔥") to 4, putReaction(s, 3, "🔥"))
        assertNull("full, and no place chosen", putReaction(s, null, "🔥", max = 3))
        assertEquals(listOf("😮", "❤️", "😆"), moveReaction(s, 2, 0))
    }

    @Test fun tapAPlaceThenAnEmoji() {
        open()
        rule.onNodeWithContentDescription("Reaction 2: 😆").performClick()
        rule.onNodeWithText("Now pick an emoji below").assertIsDisplayed()
        rule.onNodeWithContentDescription("Search emoji").performTextInput("fire")
        rule.waitForIdle()
        rule.onAllNodes(hasScrollToIndexAction())[0].performTouchInput { down(Offset(60f, 60f)); up() }
        rule.waitForIdle()
        assertEquals(6, set.size); assert(set[1] != "😆") { "$set" }
        rule.onNodeWithText("Remove").performClick()
        rule.waitForIdle(); assertEquals(5, set.size)
    }

    @Test fun holdAndDragMovesOne() {
        open()
        rule.onNodeWithContentDescription("Reaction 6: ✔️").performTouchInput { down(center); advanceEventTime(700); repeat(12) { moveBy(Offset(-width / 2f, 0f)) }; up() }
        rule.waitForIdle()
        assertEquals(listOf("✔️", "❤️", "😆", "😮", "😢", "😡"), set)
    }

    /** Your set stays in sight however far you look through the emojis. */
    @Test fun theSetStaysInSight() {
        open()
        rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(400)
        rule.onNodeWithContentDescription("Reaction 1: ❤️").assertIsDisplayed()
    }

    @Test fun looks() { shot("reactions-editor", true) { ReactionsEditorBody(set, false, {}, {}, Modifier.fillMaxSize()) } }
}
