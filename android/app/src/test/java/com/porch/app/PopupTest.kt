package com.porch.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.porch.app.ui.apps.browser.BrowserOutside
import com.porch.app.ui.apps.browser.BrowserPanel
import com.porch.app.ui.apps.browser.PanelActs
import com.porch.app.ui.apps.browser.PanelLook
import com.porch.app.ui.apps.browser.Popup
import com.porch.app.ui.apps.browser.popupFate
import com.porch.app.ui.apps.browser.turnsIntoAd
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Pages that open others by themselves, the panel that is ready before it is needed, and the bubble outside Porch. */
@RunWith(RobolectricTestRunner::class)
class PopupTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun fate(to: String, link: String? = null, any: Boolean = false, ad: Boolean = false, again: Boolean = false) = popupFate(to, "www.films.com", link, any, ad, again)

    @Test fun windows() {
        assertEquals(Popup.Ask, fate("https://win-a-phone.xyz/1"))                                            // a tap anywhere on the page
        assertEquals(Popup.Ask, fate("https://win-a-phone.xyz/1", link = "https://www.films.com/play"))       // a link that opens something else
        assertEquals(Popup.Ask, fate("https://news.com/a", link = "https://news.com/a", again = true))        // one after the other
        assertEquals(Popup.Stop, fate("https://ads.com/x", link = "https://ads.com/x", ad = true))
        assertEquals(Popup.Show, fate("https://news.com/a", link = "https://news.com/b"))
        assertEquals(Popup.Show, fate("https://play.films.com/1"))
        assertEquals(Popup.Show, fate("https://accounts.google.com/o/oauth2"))
        assertEquals(Popup.Ask, fate("https://accounts.google.com.evil.xyz/"))
        assertEquals(Popup.Show, fate("https://news.com/a", any = true))
    }
    @Test fun thePageItself() {
        assertTrue(turnsIntoAd("https://win.xyz/", "films.com", null, 200))
        assertFalse(turnsIntoAd("https://win.xyz/", "films.com", null, 9_000))                    // no window was wanted lately
        assertFalse(turnsIntoAd("https://films.com/2", "films.com", null, 200))
        assertFalse(turnsIntoAd("https://news.com/2", "films.com", "https://news.com/2", 200))    // the link that was tapped
        assertFalse(turnsIntoAd("https://accounts.google.com/x", "films.com", null, 200))
    }
    @Test fun outside() {
        assertTrue(BrowserOutside.shows(porchInUse = false, windowUp = false, mine = true))
        assertFalse(BrowserOutside.shows(porchInUse = true, windowUp = false, mine = true))
        assertFalse(BrowserOutside.shows(porchInUse = false, windowUp = true, mine = true))
        assertFalse(BrowserOutside.shows(porchInUse = false, windowUp = false, mine = false))
    }

    @Test fun thePanel() {
        var open by mutableStateOf(false); var blocking by mutableStateOf(true); var loaded = 0; var under = 0; var home = 0
        val acts = PanelActs(back = {}, forward = {}, home = { home++ }, shield = {}, stopAds = { blocking = it }, reload = { loaded++ }, shareOut = {}, mark = {}, tool = {}, choose = {},
            newTab = {}, newPrivate = {}, marks = {}, history = {}, downloads = {}, settings = {})
        rule.setContent { Box(Modifier.fillMaxSize()) {
            androidx.compose.material3.TextButton({ under++ }, Modifier.fillMaxSize()) { com.porch.app.ui.components.Text("The page") }
            BrowserPanel(open, PanelLook(page = true, title = "Films", url = "https://films.com/", blocking = blocking), acts) { open = false }
        } }
        rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        rule.onNodeWithText("The page").performClick(); assertEquals(1, under)     // ready, but it takes no taps
        open = true; rule.waitForIdle()
        rule.onNodeWithContentDescription("Stop ads on this site").performClick(); rule.waitForIdle()
        assertFalse(blocking); assertTrue(open); assertEquals(0, loaded)           // the switch moves and the panel stays
        rule.onNodeWithText("Films").performTouchInput { swipeDown(endY = 1500f) }; rule.waitForIdle()
        assertFalse(open); assertEquals(1, loaded)
        rule.onNodeWithText("The page").performClick(); assertEquals(2, under)
        open = true; rule.waitForIdle(); rule.onNodeWithText("Start").performClick(); rule.waitForIdle()
        assertEquals(1, home); assertFalse(open); assertEquals(1, loaded)
    }
}
