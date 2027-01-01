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

    @Test fun howSomeoneChanged() {
        val h = com.porch.app.data.TestHistory(com.porch.app.data.Personality.parse(File("src/main/assets/personality.json").readText()), brain, eq)
        assertEquals(listOf(38, 25, 19, 44), h.parts("personality", "INFP-62-75-81-56").map { it.percent })
        assertEquals(listOf(80, 100, 60, 80), h.parts("brain", "4-5-3-4").map { it.percent }); assertEquals("4/5", h.parts("brain", "4-5-3-4")[0].says)
        assertEquals(listOf(72, 88, 60, 90, 75), h.parts("feelings", "72-88-60-90-75").map { it.percent })
        assertEquals("More Outgoing (+17)", h.change("personality", "INFP-62-75-81-56", "ENFP-55-75-81-56"))
        assertEquals("More Quiet (+13)", h.change("personality", "INFP-62-75-81-56", "INFP-75-75-81-56"))
        assertEquals("Almost the same", h.change("personality", "INFP-62-75-81-56", "INFP-64-75-81-56"))
        assertEquals(listOf("2 more right", "1 fewer right", "As many right"), listOf("5-5-4-4", "3-5-3-4", "5-4-3-4").map { h.change("brain", "4-5-3-4", it) })
        assertEquals("${eq.parts[2].name} +12", h.change("feelings", "72-88-60-90-75", "72-88-72-90-70"))
        assertEquals("", h.change("feelings", "72-88-60-90-75", "nonsense"))
        // the badges of the results
        assertEquals(listOf("test_infp", "test_brain_15", "test_feelings_care"), h.badges(com.porch.app.data.ProfileDetails("a", personality = "INFP-62-75-81-56", brain = "4-5-3-4", feelings = "72-88-60-90-75")).map { it.icon })
        assertEquals(listOf("test_brain_0"), h.badges(com.porch.app.data.ProfileDetails("a", brain = "1-0-2-0")).map { it.icon })
        assertEquals(emptyList<Any>(), h.badges(null))
        val star = com.porch.app.ui.components.badgeArt("star")
        (com.porch.app.data.Personality.parse(File("src/main/assets/personality.json").readText()).types.keys.map { "test_${it.lowercase()}" } + brain.levels.map { "test_brain_${it[0]}" } + eq.parts.map { "test_feelings_${it.key}" })
            .forEach { org.junit.Assert.assertTrue(it, com.porch.app.ui.components.badgeArt(it) != star) }
    }
}
