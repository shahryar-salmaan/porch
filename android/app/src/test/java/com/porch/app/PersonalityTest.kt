package com.porch.app

import com.porch.app.data.Personality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** The same examples as the website's test (tests/personality.test.mjs). */
class PersonalityTest {
    private val all = Personality.parse(File("src/main/assets/personality.json").readText())
    private fun towards(letters: String, yes: Int, no: Int) = all.questions.map { if (it.to in letters) yes else no }

    @Test fun counting() {
        assertEquals("ENTP-100-100-100-100", all.resultOf(towards("ENTP", 4, 0)))
        assertEquals("ISFJ-63-63-63-63", all.resultOf(towards("ISFJ", 3, 2)))
        assertEquals("INFP-50-50-50-50", all.resultOf(all.questions.map { 4 }))
        assertNull(all.resultOf(all.questions.drop(1).map { 4 }))
    }

    @Test fun reading() {
        val r = all.read("INFP-62-75-81-56")!!
        assertEquals(listOf("The Dreamer", "Quiet", 75), listOf(r.type.name, r.leans[0].says, r.leans[1].percent))
        listOf("", null, "XNFP-62-75-81-56", "INFP-40-75-81-56", "INFP-62-75-81").forEach { assertNull(all.read(it)) }
    }
}
