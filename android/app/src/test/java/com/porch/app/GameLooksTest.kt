package com.porch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.Board
import com.porch.app.ui.apps.GameLogic
import com.porch.app.ui.apps.GameTiles
import com.porch.app.ui.apps.fallMs
import com.porch.app.ui.apps.justPut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The games' new look (2 Jan 2027). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h1100dp-xhdpi", application = android.app.Application::class)
class GameLooksTest {
    @Test fun onlyAMoveIsDrawnByHand() {
        assertEquals(4, justPut("x........", "x...o....")); assertNull(justPut(null, "x........"))
        assertNull(justPut("x...o....", ".........")); assertNull(justPut("x........", "x........"))
        assertTrue(fallMs(5) in 300..600 && fallMs(0) < fallMs(5))
    }
    private val four = ".".repeat(14) + "...o..." + "..xxo.." + ".ooxx.." + "oxxoxo."
    private val won = ".".repeat(14) + "...oo.." + "..xxo.." + ".oxxxx." + "oxxoxo."
    @Test fun boards() { for (dark in listOf(true, false)) shot("games-boards", dark) { Column(Modifier.padding(12.dp)) {
        Board("tictactoe", "x.o.x..ox", {}, win = GameLogic.winLine("tictactoe", "x.o.x..ox")); Box(Modifier.padding(6.dp)); Board("four", four, {}, last = 17) } } }
    @Test fun wonFour() = shot("games-four-won", true) { Box(Modifier.fillMaxWidth().padding(12.dp)) { Board("four", won, null, last = 33, win = GameLogic.winLine("four", won)) } }
    @Test fun theEnd() {
        fakeApp(); Fake.signIn()
        val you = com.porch.app.ui.apps.EndSeat("You", null); val them = com.porch.app.ui.apps.EndSeat("Nadia", null)
        assertEquals("Nadia won", com.porch.app.ui.apps.endOf(you, them, false, false).title); assertEquals("Nadia", com.porch.app.ui.apps.endOf(you, them, false, true).seats.first().name)
        listOf(true, false, null).forEachIndexed { i, won -> shot("games-end-$i", true) { Box(Modifier.padding(20.dp)) {
            com.porch.app.ui.apps.GameOverCard(com.porch.app.ui.apps.endOf(you, them, won, false, when (won) { true -> 100L; false -> -100L; null -> null }), "Play again", false, {}, null, {}) {} } } }
    }
    @Test fun home() { for (dark in listOf(true, false)) shot("games-home", dark) { GameTiles {} } }
}
