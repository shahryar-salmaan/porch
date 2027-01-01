package com.porch.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.porch.app.ui.apps.NoteEditor
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The cross beside a list item closed Porch when it was the last line (the owner's screenshot, 1 Jan 2027). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class NoteListTest {
    @get:Rule val rule = createComposeRule()
    @Before fun signIn() { fakeApp(); Fake.signIn() }
    private fun crosses() = rule.onAllNodesWithContentDescription("Remove item")

    @Test fun theOnlyLineCanBeRemoved() {
        rule.setContent { com.porch.app.ui.theme.PorchTheme { NoteEditor("only-line", kind = "list") {} } }
        rule.waitForIdle()
        crosses()[0].performClick(); rule.waitForIdle()
        rule.onNodeWithText("Title").assertIsDisplayed()
    }

    @Test fun linesGoOneByOneTickedOnesToo() {
        rule.setContent { com.porch.app.ui.theme.PorchTheme { NoteEditor("three-lines", kind = "list") {} } }
        rule.waitForIdle()
        for (w in listOf("milk", "rice")) { rule.onAllNodes(hasSetTextAction()).let { it[it.fetchSemanticsNodes().size - 1].performTextInput(w) }; rule.onNodeWithText("List item", useUnmergedTree = true).performClick(); rule.waitForIdle() }
        rule.onAllNodesWithContentDescription("Tick")[0].performClick(); rule.waitForIdle()
        while (crosses().fetchSemanticsNodes().isNotEmpty()) { crosses().let { it[it.fetchSemanticsNodes().size - 1].performClick() }; rule.waitForIdle() }
        rule.onNodeWithContentDescription("Undo").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Title").assertIsDisplayed()
    }
}
