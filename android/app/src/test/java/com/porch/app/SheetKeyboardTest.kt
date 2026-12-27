package com.porch.app

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.porch.app.ui.home.CommentsSheet
import com.porch.app.ui.theme.PorchTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** With the keyboard up you see what you write, and the title isn't under the clock (27 Dec 2026: the box was behind the keyboard). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class SheetKeyboardTest {
    @get:Rule val rule = createComposeRule()
    private val clock = 60

    private fun windows(): List<View> {
        val g = Class.forName("android.view.WindowManagerGlobal")
        val f = g.getDeclaredField("mViews").apply { isAccessible = true }
        return (f.get(g.getMethod("getInstance").invoke(null)) as List<*>).map { it as View }
    }

    private fun phone(buttons: Int, keyboard: Int) {
        val all = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, clock, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, buttons))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
            .setVisible(WindowInsetsCompat.Type.ime(), keyboard > 0).build().toWindowInsets()!!
        rule.runOnUiThread { windows().forEach { it.dispatchApplyWindowInsets(android.view.WindowInsets(all)) } }
        rule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.box() = fetchSemanticsNode().boundsInWindow

    /** Phones with three buttons (48dp), with the thin line, and with nothing there. */
    @Test fun comments() {
        fakeApp(); Fake.signIn()
        rule.setContent { PorchTheme(theme = "dark") { Box(Modifier.fillMaxSize()) { CommentsSheet(Fake.posts[1], {}, {}) } } }
        rule.waitForIdle()
        for (buttons in listOf(96, 48, 0)) {
            phone(buttons, 0)
            val tall = windows().last().height
            val title = rule.onNodeWithText("Comments").box().top
            assertTrue("title under the clock: $title", title >= clock)
            assertTrue("box under the buttons", rule.onNodeWithText("Add a comment…").box().bottom <= tall - buttons)
            for (keyboard in listOf(620, 700)) {
                phone(buttons, keyboard)
                val box = rule.onNodeWithText("Add a comment…").box(); val now = rule.onNodeWithText("Comments").box()
                println("SHEET buttons=$buttons keyboard=$keyboard tall=$tall title=${now.top} (was $title) box=${box.top}..${box.bottom} keyboard at ${tall - keyboard}")
                assertTrue("the box is behind the keyboard: ${box.bottom} > ${tall - keyboard}", box.bottom <= tall - keyboard)
                assertTrue("nothing empty between them", box.bottom > tall - keyboard - 60)
                assertTrue("title under the clock: ${now.top}", now.top >= clock)
            }
        }
    }
}
