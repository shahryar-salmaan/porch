package com.porch.app

import com.porch.app.data.NameRules
import com.porch.app.data.ReservedWord
import com.porch.app.data.ReservedWords
import com.porch.app.ui.settings.ReservedWordsBody
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-420dpi")
class NameRulesTest {
    private val today = LocalDate.of(2026, 12, 27)

    @Test fun words() {
        val r = NameRules(30, 2, 14, "2027-01-26T10:00:00+00:00", "2026-12-30T10:00:00+00:00")
        assertEquals("You can change your username again on 26 January 2027.", r.usernameWait(today))
        assertEquals("You can change your name again on 30 December.", r.nameWait(today))
        assertEquals("You can change your name again later today.", r.copy(nameFrom = "2026-12-27T10:00:00+00:00").nameWait(today))
        assertEquals("After a change, you can change it again in 30 days.", r.usernameNote)
        assertEquals("You can change it 2 times in 14 days.", r.nameNote)
        assertNull(NameRules().usernameWait(today)); assertEquals("", NameRules().usernameNote + NameRules().nameNote)
        assertEquals("admin1", ReservedWords.clean("Ad.min-1 "))
    }

    @Test fun list() = shot("reserved-words", true) {
        ReservedWordsBody(listOf("admin", "api", "bank", "bot", "help", "moderator", "official", "owner", "police", "settings", "staff", "support", "test").map { ReservedWord(it, usedBy = if (it == "test") listOf("test") else emptyList()) }
            + ReservedWord("porch", true) + ReservedWord("username", usedBy = listOf("username")), { _, _ -> }, {})
    }
}
