package com.porch.app

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.ProfileButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Switch to this profile" stood on its button as "Switch to this" (2 Jan 2027). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xhdpi")
class ButtonWordsTest {
    @get:Rule val rule = createComposeRule()

    private fun check(letters: Float) {
        val words = "Switch to this profile"
        rule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, letters)) {
                com.porch.app.ui.theme.PorchTheme {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileButton(words, {}, Modifier.weight(1f), primary = true)
                        ProfileButton("Share", {}, Modifier.weight(1f))
                    }
                }
            }
        }
        val seen = mutableListOf<TextLayoutResult>()
        rule.onAllNodesWithText(words, useUnmergedTree = true).fetchSemanticsNodes().first().config[SemanticsActions.GetTextLayoutResult].action!!(seen)
        val it = seen.single()
        assertEquals(1, it.lineCount)
        assertFalse("its end is cut off", it.isLineEllipsized(0) || it.hasVisualOverflow)
        assertEquals(words.length, it.getLineEnd(0, visibleEnd = true))
    }

    @Test fun `long words fit on a small phone`() = check(1f)
    @Test fun `also with bigger letters`() = check(1.15f)
}
