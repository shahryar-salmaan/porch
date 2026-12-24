package com.porch.app

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchSheet
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.random.Random

/** A sheet that is closed at an awkward moment must be gone, not lie over the screen unseen and swallow every tap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class StuckSheetTest {
    companion object {
        /** A test class before this one can leave an error behind (no server in tests); it would be blamed on the first test here. */
        @org.junit.BeforeClass @JvmStatic fun clean() { runCatching { kotlinx.coroutines.test.runTest { } } }
    }
    @get:Rule val rule = createComposeRule()

    @Test fun neverLeftUnseen() {
        var open by mutableStateOf(false)
        var tall by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            Box(Modifier.fillMaxSize())
            if (open) PorchSheet("Style", onDismiss = { open = false }) { Box(Modifier.testTag("body").fillMaxWidth().height(if (tall) 900.dp else 60.dp)) }
        }
        fun set(block: () -> Unit) = rule.runOnUiThread { block(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        fun wait(ms: Long) = rule.mainClock.advanceTimeBy(ms)
        val stuck = ArrayList<String>()
        for (seed in 0 until 40) {
            val r = Random(seed); val log = StringBuilder("$seed:")
            set { tall = r.nextBoolean(); open = true }
            wait(16)
            repeat(r.nextInt(1, 5)) {
                wait(r.nextLong(0, 380))
                if (!open) return@repeat
                val at = rule.onAllNodes(isDialog())
                if (at.fetchSemanticsNodes(false).isEmpty()) return@repeat
                runCatching {
                    when (r.nextInt(5)) {
                        0 -> { log.append(" size"); set { tall = !tall } }
                        1 -> { log.append(" scrim"); at.onFirst().performTouchInput { click(Offset(centerX, 60f)) } }
                        2 -> { log.append(" swipe"); at.onFirst().performTouchInput { swipe(Offset(centerX, height * 0.8f), Offset(centerX, height * 0.99f), r.nextLong(30, 200)) } }
                        3 -> { log.append(" drag"); at.onFirst().performTouchInput { down(Offset(centerX, height * 0.6f)); moveBy(Offset(0f, 300f)); moveBy(Offset(0f, 700f)); if (r.nextBoolean()) up() else cancel() } }
                        else -> { log.append(" handle"); at.onFirst().performTouchInput { click(Offset(centerX, height * 0.85f)) } }
                    }
                }
            }
            wait(2500)
            if (open) {
                val seen = rule.onAllNodes(hasTestTag("body")).fetchSemanticsNodes(false).any { it.boundsInRoot.height > 1f && it.boundsInRoot.top < it.root!!.size() }
                if (!seen) stuck += log.toString()
                set { open = false }; wait(300)
            }
        }
        assertEquals(emptyList<String>(), stuck)
    }

    /** Hidden with nobody told: the sheet's window would stay over everything. */
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Test fun aHiddenSheetIsClosed() {
        var open by mutableStateOf(true)
        lateinit var state: androidx.compose.material3.SheetState
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        rule.setContent {
            state = androidx.compose.material3.rememberModalBottomSheetState()
            scope = androidx.compose.runtime.rememberCoroutineScope()
            if (open) com.porch.app.ui.components.ModalBottomSheet({ open = false }, sheetState = state) { Box(Modifier.fillMaxWidth().height(200.dp)) }
        }
        rule.waitForIdle()
        assertEquals(true, open)
        rule.runOnIdle { scope.launch { state.hide() } }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        assertEquals(false, open)
    }

    /** The chat window opened again and closed before its first frame: it must still be put away. */
    @Test fun aWindowClosedBeforeItWasDrawnIsPutAway() {
        val shown = MutableTransitionState(false)
        var checks by androidx.compose.runtime.mutableIntStateOf(0)
        var away = 0
        rule.mainClock.autoAdvance = false
        rule.setContent { com.porch.app.WhenClosed(shown, checks) { away++ } }
        rule.mainClock.advanceTimeBy(1_000)
        away = 0
        rule.runOnUiThread { shown.targetState = true; shown.targetState = false; checks++; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(1, away)
    }

    private fun androidx.compose.ui.node.RootForTest.size() = semanticsOwner.rootSemanticsNode.size.height
}
