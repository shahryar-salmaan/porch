package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.porch.app.data.MiniProfile
import com.porch.app.data.Story
import com.porch.app.data.StoryGroup
import com.porch.app.ui.home.StoryHearts
import com.porch.app.ui.home.StoryViewer
import com.porch.app.ui.home.cubeTurn
import com.porch.app.ui.home.firstUnseen
import com.porch.app.ui.home.heartGrown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The story viewer, touched like a person does (the owner asked for Instagram's, 26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class StoryViewerTest {
    @get:Rule val rule = createComposeRule()
    private var closed = 0

    @Before fun setUp() { fakeApp(); Fake.signIn(); rule.mainClock.autoAdvance = false }

    private fun open(bg: String = "#c2417c") {
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Box(Modifier.fillMaxSize().background(Color.White)) {
            StoryViewer(listOf(person(1, "Nadia Rahman", bg, "First words", "Second words"), person(2, "Tanvir Alam", "#335577", "Exam done")), 0, {}, { closed++ })
        } } }
        pass(900)
    }
    private fun pass(ms: Long) { rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }

    @Test fun tapsAndTime() {
        open()
        rule.onNodeWithText("First words").assertIsDisplayed().performTouchInput { click(Offset(right - 5f, centerY)) }
        pass(50); rule.onNodeWithText("Second words").assertIsDisplayed()
        pass(5200); pass(600)   // nobody touches it: the time runs out and the cube turns
        rule.onNodeWithText("Exam done").assertIsDisplayed()
        pass(5200); pass(500)
        assertEquals("the last one closes by itself, once", 1, closed)
    }

    @Test fun theCubeFollowsTheFinger() {
        open()
        val words = rule.onNodeWithText("First words")
        words.performTouchInput { down(center) }
        repeat(10) { words.performTouchInput { moveBy(Offset(-40f, 0f)) }; pass(16) }
        captureScreenRoboImage("build/shots/story-cube.png")
        repeat(8) { words.performTouchInput { moveBy(Offset(-40f, 0f)) }; pass(16) }
        words.performTouchInput { up() }
        pass(1000)
        rule.onNodeWithText("Exam done").assertIsDisplayed()
    }

    @Test fun holdingTheHeart() {
        open()
        val heart = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Like"))[0]
        heart.performTouchInput { down(center) }
        pass(400); repeat(90) { pass(16) }
        captureScreenRoboImage("build/shots/story-heart-held.png")
        heart.performTouchInput { up() }
        repeat(20) { pass(16) }
        captureScreenRoboImage("build/shots/story-heart-flies.png")
        rule.onNodeWithText("First words").assertIsDisplayed()   // the time stood still
    }

    @Test fun writing() {
        open()
        rule.onAllNodesWithText("Send message…")[0].performClick(); pass(600)
        rule.onNodeWithContentDescription("😂").assertIsDisplayed()
        captureScreenRoboImage("build/shots/story-write.png")
        pass(9000)
        rule.onNodeWithText("First words").assertExists()   // it waits while you write
    }

    /** In 1.0.224 nothing showed until the finger was lifted. */
    @Test fun theHeartGrowsUnderTheFinger() {
        open("#123a4a")
        val b = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Like"))[0]
        fun red(): Int { val f = java.io.File("build/shots/story-heart-now.png"); captureScreenRoboImage(f.path)
            val i = javax.imageio.ImageIO.read(f); var n = 0
            for (x in 0 until i.width step 9) for (y in 0 until i.height step 9) { val c = i.getRGB(x, y); if ((c shr 16 and 255) > (c shr 8 and 255) + 70) n++ }; return n }
        val before = red()
        b.performTouchInput { down(center) }; pass(900)
        val some = red(); captureScreenRoboImage("build/shots/story-heart-1.png")
        pass(2200)
        val full = red(); captureScreenRoboImage("build/shots/story-heart-2.png")
        assertTrue("it shows while holding: $before, $some, $full", some > before + 100 && full > some)
        b.performTouchInput { up() }; pass(180); captureScreenRoboImage("build/shots/story-heart-3.png")
        pass(500); captureScreenRoboImage("build/shots/story-heart-4.png"); pass(600); captureScreenRoboImage("build/shots/story-heart-5.png")
        pass(4000); assertTrue("and goes away: ${red()}", red() < before + 60)
    }

    @Test fun pulledDownItCloses() {
        open()
        val words = rule.onNodeWithText("First words")
        words.performTouchInput { down(center) }
        repeat(12) { words.performTouchInput { moveBy(Offset(0f, 45f)) }; pass(16) }
        captureScreenRoboImage("build/shots/story-pulled.png")
        words.performTouchInput { up() }; pass(500)
        assertEquals(1, closed)
    }
}

/** On its own: a screen test also reports errors other tests left behind in the background. */
class StoryNumbersTest {
    @Test fun numbers() {
        assertEquals(90f, cubeTurn(1f)); assertEquals(-45f, cubeTurn(-0.5f)); assertEquals(0f, cubeTurn(0f))
        assertEquals(0f, heartGrown(0)); assertEquals(1f, heartGrown(5000)); assertTrue(heartGrown(300) < heartGrown(700))
        val g = person(1, "N", "#000000", "a", "b", "c")
        assertEquals(1, firstUnseen(g.copy(seen = setOf(10L)))); assertEquals(0, firstUnseen(g.copy(seen = setOf(10L, 11L, 12L))))
        // the phone ticks slowly and softly first, then faster and stronger
        val (times, strong) = com.porch.app.ui.home.heartBuzz()
        val pauses = times.filterIndexed { i, _ -> i % 2 == 0 }; val ticks = strong.filterIndexed { i, _ -> i % 2 == 1 }
        assertEquals(0L, pauses.first()); assertEquals(pauses.drop(1).sortedDescending(), pauses.drop(1)); assertEquals(ticks.sorted(), ticks); assertTrue(pauses[1] > 5 * pauses.last()); assertTrue(ticks.first() in 90..110 && ticks.last() in 200..255)
        assertEquals(1f, com.porch.app.ui.home.glowGrown(2300), 0.001f); assertEquals(com.porch.app.ui.home.ring(0.25f), com.porch.app.ui.home.ring(3.25f))
        // hearts end: no frame is asked for once they are gone
        val h = StoryHearts(); h.burst(); assertTrue(h.frame(1000, 2f)); assertTrue(h.count > 0)
        assertTrue(!h.frame(9000, 2f)); assertTrue(!h.moving)
        h.hold(); h.frame(10_000, 2f); assertTrue(h.frame(13_000, 2f)); assertEquals(1f, h.grown); h.release(true); assertTrue(h.frame(13_016, 2f)); assertTrue(!h.frame(20_000, 2f))
    }
}

private fun person(n: Int, name: String, bg: String, vararg words: String) = StoryGroup(MiniProfile(id = "p$n", username = "u$n", displayName = name),
    words.mapIndexed { i, w -> Story(id = n * 10L + i, profileId = "p$n", textBody = w, bg = bg, audience = "everyone", createdAt = "2026-12-26T07:42:00+00:00") }, emptySet())
