package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.porch.app.data.MiniProfile
import com.porch.app.data.NotificationRow
import com.porch.app.data.VerificationRequest
import com.porch.app.ui.people.NotificationItem
import com.porch.app.ui.settings.VerificationBody
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Someone who had just been approved saw a staff member's picture and "Your badge was removed" (26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h1200dp-420dpi")
class VerifyAnswerTest {
    @get:Rule val rule = createComposeRule()
    private val t = "2026-12-26T07:42:00+00:00"

    @Test fun theAnswerComesFromPorch() {
        val n = NotificationRow(id = 1, kind = "verified", createdAt = t, actor = MiniProfile(id = "s", username = "staff", displayName = "Staff Person"))
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Column { NotificationItem(n, Modifier, {}, {}, {}) } } }
        rule.onNodeWithContentDescription("Porch").assertIsDisplayed()
        rule.onNodeWithContentDescription("Open profile of Staff Person", substring = true).assertDoesNotExist()
    }

    private fun approved(sure: Boolean) = rule.setContent { com.porch.app.ui.theme.PorchTheme { Column {
        VerificationBody("Mim", null, false, VerificationRequest(1, "creator", "approved", t), {}, { _, _, _ -> }, {}, removedForSure = sure)
    } } }

    @Test fun notSaidWhenOnlyThePhoneIsBehind() { approved(false); rule.onNodeWithText("Your badge was removed").assertDoesNotExist() }
    @Test fun saidWhenItReallyWas() { approved(true); rule.onNodeWithText("Your badge was removed").assertExists() }
}
