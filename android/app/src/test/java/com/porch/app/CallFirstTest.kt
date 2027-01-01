package com.porch.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.calls.Call
import com.porch.app.calls.CallFirst
import com.porch.app.calls.CallFirstDialog
import com.porch.app.calls.CallPhase
import com.porch.app.calls.Calls
import com.porch.app.data.CallPerson
import com.porch.app.ui.theme.PorchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Switching or signing out in a call asks first; it used to end the call without a word (26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
class CallFirstTest {
    @get:Rule val rule = createComposeRule()
    private var answer: Boolean? = null
    private val call = Call(null, "chat", CallPerson("n", "Nadia Rahman"), mine = true, phase = CallPhase.Talking)

    @Before fun before() { fakeApp(); answer = null }
    @After fun after() = Calls.pretend(null)
    private fun switch() { CoroutineScope(Dispatchers.Main.immediate).launch { answer = CallFirst.ready() } }

    @Test fun withoutACallNothingIsAsked() { Calls.pretend(null); switch(); assertEquals(true, answer) }

    @Test fun stayingKeepsTheCall() {
        Calls.pretend(call)
        rule.setContent { PorchTheme { CallFirstDialog() } }
        rule.runOnIdle { switch() }
        rule.onNodeWithText("Your call with Nadia Rahman will end if you do this now.").assertExists()
        assertEquals(null, answer)
        rule.onNodeWithText("Stay in call").performClick()
        rule.runOnIdle { assertEquals(false, answer); assertEquals(CallPhase.Talking, Calls.now.value?.phase) }
        rule.onNodeWithText("Stay in call").assertDoesNotExist()
    }

    @Test fun theyHangUpWhileItAsks() {
        Calls.pretend(call)
        rule.setContent { PorchTheme { CallFirstDialog() } }
        rule.runOnIdle { switch() }
        rule.runOnIdle { Calls.pretend(null) }
        rule.waitUntil(5000) { answer == true }
    }
}
