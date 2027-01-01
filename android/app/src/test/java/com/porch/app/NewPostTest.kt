package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.data.AppState
import com.porch.app.data.FriendRow
import com.porch.app.ui.components.SheetBody
import com.porch.app.ui.home.ComposeScreen
import com.porch.app.ui.home.FEELINGS
import com.porch.app.ui.home.FeelingBody
import com.porch.app.ui.home.PostPieces
import com.porch.app.ui.home.feelingsFor
import com.porch.app.ui.home.nobodyFound
import com.porch.app.ui.home.withWhom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private fun friend(name: String, relation: String = "friends") = FriendRow(relation, id = name, username = name.lowercase(), displayName = name)

/** New post: a feeling in one tap, a poll that fits, and Post that says what is missing (the owner's video, 1 Jan 2027). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class NewPostTest {
    @get:Rule val rule = createComposeRule()

    @Test fun words() {
        assertEquals(24, FEELINGS.map { it.first }.distinct().size)
        assertEquals(listOf("sad"), feelingsFor(" SAD ").map { it.first }); assertEquals(FEELINGS, feelingsFor("")); assertTrue(feelingsFor("sleepy").isEmpty())
        assertEquals(listOf("", "Rina", "Rina and Sami", "Rina and 2 others"), listOf(emptyList(), listOf("Rina"), listOf("Rina", "Sami"), listOf("Rina", "Sami", "Tia")).map(::withWhom))
        assertEquals("Tia isn't your friend on Porch yet. Only friends can be picked.", nobodyFound("tia", listOf(friend("Tia", "outgoing"))))
        assertEquals("No friend called \"tia\". Only friends can be picked.", nobodyFound(" tia", emptyList()))
    }

    @Test fun aPollSaysWhatIsMissing() {
        fakeApp(); Fake.signIn(); val said = ArrayList<String>()
        val listen = CoroutineScope(Dispatchers.Unconfined + Job()).launch { AppState.messages.collect { said += it } }
        rule.setContent { com.porch.app.ui.theme.PorchTheme(theme = "dark") { ComposeScreen(null, {}) } }
        rule.onNodeWithContentDescription("Poll").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Ends in 1 day").assertExists(); rule.onNodeWithText("Pick several").assertExists()
        rule.onNodeWithText("Post").performClick(); rule.waitForIdle()
        assertEquals(listOf("Write your question above."), said)
        rule.onNode(androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasText("Ask a question…")).performTextInput("Where should we go this winter?"); rule.waitForIdle()
        rule.onNodeWithText("Post").performClick(); rule.waitForIdle()
        assertEquals("Fill in at least 2 choices.", said.last())
        rule.onRoot().captureRoboImage("build/shots/newpost-poll-dark.png")
        listen.cancel()
    }
}

/** Apart from the tests above: pictures make their own screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class NewPostShots {
    @Test fun pictures() {
        fakeApp(); Fake.signIn()
        shot("newpost-feeling", true) { Column(Modifier.padding(top = 24.dp)) { SheetBody("How are you feeling?", null, false) { FeelingBody("", {}) {} } } }
        shot("newpost-feeling-own", true) { SheetBody("How are you feeling?", null, false) { FeelingBody("ready for tea", {}) {} } }
        shot("newpost-pieces", true) { Column(Modifier.fillMaxWidth().padding(16.dp)) {
            PostPieces("happy 😊", "Dhanmondi Lake", listOf(friend("Rina"), friend("Sami"), friend("Tia")), {}, {}, {}, {}, {}, {}) } }
    }
}
