package com.porch.app

import com.porch.app.data.PollView
import org.junit.Assert.assertEquals
import org.junit.Test

class PollViewTest {
    @Test fun percentagesAddUpTo100() {
        assertEquals(listOf(34, 33, 33), PollView(counts = listOf(1, 1, 1), total = 3).percents())
        assertEquals(listOf(67, 33), PollView(counts = listOf(2, 1), total = 3).percents())
        assertEquals(listOf(0, 0), PollView(counts = listOf(0, 0)).percents())
    }

    @Test fun localVoteMovesAddsAndTakesBack() {
        val a = PollView(counts = listOf(1, 0), total = 1).votedLocally(1)
        assertEquals(listOf(1, 1), a.counts); assertEquals(2, a.total); assertEquals(1, a.mine)
        val b = a.votedLocally(0)
        assertEquals(listOf(2, 0), b.counts); assertEquals(2, b.total)
        val c = b.votedLocally(null)
        assertEquals(listOf(1, 0), c.counts); assertEquals(1, c.total); assertEquals(null, c.mine)
    }

    @Test fun pickSeveralTicksAndUnticks() {
        val p = PollView(counts = listOf(0, 0, 0), total = 0, multi = true)
        val a = p.tappedLocally(0).tappedLocally(2)
        assertEquals(listOf(1, 0, 1), a.counts); assertEquals(1, a.total); assertEquals(setOf(0, 2), a.chosen)
        assertEquals(listOf(100, 0, 100), a.percents())
        val b = a.tappedLocally(0).tappedLocally(2)
        assertEquals(listOf(0, 0, 0), b.counts); assertEquals(0, b.total); assertEquals(emptySet<Int>(), b.chosen)
    }
}
