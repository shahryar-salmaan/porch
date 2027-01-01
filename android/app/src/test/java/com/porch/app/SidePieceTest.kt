package com.porch.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bubble rests at a side, follows the finger, and closes over the cross. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class SidePieceTest {
    @get:Rule val rule = createComposeRule()
    private var side by mutableStateOf(Side(true, 0.24f))
    private var closed = 0
    private var held = 0

    private fun show() = rule.setContent { SidePiece(side, { side = it }, { held++ }, { closed++ }) { Box(Modifier.size(48.dp).testTag("it").clickable {}) } }
    /** Moves the finger from the piece to a place on the screen, in dp. */
    private fun dragTo(x: Float, y: Float) {
        val b = rule.onNodeWithTag("it").getUnclippedBoundsInRoot()
        val from = Offset((b.left.value + 24) * 3, (b.top.value + 24) * 3)
        rule.onRoot().performTouchInput { swipe(from, Offset(x * 3, y * 3), 400) }
        rule.waitForIdle()
    }

    @Test fun places() {
        val room = IntSize(1000, 2000); val size = IntSize(100, 100)
        assertEquals(Offset(900f, 480f), restAt(Side(true, 0.24f), room, size))
        assertEquals(Offset(0f, 1900f), restAt(Side(false, 1f), room, size))
        assertEquals(Side(false, 0.5f), sideFor(Offset(300f, 1050f), room, size))
        assertEquals(Side(true, 0f), sideFor(Offset(800f, 10f), room, size))
    }

    @Test fun goesToTheNearerSide() {
        show(); assertEquals(411f - 56, rule.onNodeWithTag("it").getUnclippedBoundsInRoot().left.value, 1f)
        dragTo(100f, 500f)
        assertFalse(side.right); assertEquals(1, held); assertEquals(0, closed)
        val b = rule.onNodeWithTag("it").getUnclippedBoundsInRoot()
        assertEquals(8f, b.left.value, 1f); assertEquals(476f, b.top.value, 6f)
    }

    @Test fun closesOverTheCross() { show(); dragTo(205f, 840f); assertEquals(1, closed) }
}
