package com.porch.app

import com.porch.app.data.initialsOf
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same examples as tests/initials.test.mjs. */
class NamesTest {
    @Test fun letters() = listOf("Nadia 🔥 Rahman" to "NR", "🌸 Riya" to "R", "আরিফ হোসেন" to "আহ", "🔥" to "🔥", "  " to "?", "𝓝ora" to "𝓝").forEach { (name, letters) -> assertEquals(letters, initialsOf(name)) }
}
