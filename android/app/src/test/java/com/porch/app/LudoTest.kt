package com.porch.app

import com.porch.app.ui.apps.Ludo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LudoTest {
    private val two = listOf(0, 2)

    @Test fun theTrackGoesRoundTheBoard() {
        assertEquals(52, Ludo.track.size)
        assertEquals(52, Ludo.track.toSet().size)
        // each step is to a neighbouring square (diagonal at the four inner corners, as on a real board)
        (Ludo.track + Ludo.track.first()).zipWithNext().forEach { (a, b) ->
            assertEquals("$a -> $b", 1, maxOf(kotlin.math.abs(a.first - b.first), kotlin.math.abs(a.second - b.second)))
        }
        // each seat's last track square is next to the start of its home column
        for (seat in 0..3) {
            val last = Ludo.track[(seat * 13 + 50) % 52]; val first = Ludo.homeColumn(seat).first()
            assertEquals(1, kotlin.math.abs(last.first - first.first) + kotlin.math.abs(last.second - first.second))
        }
    }

    @Test fun aSixBringsAPieceOut() {
        val p = List(8) { -1 }
        assertEquals(emptyList<Int>(), Ludo.movable(p, 0, 5))
        assertEquals(listOf(0, 1, 2, 3), Ludo.movable(p, 0, 6))
        val r = Ludo.move(p, two, 0, 0, 6)
        assertEquals(0, r.pieces[0]); assertTrue(r.again)
    }

    @Test fun capturesButNotOnSafeSquares() {
        // red on its square 5 (global 5); yellow from its 29 by 2 lands on 31 = global 5
        val p = listOf(5, -1, -1, -1, 29, -1, -1, -1)
        val r = Ludo.move(p, two, 1, 0, 2)
        assertEquals(-1, r.pieces[0]); assertTrue(r.captured); assertTrue(r.again)
        // global 8 is a star
        val q = listOf(8, -1, -1, -1, 31, -1, -1, -1)
        val s = Ludo.move(q, two, 1, 0, 3)
        assertEquals(8, s.pieces[0]); assertFalse(s.captured); assertFalse(s.again)
    }

    @Test fun exactRollHomeAndWinning() {
        val p = listOf(-1, -1, -1, -1, 54, 56, 56, 56)
        assertEquals(emptyList<Int>(), Ludo.movable(p, 1, 3))
        val r = Ludo.move(p, two, 1, 0, 2)
        assertTrue(r.won)
    }

    @Test fun thePhonePrefersACapture() {
        val p = listOf(5, -1, -1, -1, 29, 10, -1, -1)
        assertEquals(0, Ludo.pick(p, two, 1, 2))
    }
}
