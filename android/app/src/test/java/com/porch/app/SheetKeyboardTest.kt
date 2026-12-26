package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.porch.app.ui.components.ModalBottomSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** A sheet stands on the keyboard from the first moment, also while it is still coming up. */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-mdpi", application = android.app.Application::class)
class SheetKeyboardTest {
    @get:Rule val rule = createComposeRule()

    private fun open(tall: Dp) {
        rule.setContent { ModalBottomSheet({}, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { Box(Modifier.testTag("in").fillMaxWidth().height(tall)) } }
    }
    private fun keyboard(px: Int) {
        rule.runOnUiThread {
            val decor = ShadowDialog.getLatestDialog().window!!.decorView
            ViewCompat.dispatchApplyWindowInsets(decor, WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, px)).build())
        }
    }
    private fun box() = rule.onNodeWithTag("in").getBoundsInRoot()

    @Test fun `it goes up exactly as far as the keyboard`() {
        open(200.dp); rule.waitForIdle()
        val before = box().top
        keyboard(300); rule.waitForIdle()
        assertEquals(before.value - 300, box().top.value, 1f)
        keyboard(0); rule.waitForIdle()
        assertEquals(before.value, box().top.value, 1f)
    }

    @Test fun `while still coming up it is not left behind`() {
        rule.mainClock.autoAdvance = false
        open(200.dp); repeat(8) { rule.mainClock.advanceTimeByFrame() }
        val before = box().top
        keyboard(300); rule.mainClock.advanceTimeByFrame()
        assertTrue("${box().top} after $before", box().top.value <= before.value - 299)
    }

    @Test fun `a long one keeps its top on the screen`() {
        open(2000.dp); rule.waitForIdle()
        keyboard(300); rule.waitForIdle()
        assertTrue("${box()}", box().top.value >= 0 && box().bottom.value <= 844 - 299)
    }
}
