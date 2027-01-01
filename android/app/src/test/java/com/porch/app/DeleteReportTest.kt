package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.porch.app.ui.settings.DeleteReport
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Deleting a resolved report asks first, and Cancel changes nothing. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class DeleteReportTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() { fakeApp(); Fake.signIn() }

    @Test fun itAsksFirst() {
        var gone = 0
        rule.setContent { com.porch.app.ui.theme.PorchTheme { Column { DeleteReport(1) { gone++ } } } }
        rule.onNodeWithText("Delete for good").performClick()
        rule.onNodeWithText("Delete this report for good?").assertIsDisplayed()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/shots/delete-report.png")
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Delete this report for good?").assertDoesNotExist()
        assertEquals(0, gone)
    }
}
