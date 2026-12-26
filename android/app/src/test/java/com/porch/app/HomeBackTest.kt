package com.porch.app

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.porch.app.ui.home.HomeBack
import com.porch.app.ui.home.LEAVE_WAIT
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** The back button on Home: to the top first, then "Tap back again to exit". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HomeBackTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private var here by mutableStateOf(true)
    private var top by mutableStateOf(true)
    private var ups = 0
    private var left = 0

    @Before fun start() {
        rule.mainClock.autoAdvance = false
        rule.setContent { BackHandler { left++ }; HomeBack(here, top) { ups++ } }   // the outer one stands for Android closing the app
        pass(100)
    }
    private fun pass(ms: Long) { rule.waitForIdle(); rule.mainClock.advanceTimeBy(ms); rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(100) }

    @Test fun asksOnceThenLeaves() {
        back(); assertEquals(0, left); assertEquals("Tap back again to exit", ShadowToast.getTextOfLatestToast())
        back(); assertEquals(1, left); assertEquals(0, ups)
    }

    @Test fun aLateSecondPressAsksAgain() {
        back(); pass(LEAVE_WAIT + 200)
        back(); assertEquals(0, left)
        back(); assertEquals(1, left)
    }

    @Test fun furtherDownItGoesUpFirst() {
        top = false; pass(100)
        back(); assertEquals(1, ups); assertEquals(0, left)
        top = true; pass(100)
        back(); assertEquals("asks at the top", 0, left)
        back(); assertEquals(1, left)
    }

    @Test fun scrollingAfterTheFirstPressForgetsIt() {
        back(); top = false; pass(100); top = true; pass(100)
        back(); assertEquals(0, left)
    }

    @Test fun stepsAsideWhenSomethingIsOpenOverHome() {
        top = false; here = false; pass(100)
        back(); assertEquals(0, ups); assertEquals(1, left)
    }
}
