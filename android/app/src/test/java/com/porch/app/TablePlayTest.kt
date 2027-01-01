package com.porch.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.ui.apps.SoloTable
import com.porch.app.ui.theme.PorchTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Both new games played against the phone with real taps, until somebody has won and the end screen stands there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class TablePlayTest {
    @get:Rule val rule = createComposeRule()
    private val every = System.getenv("TABLE_FILM")?.toLongOrNull(); private var n = 0
    private fun has(m: SemanticsMatcher) = rule.onAllNodes(m, useUnmergedTree = false).fetchSemanticsNodes().isNotEmpty()
    private fun press(m: SemanticsMatcher): Boolean { if (!has(m)) return false; rule.onAllNodes(m).onFirst().performClick(); rule.waitForIdle(); return true }

    private fun play(kind: String, most: Int, tap: () -> Boolean) {
        fakeApp(); Fake.signIn()
        android.provider.Settings.Global.putFloat(org.robolectric.RuntimeEnvironment.getApplication().contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        rule.mainClock.autoAdvance = false
        rule.setContent { PorchTheme(theme = "dark") { Surface(color = MaterialTheme.colorScheme.background) { SoloTable(kind) {} } } }
        val filmed = if (every != null) 700 else 0; var steps = 0
        while (!has(hasText("See the board"))) {
            assertTrue("$kind never ended", steps++ < most)
            val ms = if (n < filmed) every!! else 200L
            rule.mainClock.advanceTimeBy(ms, ignoreFrameDuration = true); rule.waitForIdle()
            if (n < filmed) rule.onRoot().captureRoboImage("build/shots/$kind-film-%04d.png".format(n++))
            if (n >= filmed || steps % 12 == 0) tap()
        }
        assertTrue(press(hasText("Play again") and hasClickAction())); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        assertTrue("a new game starts", !has(hasText("See the board")))
    }

    @Test fun snakes() = play("snakes", 9000) { press(hasContentDescription("Roll the dice") and isEnabled()) }

    @Test fun cards() = play("cards", 9000) {
        press(hasText("Say “Last card!”"))
        (has(hasText("Choose a colour")) && press(hasText("Red", substring = false))) ||
            press(SemanticsMatcher("can be played") { it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { d -> d.endsWith("can be played") } == true }) ||
            press(hasContentDescription("Draw a card")) || press(hasText("Keep the card"))
    }
}
