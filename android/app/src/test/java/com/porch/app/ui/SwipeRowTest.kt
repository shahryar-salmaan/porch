package com.porch.app.ui.apps

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Wallet entries and tasks: a swiped row always ends open, closed or gone, and Delete is a real button. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class SwipeRowTest {
    @get:Rule val rule = createComposeRule()
    private val deleted = mutableListOf<String>()
    private var opened = 0
    private var done = 0

    @Before fun rows() = rule.setContent {
        Column {
            for (n in listOf("Tea", "Rice")) SwipeRow(Modifier.testTag(n), onDelete = { deleted += n }, onDone = { done++ }) {
                Text(n, Modifier.fillMaxWidth().height(56.dp).clickable { opened++ })
            }
        }
    }

    /** Slowly, [part] of the width; negative is left. */
    private fun swipe(row: String, part: Float) = rule.onNodeWithTag(row).performTouchInput {
        val step = width * part / 12
        down(Offset(width * if (part < 0) 0.9f else 0.1f, height / 2f))
        repeat(12) { moveBy(Offset(step, 0f), 40) }
        advanceEventTime(300); move(); up()
    }.also { rule.waitForIdle() }
    private fun left(row: String) = rule.onNodeWithText(row, useUnmergedTree = true).getUnclippedBoundsInRoot().left.value

    @Test fun `a short swipe shows Delete and a tap on it deletes`() {
        swipe("Tea", -0.3f)
        assertEquals("rests open", -112f, left("Tea"), 1f)
        assertEquals(emptyList<String>(), deleted)
        rule.onNodeWithText("Delete", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertEquals(listOf("Tea"), deleted)
    }

    @Test fun `a long swipe deletes once`() {
        swipe("Tea", -0.7f)
        assertEquals(listOf("Tea"), deleted)
    }

    @Test fun `an open row closes by a tap, by swiping back, or when another opens`() {
        swipe("Tea", -0.3f)
        rule.onNodeWithTag("Tea").performTouchInput { down(Offset(20f, height / 2f)); up() }
        rule.waitForIdle()
        assertEquals(0f, left("Tea"), 1f)
        assertEquals("the tap only closed it", 0, opened)
        swipe("Tea", -0.3f); swipe("Tea", 0.25f)
        assertEquals(0f, left("Tea"), 1f)
        swipe("Tea", -0.3f); swipe("Rice", -0.3f)
        assertEquals(0f, left("Tea"), 1f)
        assertEquals(-112f, left("Rice"), 1f)
        assertEquals(emptyList<String>(), deleted)
    }

    @Test fun `a tiny swipe closes again and a right swipe does the good thing`() {
        swipe("Tea", -0.08f)
        assertEquals(0f, left("Tea"), 1f)
        swipe("Tea", 0.6f)
        assertEquals(1, done)
        assertEquals(0f, left("Tea"), 1f)
    }
}
