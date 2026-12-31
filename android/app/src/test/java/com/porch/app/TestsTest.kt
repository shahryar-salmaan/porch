package com.porch.app

import com.porch.app.data.Brain
import com.porch.app.data.Feelings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** The same examples as the website's test (tests/tests.test.mjs). */
class TestsTest {
    private val brain = Brain.parse(File("src/main/assets/brain.json").readText())
    private val eq = Feelings.parse(File("src/main/assets/feelings.json").readText())

    @Test fun theBrainTest() {
        val p = brain.pick { 0.0 }
        val q = p.map { brain.bank[it] }
        assertEquals(listOf(20, "pattern", "number", 2, "logic"), listOf(p.size, q[0].kind, q[1].kind, q[4].level, q[19].kind))
        assertEquals("5-5-5-5", brain.resultOf(p, q.map { it.right }))
        assertEquals("2-2-1-1", brain.resultOf(p, q.mapIndexed { i, x -> if (i < 6) x.right else -1 }))
        assertEquals(listOf("Puzzle master", 16, "Warming up", "Brilliant mind"),
            listOf(brain.read("4-5-3-4")!!.name, brain.read("4-5-3-4")!!.right, brain.read("0-0-0-0")!!.name, brain.read("5-5-5-3")!!.name))
        listOf("", null, "4-5-3", "4-5-3-6").forEach { assertNull(brain.read(it)) }
    }

    @Test fun theEqTest() {
        val best = eq.questions.map { q -> if (q.options.isNotEmpty()) q.options.indexOfFirst { it.points == 4 } else if (q.against) 0 else 4 }
        assertEquals("100-100-100-100-100", eq.resultOf(best))
        assertEquals("75-75-75-100-75", eq.resultOf(best.mapIndexed { i, a -> if (eq.questions[i].part == "care" || eq.questions[i].options.isNotEmpty()) a else 2 }))
        assertNull(eq.resultOf(best.drop(1)))
        assertEquals(listOf("Warm heart", "Clear mirror"), listOf(eq.read("72-88-60-90-75")!!.best.title, eq.read("50-50-50-50-50")!!.best.title))
        listOf("", null, "72-88-60-90", "72-88-60-90-101").forEach { assertNull(eq.read(it)) }
    }
}
