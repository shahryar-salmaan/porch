package com.porch.app.data

// A crash report in a form people can look at and pass on. The website does the same (src/lib/crashText.js, same examples in both tests).

private val BUILD = Regex("r8-map-id-([0-9a-f]{16,})")
private const val CRASH = "Porch closed unexpectedly"

/** Without the long number of the build that stands in every line; it is said once at the end, it finds the place in the code. */
internal fun tidyCrash(text: String): String {
    val id = BUILD.find(text)?.groupValues?.get(1) ?: return text
    return text.replace(BUILD, "").trimEnd() + "\nBuild " + id.take(12)
}

/** The part everyone can read: what went wrong, without the lines of code. Null when it isn't a crash. */
internal fun crashInShort(text: String): String? =
    if (!text.startsWith(CRASH)) null else text.substringAfter("\n\n", "").lineSequence().first().removePrefix("Caused by: ").trim().ifEmpty { null }

/** What Copy and Share give away: the words and the phone, never who sent it. */
internal fun problemText(p: Problem): String = listOf(tidyCrash(p.body), if (p.body.startsWith(CRASH)) "" else p.device).filter { it.isNotBlank() }.joinToString("\n\n")
