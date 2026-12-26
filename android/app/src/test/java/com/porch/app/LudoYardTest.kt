package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.Ludo
import com.porch.app.ui.apps.LudoBoard
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Changing 4 players to 2 left Yellow's pieces in Green's yard (26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
class LudoYardTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyColourStandsInItsOwnYard() {
        var players by mutableStateOf(4)
        rule.mainClock.autoAdvance = false   // the board breathes all the time
        rule.setContent { Box(Modifier.size(300.dp)) { LudoBoard(Ludo.seatsFor(players), List(4 * players) { -1 }, emptySet()) { _, _ -> } } }
        rule.mainClock.advanceTimeBy(1000)
        for (n in listOf(2, 3, 4, 2)) {
            rule.runOnIdle { players = n }; rule.mainClock.advanceTimeBy(1000)
            val names = listOf("Red", "Green", "Yellow", "Blue")
            for (seat in Ludo.seatsFor(n)) for (k in 0..3) {
                val b = rule.onNodeWithContentDescription("${names[seat]} piece ${k + 1}").getUnclippedBoundsInRoot()
                val (x, y) = Ludo.yard(seat)
                val cx = (b.left + b.right).value / 2 / 20; val cy = (b.top + b.bottom).value / 2 / 20   // 15 squares on 300 dp
                assertTrue("$n players: ${names[seat]} ${k + 1} at $cx,$cy", cx > x && cx < x + 6 && cy > y && cy < y + 6)
            }
        }
    }
}
