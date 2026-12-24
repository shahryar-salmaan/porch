package com.porch.app.data

private val spaces = Regex("\\s+")

/** The letters shown when there is no picture: "Nadia 🔥 Rahman" is NR. A name with only emoji shows its first one. The same as src/lib/initials.js. */
fun initialsOf(name: String, most: Int = 2): String {
    fun first(word: String) = String(Character.toChars(word.codePointAt(0)))
    val words = name.trim().split(spaces).filter { it.isNotEmpty() }
    return words.filter { Character.isLetterOrDigit(it.codePointAt(0)) }.take(most).joinToString("") { first(it).uppercase() }
        .ifEmpty { words.firstOrNull()?.let(::first) ?: "?" }
}
