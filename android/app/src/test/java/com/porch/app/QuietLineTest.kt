package com.porch.app

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.porch.app.data.AppState
import com.porch.app.ui.settings.QuietLine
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
}
