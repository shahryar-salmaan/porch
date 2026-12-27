package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.porch.app.data.VerifyQueueItem
import com.porch.app.ui.settings.RequestCard
import com.porch.app.ui.settings.TopPeopleBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Decline" and "Month" were broken in two on an ordinary phone (26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h2400dp-420dpi")
class OneLineButtonsTest {
    @get:Rule val rule = createComposeRule()
    private val sizes = listOf(1f, 1.15f, 1.5f)
    private fun box(word: String, i: Int) = rule.onAllNodes(hasText(word))[i].fetchSemanticsNode().boundsInRoot
    private fun show(what: @androidx.compose.runtime.Composable () -> Unit) = rule.setContent { com.porch.app.ui.theme.PorchTheme { Column { sizes.forEach { big ->
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, big)) { Column(Modifier.padding(16.dp)) { what() } }
    } } } }

    @Test fun decline() {
        show { RequestCard(VerifyQueueItem(9, "creator", "I draw comics", username = "mim", displayName = "Mim Akter"), true, false, {}, {}, {}, {}) }
        sizes.indices.forEach { assertEquals("letters ${sizes[it]}", box("Approve", it).height, box("Decline", it).height, 1f) }
        assertEquals("side by side", box("Approve", 0).top, box("Decline", 0).top, 1f)
        assertTrue("side by side with slightly bigger letters", box("Approve", 1).top == box("Decline", 1).top)
    }

    @Test fun month() {
        show { TopPeopleBody("time", {}, 30, {}, emptyList(), emptyList(), null, {}) }
        sizes.indices.forEach { assertEquals("letters ${sizes[it]}", box("Day", it).height, box("Month", it).height, 1f) }
        listOf("Day" to "All", "Time" to "Posts").forEach { (a, b) -> assertEquals("side by side", box(a, 0).top, box(b, 0).top, 1f) }   // two rows: what, and how long
    }
}
