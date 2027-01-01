package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.porch.app.ui.chats.animateToMiddle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w400dp-h700dp-mdpi")
class JumpToTest {
    @get:Rule val compose = createComposeRule()

    @Test fun landsInTheMiddle() {
        val state = LazyListState()
        lateinit var scope: CoroutineScope
        compose.setContent {
            scope = rememberCoroutineScope()
            LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(top = 8.dp, bottom = 2.dp), reverseLayout = true) {
                items(200) { n -> Box(Modifier.fillMaxWidth().height(if (n == 150) 1500.dp else (40 + n % 5 * 30).dp)) }
            }
        }
        fun jump(n: Int) { compose.runOnIdle { scope.launch { state.animateToMiddle(n) } }; compose.waitForIdle() }
        fun row(n: Int) = state.layoutInfo.visibleItemsInfo.first { it.index == n }
        // far away, just above, on screen already, and back down
        for (n in listOf(60, 63, 64, 120, 30)) {
            jump(n)
            val info = state.layoutInfo
            val off = row(n).offset + row(n).size / 2 - (info.viewportStartOffset + info.viewportEndOffset) / 2
            assertTrue("row $n is $off from the middle", abs(off) <= 1)
        }
        // taller than the screen: its beginning (the top) is what you see
        jump(150)
        assertTrue(abs(row(150).offset + row(150).size - state.layoutInfo.viewportEndOffset) <= 1)
        // the newest can't go to the middle: the list ends there
        jump(0)
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
    }
}
