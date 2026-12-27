package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.porch.app.data.VideoRef
import com.porch.app.ui.components.VideoCard
import com.porch.app.ui.components.VideoPlayer
import com.porch.app.ui.components.playingNow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Videos on posts play by themselves: which one, without sound, and only when wanted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h800dp-mdpi", application = android.app.Application::class)
class AutoPlayTest {
    @get:Rule val rule = createComposeRule()
    @Before fun ready() { fakeApp(); Fake.signIn(); playingNow = null }

    private lateinit var list: ScrollState
    private fun show(choice: String, auto: Boolean = true) {
        runBlocking { PorchApp.settings.setAutoPlay(choice) }
        rule.setContent {
            list = rememberScrollState()
            Column(Modifier.verticalScroll(list)) {
                for (n in listOf("one", "two")) {
                    Spacer(Modifier.height(300.dp))
                    VideoCard(VideoRef("a/$n.mp4", 9, 16, 9), null, auto = auto) { Box(Modifier.fillMaxWidth().height(300.dp)) }
                    Spacer(Modifier.height(500.dp))
                }
            }
        }
    }
    private val started = mutableListOf<String>()
    private fun settle(): VideoPlayer? {
        // what starts is noted at once: there is no internet here, so it ends again soon
        var last: VideoPlayer? = null
        for (i in 1..60) { rule.mainClock.advanceTimeBy(16); rule.runOnIdle { playingNow?.let { if (it !== last) { last = it; started += it.video.name } } } }
        return last
    }

    @Test fun theOneInTheMiddle() {
        show("always")
        val one = settle()!!
        assertEquals(listOf(true, true, 0f), listOf(one.auto, one.quiet, one.exo.volume))
        rule.runOnIdle { runBlocking { list.scrollTo(1100) } }
        settle()
        assertEquals(listOf("a/one.mp4", "a/two.mp4"), started)
    }
    @Test fun afterATapItIsTheirs() {
        show("always")
        val one = settle()!!
        rule.runOnIdle { one.mine(); one.hush(false); assertEquals(listOf(false, false, 1f), listOf(one.auto, one.quiet, one.exo.volume)) }
    }
    @Test fun never() { show("never"); assertNull(settle()) }
    @Test fun notInChats() { show("always", auto = false); assertNull(settle()) }
}
