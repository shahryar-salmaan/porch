package com.porch.app

import com.porch.app.ui.apps.GameLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class GameLogicTest {
    @Test fun sameRulesAsTheDatabase() {
        assertEquals("x", GameLogic.result("tictactoe", "xxx.oo..."))
        assertEquals("draw", GameLogic.result("tictactoe", "xoxxoooxx"))
        assertEquals("o", GameLogic.result("four", ".".repeat(35) + "oooo..."))
        assertEquals("x", GameLogic.result("four", ".".repeat(7) + "...x..." + "..x...." + ".x....." + "x......" + ".".repeat(7)))
        assertNull(GameLogic.result("four", ".".repeat(39) + "xxx"))
    }

    @Test fun piecesDrop() {
        val b = GameLogic.play("four", GameLogic.empty("four"), 3, 'x')!!
        assertEquals(38, b.indexOf('x'))
        assertEquals(31, GameLogic.landing("four", b, 3))
    }

    @Test fun phoneTakesAWinAndBlocks() {
        // o can win at 2
        assertEquals(2, GameLogic.computerMove("tictactoe", "oo.xx....", 'o', Random(1)))
        // x threatens 5; o must block
        assertEquals(5, GameLogic.computerMove("tictactoe", "o..xx....", 'o', Random(1)))
    }

    @Test fun phoneNeverLosesItsWayIntoAStuckGame() {
        // a whole game phone vs phone always ends
        repeat(20) { seed ->
            var b = GameLogic.empty("four"); var p = 'x'
            while (GameLogic.result("four", b) == null) { b = GameLogic.play("four", b, GameLogic.computerMove("four", b, p, Random(seed)), p)!!; p = if (p == 'x') 'o' else 'x' }
        }
    }
}
