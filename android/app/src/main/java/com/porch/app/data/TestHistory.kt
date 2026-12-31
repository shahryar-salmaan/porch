package com.porch.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One time someone took a test (180): only they can read it. */
@Serializable
data class TestResult(val id: Long, val test: String, val result: String, @SerialName("taken_at") val takenAt: String)

/** One thing a test measures, 0 to 100, and how it is written. */
data class TestPart(val name: String, val percent: Int, val says: String)

/** How a person changed from one time to the next. src/lib/tests.js counts the same way, with the same examples in both tests. */
class TestHistory(private val personality: Personality, private val brain: Brain, private val feelings: Feelings) {
    fun parts(test: String, code: String): List<TestPart> = when (test) {
        // always the first side, so a line goes on when someone crosses the middle
        "personality" -> personality.read(code)?.leans?.map { l -> (if (l.first) l.percent else 100 - l.percent).let { TestPart(l.a, it, "$it%") } }
        "brain" -> brain.read(code)?.parts?.map { TestPart(it.name, it.right * 100 / it.all, "${it.right}/${it.all}") }
        else -> feelings.read(code)?.percents?.map { (n, p) -> TestPart(n, p, "$p%") }
    }.orEmpty()

    /** The badge someone's result gives. It isn't kept anywhere: another result is another badge. Never a number in its words. */
    fun badge(test: String, code: String): BadgeInfo? = when (test) {
        "personality" -> personality.read(code)?.let { BadgeInfo("test_personality", it.type.name, "${it.letters} · ${it.type.line}", "test_${it.letters.lowercase()}") }
        "brain" -> brain.read(code)?.let { BadgeInfo("test_brain", it.name, "From the brain test, just for fun.", "test_brain_${it.from}") }
        else -> feelings.read(code)?.best?.let { BadgeInfo("test_feelings", it.title, it.line, "test_feelings_${it.key}") }
    }

    /** All of someone's, as far as you may see them: the database leaves out the others. */
    fun badges(x: ProfileDetails?): List<BadgeInfo> = if (x == null) emptyList()
        else listOfNotNull(badge("personality", x.personality), badge("brain", x.brain), badge("feelings", x.feelings))

    /** What the result is called: the type, the level or the strongest part. */
    fun name(test: String, code: String): String = when (test) {
        "personality" -> personality.read(code)?.let { "${it.type.name} · ${it.letters}" }
        "brain" -> brain.read(code)?.let { "${it.name} · ${it.right} of ${it.all}" }
        else -> feelings.read(code)?.best?.title
    }.orEmpty()

    /** The biggest change since the time before, in a few words. */
    fun change(test: String, before: String, after: String): String {
        val a = parts(test, before); val b = parts(test, after)
        if (a.isEmpty() || a.size != b.size) return ""
        if (test == "brain") {
            val n = brain.read(after)!!.right - brain.read(before)!!.right
            return if (n == 0) "As many right" else if (n > 0) "$n more right" else "${-n} fewer right"
        }
        val i = a.indices.maxBy { abs(b[it].percent - a[it].percent) }
        val n = b[i].percent - a[i].percent
        return when {
            abs(n) < 5 -> "Almost the same"
            test == "personality" -> personality.read(after)!!.leans[i].let { "More ${if (n > 0) it.a else it.b} (+${abs(n)})" }
            else -> "${b[i].name} ${if (n > 0) "+" else "−"}${abs(n)}"
        }
    }
}
