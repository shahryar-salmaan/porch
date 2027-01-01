package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.ui.apps.ShopPurchase
import com.porch.app.ui.theme.PorchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/** Buying takes a second tap in the same place, and a quick double tap never buys. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ShopBuyTest {
    @get:Rule val rule = createComposeRule()

    @Test fun `two taps, in one place`() {
        var bought = 0; var given = 0
        rule.setContent { PorchTheme { Column { ShopPurchase(220, busy = false, enough = true, buy = { bought++ }, give = { given++ }) } } }
        fun top(words: String) = rule.onNodeWithText(words).fetchSemanticsNode().boundsInWindow.top
        val buy = top("Buy for 220 coins"); val below = top("Give to a friend")
        rule.onNodeWithText("Buy for 220 coins").performClick(); rule.waitForIdle()
        assertEquals(buy, top("Yes, buy for 220 coins"), 1f); assertEquals(below, top("Not now"), 1f)
        rule.onNodeWithText("Not now").performClick(); rule.waitForIdle()
        assertEquals(0, bought + given)
        rule.onNodeWithText("Buy for 220 coins").performClick(); rule.waitForIdle()
        ShadowSystemClock.advanceBy(Duration.ofMillis(600))
        rule.onNodeWithText("Yes, buy for 220 coins").performClick(); rule.waitForIdle()
        assertEquals(1, bought)
        assertEquals(0, given)
    }
}
