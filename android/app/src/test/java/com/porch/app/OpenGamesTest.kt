package com.porch.app

import android.app.Application
import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.porch.app.ui.PendingLink
import com.porch.app.ui.apps.ChatGames
import com.porch.app.ui.theme.PorchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Games from a chat head: the little board pictures take the tap, and Play brings the app to the front. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h800dp-xxhdpi")
class OpenGamesTest {
    @get:Rule val rule = createComposeRule()

    @Test fun tappingTheMiddleOfAGamesPicturePicksIt() {
        rule.mainClock.autoAdvance = false // the Ludo picture moves for ever
        val picked = mutableListOf<String>()
        rule.setContent { PorchTheme { ChatGames("", true) { picked += it } } }
        rule.mainClock.advanceTimeBy(300)
        for (name in listOf("Ludo", "Chess", "Tic-tac-toe", "Four in a row")) {
            // the whole card is one button: 40dp in and down is the middle of its picture
            rule.onNodeWithText(name, substring = true).performTouchInput { down(Offset(40f * density, 40f * density)); up() }
            rule.mainClock.advanceTimeBy(300)
        }
        assertEquals(listOf("ludo", "chess", "tictactoe", "four"), picked)
    }

    @Test fun aLinkFromAnotherWindowOpensTheApp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        PendingLink.uri.value = null
        PendingLink.open(app, Uri.parse("porch://game/7"))
        val started = shadowOf(app).nextStartedActivity
        assertEquals(MainActivity::class.java.name, started.component?.className)
        assertEquals("porch://game/7", started.data.toString())
        assertNull(PendingLink.uri.value)
    }
}
