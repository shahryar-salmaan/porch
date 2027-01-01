package com.porch.app

import com.porch.app.data.MentionSuggestion
import com.porch.app.data.Mentioning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same examples as tests/mentioning.test.mjs. */
class MentioningTest {
    private fun p(id: String, user: String, name: String) = MentionSuggestion(id, user, name)
    private val people = listOf(p("a", "crisp", "Potato"), p("b", "ritz", "Ritz"), p("c", "notyours", "Ruby Roo"), p("d", "marit", "রুবি আক্তার"))

    @Test fun `what is being typed`() {
        for ((text, typed) in listOf("@" to "", "Hi @ru" to "ru", "(@ru" to "ru", "@রু" to "রু", "@crisp " to null, "me@mail" to null, "https://x.com/@ru" to null, "no" to null))
            assertEquals(text, typed, Mentioning.typing(text, text.length))
        assertEquals("ri", Mentioning.typing("Hi @ri there", 6))
    }

    @Test fun `who fits`() {
        fun ids(q: String) = Mentioning.fitting(q, people).joinToString("") { it.id }
        assertEquals("abcd", ids("")); assertEquals("bad", ids("RI")); assertEquals("c", ids("roo")); assertEquals("d", ids("রু")); assertEquals("", ids("zzz"))
    }

    @Test fun `who wrote last comes first`() = assertEquals("dbac", Mentioning.latelyFirst(people, listOf("x", "d", "b")).joinToString("") { it.id })

    @Test fun `a whole name`() {
        val known = setOf("ritz", "a.b_c")
        assertEquals(3, Mentioning.wholeBefore("Hi @Ritz", 8, known)); assertEquals(0, Mentioning.wholeBefore("@a.b_c there", 6, known))
        assertNull(Mentioning.wholeBefore("Hi @rit", 7, known)); assertNull(Mentioning.wholeBefore("@ritzy", 5, known)); assertNull(Mentioning.wholeBefore("@ritz ", 6, known))
    }
}
