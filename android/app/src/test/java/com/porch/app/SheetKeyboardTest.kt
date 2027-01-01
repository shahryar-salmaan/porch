package com.porch.app

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.porch.app.ui.components.sheetHeight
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

    /** "Comments" or "Comments · 3": the number is there before the comments are. */
    private fun title() = rule.onNode(androidx.compose.ui.test.hasText("Comments", substring = true))
    private fun SemanticsNodeInteraction.box() = fetchSemanticsNode().boundsInWindow

    /** Phones with three buttons (48dp), with the thin line, and with nothing there. */
    @Test fun comments() {
        fakeApp(); Fake.signIn()
        rule.setContent { PorchTheme(theme = "dark") { Box(Modifier.fillMaxSize()) { CommentsSheet(Fake.posts[1], {}, {}) } } }
        rule.waitForIdle()
        for (buttons in listOf(96, 48, 0)) {
            phone(buttons, 0)
            val tall = windows().last().height
            val title = title().box().top
            assertTrue("title under the clock: $title", title >= clock)
            assertTrue("box under the buttons", rule.onNodeWithText("Add a comment…").box().bottom <= tall - buttons)
            for (keyboard in listOf(620, 700)) {
                phone(buttons, keyboard)
                val box = rule.onNodeWithText("Add a comment…").box(); val now = title().box()
                println("SHEET buttons=$buttons keyboard=$keyboard tall=$tall title=${now.top} (was $title) box=${box.top}..${box.bottom} keyboard at ${tall - keyboard}")
                assertTrue("the box is behind the keyboard: ${box.bottom} > ${tall - keyboard}", box.bottom <= tall - keyboard)
                assertTrue("nothing empty between them", box.bottom > tall - keyboard - 60)
                assertTrue("title under the clock: ${now.top}", now.top >= clock)
            }
        }
    }

    /** It comes up and stays: never past its place and back (the owner's video, 1 Jan 2027). */
    @Test fun straightUp() {
        fakeApp(); Fake.signIn(); rule.mainClock.autoAdvance = false
        rule.setContent { PorchTheme(theme = "dark") { Box(Modifier.fillMaxSize()) { CommentsSheet(Fake.posts[1], {}, {}) } } }
        val seen = ArrayList<Float>()
        repeat(90) { rule.mainClock.advanceTimeByFrame(); runCatching { title().box().top }.onSuccess { seen += it } }
        while (seen.isNotEmpty() && seen.first() == 0f) seen.removeAt(0)   // not laid out yet
        assertTrue("never seen moving: $seen", seen.first() > seen.last() + 100)
        assertTrue("went past its place: $seen", seen.min() >= seen.last() - 1f)
    }

    private fun opened(onDismiss: () -> Unit = {}) {
        fakeApp(); Fake.signIn()
        rule.setContent { PorchTheme(theme = "dark") { Box(Modifier.fillMaxSize()) { CommentsSheet(Fake.posts[1], onDismiss, {}) } } }
        rule.waitForIdle(); phone(48, 0);
    }

    /** With the keyboard the sheet goes up by exactly as much, in the very same picture, and stops under the clock; for Material it never changes (1 Jan 2027: it jumped under the clock and back). */
    @Test fun nothingJumps() {
        opened()
        val title = title().box().top
        fun sheet() = rule.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.PaneTitle)).fetchSemanticsNode().let { it.size.height to it.positionInWindow.y }
        val stands = sheet(); val free = (windows().last().height * com.porch.app.ui.components.FREE_ABOVE).toInt()
        rule.mainClock.autoAdvance = false
        for (keyboard in listOf(40, 200, 420, 610, 690, 700, 700, 700, 500, 200, 0, 0)) {
            phone(48, keyboard)
            val up = minOf(maxOf(0, keyboard - 48), free - clock)
            repeat(4) { rule.mainClock.advanceTimeByFrame(); val now = title().box().top; assertTrue("at $keyboard the title is at $now, not ${title - up}", kotlin.math.abs(now - (title - up)) < 2f) }
            assertTrue("the sheet changed from $stands to ${sheet()} at $keyboard", sheet() == stands)
        }
    }

    /** Two thirds at first, with the box in sight; sliding up covers the screen, a little and it falls back, pulling down closes it. */
    @Test fun likeInstagram() {
        var closed = 0; opened { closed++ }
        val tall = windows().last().height; val title = title().box().top
        assertTrue("it starts at $title of $tall", title > tall * 0.33f && title < tall * 0.42f)
        assertTrue("the box isn't in sight", rule.onNodeWithText("Add a comment…").box().bottom <= tall - 48)
        fun slide(by: Float, slowly: Boolean = false) { title().performTouchInput { swipe(center, center.copy(y = center.y + by), if (slowly) 1500 else 200) }; rule.waitForIdle() }
        slide(-tall * 0.1f, slowly = true); assertTrue("it should fall back: ${title().box().top}", title().box().top == title)
        slide(-tall * 0.2f); val full = title().box().top
        assertTrue("it should cover the screen: $full", full >= clock && full < tall * 0.15f); assertTrue(closed == 0)
        assertTrue(rule.onNodeWithText("Add a comment…").box().bottom <= tall - 48)
        slide(tall * 0.5f); assertTrue("pulling down didn't close it", closed == 1)
    }

    @Test fun besideItCloses() {
        var closed = 0; opened { closed++ }
        rule.onNode(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.PaneTitle)).performTouchInput { click(androidx.compose.ui.geometry.Offset(width / 2f, height * 0.1f)) }
        rule.waitForIdle(); assertTrue(closed == 1)
    }

    @Test fun whereItRests() {
        val at = { free: Float, speed: Float -> com.porch.app.ui.components.restsAt(free, 300f, speed) }
        org.junit.Assert.assertEquals(listOf(0f, 300f, 0f, 300f), listOf(at(100f, 0f), at(250f, 0f), at(290f, -900f), at(20f, 900f)))
    }

    /** A card with many choices shows its last one too, not only what fits in half the screen. */
    @Test fun allOfIt() {
        rule.setContent { PorchTheme(theme = "dark") { Box(Modifier.fillMaxSize()) { com.porch.app.ui.components.ModalBottomSheet({}) { androidx.compose.foundation.layout.Column {
            androidx.compose.material3.Text("Top"); androidx.compose.foundation.layout.Spacer(Modifier.sheetHeight(0.6f)); androidx.compose.material3.Text("End") } } } } }
        rule.waitForIdle(); phone(48, 0)
        assertTrue("the end is off the screen", rule.onNodeWithText("End").box().bottom <= windows().last().height - 48)
    }

    /** Lower sheets: a short one goes up with the keyboard, a long one (emojis, a search) stops under the clock; both keep their height. */
    private fun lower(content: @androidx.compose.runtime.Composable () -> Unit, long: Boolean) {
        rule.setContent { PorchTheme(theme = "dark") { Box(Modifier.fillMaxSize()) {
            com.porch.app.ui.components.ModalBottomSheet({}, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) { content() }
        } } }
        rule.waitForIdle(); phone(48, 0)
        val tall = windows().last().height; val top = rule.onNodeWithText("Top").box().top
        for (keyboard in listOf(300, 620, 700)) {
            phone(48, keyboard)
            val end = rule.onNodeWithText("End").box().bottom; val now = rule.onNodeWithText("Top").box().top
            println("LOWER long=$long keyboard=$keyboard top=$now (was $top) end=$end keyboard at ${tall - keyboard}")
            assertTrue("behind the keyboard: $end", end <= tall - keyboard)
            assertTrue("nothing empty between them: $end", end > tall - keyboard - 60)
            if (long) assertTrue("under the clock: $now", now >= clock) else assertTrue("it goes up by the keyboard: $now, $top", kotlin.math.abs(top - now - (keyboard - 48)) < 2)
        }
        phone(48, 0)
        assertTrue("back where it was", rule.onNodeWithText("Top").box().top == top)
    }

    @Test fun shortSheet() = lower({ androidx.compose.material3.Text("Top"); androidx.compose.material3.Text("End") }, long = false)

    @Test fun longSheet() = lower({ androidx.compose.foundation.layout.Column(Modifier.sheetHeight(0.88f)) { androidx.compose.material3.Text("Top"); androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)); androidx.compose.material3.Text("End") } }, long = true)
}
