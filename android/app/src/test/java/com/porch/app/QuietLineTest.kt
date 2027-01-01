package com.porch.app

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.data.AppState
import com.porch.app.data.MyStatus
import com.porch.app.ui.settings.QuietLine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Do not disturb" above the chats goes the moment it is turned off, though the list around it isn't built again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuietLineTest {
    @get:Rule val rule = createComposeRule()

    @Test fun itFollowsYourStatusByItself() {
        fakeApp(); Fake.signIn()
        rule.setContent { com.porch.app.ui.theme.PorchTheme { QuietLine() } }
        rule.onNodeWithText("Turn off").assertDoesNotExist()
        rule.runOnIdle { AppState.showStatus("dnd") }
        rule.onNodeWithText("Turn off").assertExists()
        rule.runOnIdle { AppState.showStatus("auto") }
        rule.onNodeWithText("Turn off").assertDoesNotExist()
    }

    /** The line goes away with the tap, and its request goes on: it was stopped with the line, and "Do not disturb" came back (1 Jan 2027). */
    @Test fun turnOffReallyTurnsItOff() {
        fakeApp(); Fake.signIn()
        val usual = MyStatus.send; val news = MyStatus.news; val told = ArrayList<String>(); val answer = CompletableDeferred<Unit>()
        try {
            MyStatus.send = { s, _ -> answer.await(); told += s }; MyStatus.news = {}
            rule.setContent { com.porch.app.ui.theme.PorchTheme { QuietLine() } }
            rule.runOnIdle { AppState.showStatus("dnd") }
            rule.onNodeWithText("Turn off").performClick(); rule.waitForIdle()
            rule.onNodeWithText("Turn off").assertDoesNotExist()
            rule.runOnIdle { answer.complete(Unit) }; rule.waitForIdle()
            assertEquals(listOf("auto"), told); rule.onNodeWithText("Turn off").assertDoesNotExist()
        } finally { MyStatus.send = usual; MyStatus.news = news }
    }

    /** The same for the clock that ends it on time: it starts anew as soon as the status changes. */
    @Test fun aScreenThatLeavesDoesNotStopIt() = runBlocking {
        fakeApp(); Fake.signIn(); AppState.showStatus("dnd")
        val usual = MyStatus.send; val news = MyStatus.news; val told = ArrayList<String>(); val answer = CompletableDeferred<Unit>()
        try {
            MyStatus.send = { s, _ -> answer.await(); told += s }; MyStatus.news = {}
            val screen = launch(Dispatchers.Unconfined) { MyStatus.set("auto") }
            screen.cancel(); answer.complete(Unit); screen.join()
            assertEquals(listOf("auto"), told); assertEquals("auto", AppState.me?.active?.status)
        } finally { MyStatus.send = usual; MyStatus.news = news }
    }
}
