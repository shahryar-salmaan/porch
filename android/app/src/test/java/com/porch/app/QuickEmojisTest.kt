package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.porch.app.ui.home.QuickEmojiRow
import com.porch.app.ui.home.QuickEmojis
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The emojis above the comment box. The same examples as tests/quick-emojis.test.mjs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h200dp-420dpi")
class QuickEmojisTest {
    @Test fun shownUntilWordsAreWritten() =
        assertEquals(listOf(true, true, true, false, false, false), listOf("", "❤️🔥", " ! ", "a", "চা", "5").map(QuickEmojis::show))

    private fun add(t: String, from: Int, to: Int, e: String) = QuickEmojis.add(TextFieldValue(t, TextRange(from, to)), e).let { it.text to it.selection.end }
    @Test fun goesWhereTheCursorIs() {
        assertEquals("🔥" to 2, add("", 0, 0, "🔥"))
        assertEquals("!🔥!" to 3, add("!!", 1, 1, "🔥"))
        assertEquals("❤️!" to 2, add("🔥!", 0, 2, "❤️"))
        assertEquals("!".repeat(499) to 499, add("!".repeat(499), 499, 499, "🔥"))
    }

    @Test fun picture() = listOf(false, true).forEach { dark -> shot("quick-emojis", dark) { Column { QuickEmojiRow(TextFieldValue(""), true) {} } } }
}
