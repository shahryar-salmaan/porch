package com.porch.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A sheet scrolls by itself. A second scrolling list inside it closes the whole app
 * (tapping badges in 1.0.234 did). This reads the code of every sheet, also of the pieces a sheet is made of.
 */
class SheetsScrollOnceTest {
    private val scrolls = Regex("""\bverticalScroll\(|\bLazyColumn\s*[({]|\bLazyVertical\w*Grid\(""")
    /** These open in a window of their own, not inside the sheet. */
    private fun ownWindow(name: String) = name.endsWith("Sheet") || name.endsWith("Dialog")

    private fun end(s: String, from: Int, open: Char, close: Char): Int {
        var depth = 0
        for (i in from until s.length) { if (s[i] == open) depth++ else if (s[i] == close && --depth == 0) return i }
        return s.length
    }

    /** What stands in the { } right after the ( ) that opens at [paren]. */
    private fun body(s: String, paren: Int): String {
        val after = end(s, paren, '(', ')')
        val brace = s.indexOf('{', after)
        val stop = Regex("""\n\s*\n|\n[a-z@/]""").find(s, minOf(after + 1, s.length))?.range?.first ?: s.length   // the next function
        return if (brace < 0 || brace > stop) s.substring(after, stop) else s.substring(after, end(s, brace, '{', '}'))
    }

    /** A sheet that opens from inside another one stands in its own window: left out here, looked at by itself. */
    private fun withoutInner(code: String): String {
        val inner = Regex("""(?<!fun )\b(?:PorchSheet|ModalBottomSheet)\(""").find(code) ?: return code
        val rest = body(code, inner.range.last)
        return code.substring(0, inner.range.first) + withoutInner(code.substring(minOf(code.length, end(code, inner.range.last, '(', ')') + rest.length)))
    }

    @Test fun nothingScrollsInsideASheetThatScrolls() {
        val files = File("src/main/java").walk().filter { it.extension == "kt" }.map { it.name to it.readText() }.toList()
        val pieces = HashMap<String, MutableList<String>>()
        files.forEach { (_, s) -> Regex("""\n(?:internal |private )?fun (?:\w+\.)?([A-Z]\w+)\(""").findAll(s).forEach { m ->
            pieces.getOrPut(m.groupValues[1]) { mutableListOf() } += withoutInner(body(s, m.range.last))
        } }
        fun finds(code: String, deep: Int, seen: MutableSet<String>): Boolean = scrolls.containsMatchIn(code) || (deep > 0 &&
            Regex("""\b([A-Z]\w+)\s*[({]""").findAll(code).map { it.groupValues[1] }.any { n -> !ownWindow(n) && seen.add(n) && pieces[n].orEmpty().any { finds(it, deep - 1, seen) } })
        var looked = 0
        val wrong = files.flatMap { (name, s) -> Regex("""(?<!fun )\bPorchSheet\(""").findAll(s).mapNotNull { m ->
            looked++
            val settings = s.substring(m.range.last, end(s, m.range.last, '(', ')'))
            if ("scroll = false" in settings || !finds(body(s, m.range.last), 2, mutableSetOf())) null else "$name:${s.substring(0, m.range.first).count { it == '\n' } + 1}"
        } }
        assertTrue("sheets found: $looked", looked > 40)
        assertEquals("a list that scrolls inside a sheet that scrolls", emptyList<String>(), wrong)
    }
}
