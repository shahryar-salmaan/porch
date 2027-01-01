package com.porch.app.data

/**
 * Writing an @name: what is being typed, who fits it, and taking a whole name away at once.
 * src/lib/mentioning.js does the same, with the same examples in both tests.
 */
object Mentioning {
    /** The "@word" right before the cursor. Letters of every language: names can be written in Bangla too. */
    private val TYPING = Regex("(?:^|[^A-Za-z0-9._@/-])@([\\p{L}\\p{M}\\p{N}._'-]{0,20})$")
    private val NAME = Regex("(?<![A-Za-z0-9._@/-])@([A-Za-z0-9][A-Za-z0-9._-]{1,18}[A-Za-z0-9])$")

    /** What is typed of a name before [cursor] ("" right after the @), or null. */
    fun typing(text: String, cursor: Int): String? = TYPING.find(text.take(cursor))?.groupValues?.get(1)

    /** Who fits [typed]: a name or username that starts with it first, then those that only contain it. The order given stays otherwise. */
    fun fitting(typed: String, people: List<MentionSuggestion>): List<MentionSuggestion> {
        val q = typed.lowercase()
        if (q.isEmpty()) return people
        fun rank(p: MentionSuggestion): Int {
            val user = p.username.lowercase(); val name = p.displayName.lowercase()
            return if (user.startsWith(q) || name.split(' ').any { it.startsWith(q) }) 0 else if (q in user || q in name) 1 else 2
        }
        return people.map { it to rank(it) }.filter { it.second < 2 }.sortedBy { it.second }.map { it.first }
    }

    /** Those who wrote last come first ([lately]: the newest first); the others keep their order. */
    fun latelyFirst(people: List<MentionSuggestion>, lately: List<String>): List<MentionSuggestion> =
        people.sortedBy { p -> lately.indexOf(p.id).let { if (it < 0) Int.MAX_VALUE else it } }

    /** Where the @name that ends at [end] starts, when it is one of [known] (small letters); null otherwise. */
    fun wholeBefore(text: String, end: Int, known: Set<String>): Int? {
        if (end < text.length && (text[end].isLetterOrDigit() || text[end] in "_-")) return null
        return NAME.find(text.take(end))?.takeIf { it.groupValues[1].lowercase() in known }?.range?.first
    }
}
