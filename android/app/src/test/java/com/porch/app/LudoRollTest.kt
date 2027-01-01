package com.porch.app

import com.porch.app.data.LudoGame
import com.porch.app.ui.apps.olderThan
import com.porch.app.ui.apps.rolledSince
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The other player's dice must tumble here too (26 Dec 2026): when is there a new roll of theirs? I am 0, they are 1. */
class LudoRollTest {
    private fun g(turn: Int, dice: Int?, last: Int?, by: Int?, moves: Int, at: String = "2026-12-26T15:00:00+00:00") =
        LudoGame("g", listOf("me", "them"), listOf(0, 2), List(8) { 0 }, turn, dice, last, by, moves = moves, updatedAt = at)
    private val theirTurn = g(1, null, 2, 0, 10)   // I rolled 2 and moved

    @Test fun theyRolled() {
        assertEquals(1, rolledSince(theirTurn, g(1, 4, 4, 1, 10)))          // rolled, has to choose
        assertEquals(1, rolledSince(theirTurn, g(0, null, 4, 1, 11)))       // rolled and moved before we looked
        assertEquals(1, rolledSince(theirTurn, g(0, null, 4, 1, 10)))       // rolled, nothing could move
        assertEquals(1, rolledSince(g(1, 6, 6, 1, 10), g(1, 6, 6, 1, 11)))  // moved a 6 and rolled another
        assertEquals(1, rolledSince(g(1, 6, 6, 1, 10), g(0, null, 3, 1, 11)))
    }
    @Test fun nothingNew() {
        assertNull(rolledSince(theirTurn, theirTurn))
        assertNull(rolledSince(g(1, 4, 4, 1, 10), g(1, 4, 4, 1, 10)))
        assertNull(rolledSince(g(1, 4, 4, 1, 10), g(0, null, 4, 1, 11)))    // only moved: seen rolling already
        assertNull(rolledSince(g(0, null, 4, 1, 11), g(0, null, 4, 1, 11)))
        assertNull(rolledSince(g(0, null, null, null, 0), g(0, null, null, null, 0)))
    }
    @Test fun lateAnswersAreLeftOut() {
        val late = g(0, null, 4, 1, 9, "2026-12-26T14:59:58.5+00:00")
        assertTrue(olderThan(late, theirTurn)); assertFalse(olderThan(theirTurn, late)); assertFalse(olderThan(theirTurn, theirTurn))
    }
}
