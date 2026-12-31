package com.porch.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.abs

/**
 * The personality test: our own questions and names, sixteen types in the well-known four letters. The questions and types are
 * one file, the same in both apps (assets/personality.json; the website's test compares them), and src/lib/personality.js
 * counts the same way. The answers never leave the phone: only the result is saved, like "INFP-62-75-81-56", where each
 * number says how far the person leans to that letter (50 to 100).
 */
@Serializable
class Personality(val questions: List<Question>, val answers: List<String>, val sides: List<List<String>>, val types: Map<String, Type>) {
    @Serializable class Question(val to: String, val text: String)
    @Serializable class Type(val name: String, val emoji: String, val color: String, val line: String, val about: String,
        val good: List<String>, val careful: String, val friend: String)

    /** One pair, like Outgoing and Quiet. [first]: leans to [a]. */
    class Lean(val a: String, val b: String, val first: Boolean, val percent: Int) { val says get() = if (first) a else b }
    class Result(val letters: String, val type: Type, val leans: List<Lean>)

    /** [given]: one number per question, 0 (not at all) to 4 (exactly). Null while one is missing. */
    fun resultOf(given: List<Int>): String? {
        if (given.size != questions.size || given.any { it !in 0..4 }) return null
        val out = sides.map { (a, _, b) ->
            val mine = questions.indices.filter { questions[it].to == a || questions[it].to == b }
            val sum = mine.sumOf { if (questions[it].to == a) given[it] - 2 else 2 - given[it] }
            // exactly in the middle: the second letter; halves go up, as on the website
            (if (sum > 0) a else b) to 50 + Math.round(abs(sum) * 50.0 / (mine.size * 2)).toInt()
        }
        return out.joinToString("") { it.first } + "-" + out.joinToString("-") { it.second.toString() }
    }

    /** "INFP-62-75-81-56" and what it means. Null when it isn't one. */
    fun read(code: String?): Result? {
        val m = SHAPE.matchEntire(code.orEmpty()) ?: return null
        val letters = m.groupValues[1]
        val type = types[letters] ?: return null
        val percents = m.groupValues.drop(2).map { it.toInt() }
        if (percents.any { it !in 50..100 }) return null
        return Result(letters, type, sides.mapIndexed { i, (a, aName, _, bName) -> Lean(aName, bName, letters[i].toString() == a, percents[i]) })
    }

    companion object {
        private val SHAPE = Regex("([EI][SN][TF][JP])-(\\d{2,3})-(\\d{2,3})-(\\d{2,3})-(\\d{2,3})")
        @Volatile private var kept: Personality? = null
        fun parse(json: String): Personality = Json.decodeFromString(serializer(), json)
        fun get(context: Context): Personality = kept ?: context.applicationContext.assets.open("personality.json").use { parse(it.readBytes().decodeToString()) }.also { kept = it }
    }
}
