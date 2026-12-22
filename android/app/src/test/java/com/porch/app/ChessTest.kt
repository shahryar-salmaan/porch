package com.porch.app

import com.porch.app.ui.apps.Chess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessTest {
    private fun perft(p: Chess.Pos, depth: Int): Long =
        if (depth == 0) 1 else Chess.legal(p).sumOf { perft(Chess.play(p, it), depth - 1) }

    @Test fun startPositionMoveCounts() {
        val p = Chess.parse(Chess.START)
        assertEquals(20L, perft(p, 1))
        assertEquals(400L, perft(p, 2))
        assertEquals(8902L, perft(p, 3))
    }

    // "Kiwipete": castling, en passant, promotions and pins all at once (published counts)
    @Test fun trickyPositionMoveCounts() {
        val p = Chess.parse("r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1")
        assertEquals(48L, perft(p, 1))
        assertEquals(2039L, perft(p, 2))
        assertEquals(97862L, perft(p, 3))
    }

    @Test fun endgamePositionMoveCounts() {
        val p = Chess.parse("8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1")
        assertEquals(14L, perft(p, 1))
        assertEquals(191L, perft(p, 2))
        assertEquals(2812L, perft(p, 3))
    }

    @Test fun fenRoundTrip() {
        assertEquals(Chess.START, Chess.parse(Chess.START).fen())
        val after = Chess.playUci(Chess.parse(Chess.START), "e2e4")!!
        assertEquals("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1", after.fen())
    }

    @Test fun checkmateStalemateAndIllegalMoves() {
        var p = Chess.parse(Chess.START)
        for (m in listOf("f2f3", "e7e5", "g2g4", "d8h4")) p = Chess.playUci(p, m)!!
        assertEquals("checkmate", Chess.result(p))
        assertEquals("stalemate", Chess.result(Chess.parse("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1")))
        assertNull(Chess.playUci(Chess.parse(Chess.START), "e2e5"))
        assertEquals("draw", Chess.result(Chess.parse("8/8/4k3/8/8/3K4/8/8 w - - 0 1")))
    }

    @Test fun phoneTakesAFreeQueenAndMates() {
        val p = Chess.parse("4k3/8/8/3q4/4R3/8/8/4K3 w - - 0 1")     // rook can't take, but there is a check...
        assertNotNull(Chess.bestMove(p, 2))
        val free = Chess.parse("4k3/8/8/3q4/8/8/3R4/4K3 w - - 0 1")
        assertEquals("d2d5", Chess.bestMove(free, 2)!!.uci())
        val mateInOne = Chess.parse("6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1")
        assertEquals("a1a8", Chess.bestMove(mateInOne, 2)!!.uci())
        assertTrue(Chess.legal(Chess.parse(Chess.START)).isNotEmpty())
    }
}
