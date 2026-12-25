package com.porch.app

import com.porch.app.ui.apps.Chess
import com.porch.app.ui.apps.GameSound
import com.porch.app.ui.apps.boardSound
import com.porch.app.ui.apps.chessSound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameSoundTest {
    private fun play(moves: String): Pair<Chess.Pos, Chess.Pos> {
        val list = moves.split(' ').runningFold(Chess.parse(Chess.START)) { p, m -> Chess.playUci(p, m)!! }
        return list[list.size - 2] to list.last()
    }

    @Test fun boards() {
        assertNull(boardSound("tictactoe", null, "x........"))           // the board you open
        assertNull(boardSound("tictactoe", "x........", "x........"))
        assertNull(boardSound("tictactoe", "x........", "........."))   // a new game
        assertEquals(GameSound.Mark, boardSound("tictactoe", "x........", "x...o...."))
        assertEquals(GameSound.Drop, boardSound("four", ".".repeat(42), ".".repeat(41) + "x"))
    }

    @Test fun chess() {
        val start = Chess.parse(Chess.START)
        assertNull(chessSound(null, start))
        assertNull(chessSound(start, start))
        play("e2e4").let { (a, b) -> assertEquals(GameSound.Move, chessSound(a, b)) }
        play("e2e4 d7d5 e4d5").let { (a, b) -> assertEquals(GameSound.Take, chessSound(a, b)) }
        play("e2e4 f7f6 d1h5").let { (a, b) -> assertEquals(GameSound.Check, chessSound(a, b)) }
        play("f2f3 e7e5 g2g4 d8h4").let { (a, b) -> assertEquals(GameSound.Move, chessSound(a, b)) }   // checkmate: the end has its own
    }
}
