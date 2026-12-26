package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import com.porch.app.data.RecentCall
import com.porch.app.ui.chats.RecentCallsList
import com.porch.app.ui.chats.groupCalls
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class RecentCallsTest {
    private fun c(id: Long, chat: String, mine: Boolean, seconds: Int?, name: String = chat) =
        RecentCall(id, chat, java.time.Instant.now().minusSeconds((10 - id) * 9000).toString(), mine, seconds != null, seconds, "p$chat", displayName = name)

    @Test fun oneRowForCallsRightAfterEachOther() {   // the website's examples: tests/recent-calls.test.mjs
        val rows = groupCalls(listOf(c(9, "a", false, null), c(8, "a", false, null), c(7, "a", true, 60), c(6, "a", true, 30), c(5, "b", true, null), c(4, "a", false, null)))
        assertEquals(listOf(Triple(9L, 2, 0), Triple(7L, 2, 90), Triple(5L, 1, 0), Triple(4L, 1, 0)), rows.map { Triple(it.call.id, it.times, it.seconds) })
        assertEquals(0, groupCalls(emptyList()).size)
    }

    @Test fun picture() = listOf(false, true).forEach { dark -> shot("recent-calls", dark) { Column {
        RecentCallsList(groupCalls(listOf(c(9, "a", false, null, "Nadia Rahman"), c(8, "a", false, null, "Nadia Rahman"), c(7, "b", true, 1152, "Tanvir Ahmed"), c(6, "d", true, null, "Riya Das"), c(5, "a", false, 43, "Nadia Rahman"))), onOpenChat = {}, onCall = {})
    } } }
}
