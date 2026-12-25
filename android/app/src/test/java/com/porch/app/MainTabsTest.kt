package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.porch.app.ui.MainTabs
import com.porch.app.ui.MainTabsPager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sliding between the main tabs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MainTabsTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private lateinit var tabs: MainTabs
    private var taps = 0
    private var row = 0

    private fun start() {
        rule.setContent {
            val pager = rememberPagerState { 5 }
            val scope = rememberCoroutineScope()
            tabs = androidx.compose.runtime.remember { MainTabs(pager, scope) }
            MainTabsPager(tabs) { n ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    val at = rememberScrollState()
                    row = at.value
                    Row(Modifier.fillMaxWidth().testTag("row$n").horizontalScroll(at)) { repeat(8) { Box(Modifier.size(80.dp).background(Color.Red)) } }
                    Text("page $n", Modifier.fillMaxWidth().height(200.dp).testTag("page$n").clickable { taps++ })
                    Box(Modifier.size(2000.dp))
                }
            }
        }
        rule.waitForIdle()
    }
    private fun at() = rule.runOnIdle { assertEquals(0f, tabs.pager.currentPageOffsetFraction, 0.001f); tabs.pager.currentPage }

    @Test fun slidesToTheNextTabAndBack() {
        start()
        rule.onNodeWithTag("page0").performTouchInput { swipeLeft() }; assertEquals(1, at())
        rule.onNodeWithTag("page1").performTouchInput { swipeLeft() }; assertEquals(2, at())
        rule.onNodeWithTag("page2").performTouchInput { swipeRight() }; assertEquals(1, at())
        rule.onNodeWithTag("page1").performClick(); assertEquals(1, taps)   // the next press works at once
        rule.onNodeWithTag("page1").performTouchInput { swipeUp() }; assertEquals("scrolling down stays here", 1, at())
    }

    @Test fun nothingBeforeTheFirstOrAfterTheLast() {
        start()
        rule.onNodeWithTag("page0").performTouchInput { swipeRight() }; assertEquals(0, at())
        rule.runOnIdle { tabs.go(4) }; assertEquals(4, at())
        rule.onNodeWithTag("page4").performTouchInput { swipeLeft() }; assertEquals(4, at())
    }

    @Test fun aRowKeepsItsOwnSlide() {
        start()
        rule.onNodeWithTag("row0").performTouchInput { swipeLeft(durationMillis = 60) }
        assertEquals("the row moved to its end, not the tab", 0, at())
        rule.runOnIdle { assertTrue(row > 0) }
        repeat(3) { if (at() == 0) rule.onNodeWithTag("row0").performTouchInput { swipeLeft(durationMillis = 60) } }
        assertEquals("at its end already, the slide goes to the tabs", 1, at())
    }

    @Test fun backGoesHome() {
        start()
        rule.runOnIdle { tabs.go(3) }; assertEquals(3, at())
        rule.onNodeWithText("page 3").assertExists()
        rule.runOnIdle { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(0, at())
    }
}
