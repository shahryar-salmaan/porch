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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Changing 4 players to 2 left Yellow's pieces in Green's yard (26 Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class LudoYardTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyColourStandsInItsOwnYard() {
        var players by mutableStateOf(4)
        rule.mainClock.autoAdvance = false   // the board breathes all the time
        rule.setContent { Box(Modifier.size(300.dp)) { LudoBoard(Ludo.seatsFor(players), List(4 * players) { -1 }, emptySet()) { _, _ -> } } }
        rule.mainClock.advanceTimeBy(1000)
        for (n in listOf(2, 3, 4, 2)) {
            rule.runOnIdle { players = n }; rule.waitForIdle(); rule.mainClock.advanceTimeBy(1000)
            val names = listOf("Red", "Green", "Yellow", "Blue")
            for (seat in Ludo.seatsFor(n)) for (k in 0..3) {
                val b = rule.onNodeWithContentDescription("${names[seat]} piece ${k + 1}").getUnclippedBoundsInRoot()
                val (x, y) = Ludo.yard(seat)
                val cx = (b.left + b.right).value / 2 / 20; val cy = (b.top + b.bottom).value / 2 / 20   // 15 squares on 300 dp
                assertTrue("$n players: ${names[seat]} ${k + 1} at $cx,$cy", cx > x && cx < x + 6 && cy > y && cy < y + 6)
            }
        }
    }

    /** The owner's wish (27 Dec 2026): whatever your colour is, it sits at the bottom, nearest to you. */
    @Test fun yourColourSitsAtTheBottom() {
        for (mine in 0..3) {
            assertEquals(3, Ludo.placeOf(mine, mine))
            for (seat in 0..3) assertEquals(seat, Ludo.seatAt(Ludo.placeOf(seat, mine), mine))
            // the same order around the table, or the pieces would run the wrong way
            for (seat in 0..3) assertEquals((Ludo.placeOf(seat, mine) + 1) % 4, Ludo.placeOf((seat + 1) % 4, mine))
            // a piece of one colour and one of another on the same square of the rules are on the same square of the picture
            for (a in 0..3) for (b in 0..3) for (i in 0..50) for (j in 0..50) if (Ludo.global(a, i) == Ludo.global(b, j))
                assertEquals(Ludo.spot(Ludo.placeOf(a, mine), 0, i), Ludo.spot(Ludo.placeOf(b, mine), 0, j))
        }
        for (seat in 0..3) assertEquals(seat, Ludo.placeOf(seat, null))
    }
    @Test fun redTurned() = turned("ludo-turned-red", 0)
    @Test fun yellowTurned() = turned("ludo-turned-yellow", 2)
    private fun turned(name: String, mine: Int) = shot(name, dark = true) {
        Box(Modifier.size(390.dp)) { LudoBoard(listOf(0, 1, 2, 3), listOf(-1, -1, 0, 4) + listOf(-1, -1, -1, 9) + listOf(5, -1, -1, 53) + listOf(-1, 20, -1, -1), emptySet(), mine) { _, _ -> } }
    }
}
