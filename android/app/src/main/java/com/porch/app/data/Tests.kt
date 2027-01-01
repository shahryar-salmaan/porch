package com.porch.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * The brain test and the EQ test: Porch's own puzzles (made by android/tools/brain.py) and questions, for fun. The files are the
 * same in both apps, and src/lib/tests.js counts the same way, with the same examples in both tests. The answers never leave the
 * phone: only the result is saved, "4-5-3-4" (puzzles right of five, per kind) or "72-88-60-90-75" (each part, 0 to 100).
 * Never an IQ number: that would have to be measured against thousands of people.
 */
@Serializable
class Brain(val seconds: Int, val kinds: Map<String, String>, val levels: List<List<JsonPrimitive>>, val bank: List<Puzzle>) {
    /** [cells] and pattern options: [shape, how many, filled, turned]; [shape] and turn options: squares as x, y. */
    @Serializable
    class Puzzle(val kind: String, val level: Int, val right: Int, val options: List<JsonElement>, val cells: List<List<Int>> = emptyList(), val row: List<Int> = emptyList(),
        val shape: List<List<Int>> = emptyList(), val text: String = "", val ask: String = "") {
        fun word(i: Int) = options[i].jsonPrimitive.content
        fun cell(i: Int) = options[i].jsonArray.map { it.jsonPrimitive.int }
        fun blocks(i: Int) = options[i].jsonArray.map { b -> b.jsonArray.map { it.jsonPrimitive.int } }
    }
    class Part(val name: String, val right: Int, val all: Int)
    class Result(val name: String, val emoji: String, val right: Int, val all: Int, val parts: List<Part>, val from: Int)   // from: where the level starts

    /** Twenty puzzles, easy ones first: one of each kind for each level; as places in [bank]. [random]: 0 up to 1. */
    fun pick(random: () -> Double = { Math.random() }): List<Int> = (1..LEVELS).flatMap { level ->
        kinds.keys.map { kind ->
            val some = bank.indices.filter { bank[it].kind == kind && bank[it].level == level }
            some[(random() * some.size).toInt()]
        }
    }

    /** [given]: what was picked for each puzzle; -1 when the time ran out. */
    fun resultOf(puzzles: List<Int>, given: List<Int>): String =
        kinds.keys.joinToString("-") { k -> puzzles.indices.count { bank[puzzles[it]].kind == k && given.getOrNull(it) == bank[puzzles[it]].right }.toString() }

    fun read(code: String?): Result? {
        if (!SHAPE.matches(code.orEmpty())) return null
        val each = code!!.split("-").map { it.toInt() }
        val right = each.sum()
        val (from, name, emoji) = levels.first { right >= it[0].int }
        return Result(name.content, emoji.content, right, kinds.size * LEVELS, kinds.values.mapIndexed { i, n -> Part(n, each[i], LEVELS) }, from.int)
    }

    companion object {
        private const val LEVELS = 5
        private val SHAPE = Regex("[0-5](-[0-5]){3}")
        @Volatile private var kept: Brain? = null
        fun parse(json: String): Brain = Json.decodeFromString(serializer(), json)
        fun get(context: Context): Brain = kept ?: context.applicationContext.assets.open("brain.json").use { parse(it.readBytes().decodeToString()) }.also { kept = it }
    }
}

@Serializable
class Feelings(val answers: List<String>, val parts: List<Part>, val questions: List<Question>) {
    @Serializable class Part(val key: String, val name: String, val title: String, val emoji: String, val color: String, val line: String, val about: String, val tip: String)
    @Serializable class Option(val text: String, val points: Int)
    /** Either a sentence to agree with ([against]: agreeing counts the other way) or a moment with [options]. */
    @Serializable class Question(val part: String, val text: String, val against: Boolean = false, val options: List<Option> = emptyList())
    class Result(val best: Part, val percents: List<Pair<String, Int>>)

    /** [given]: for each question the place of the answer, as it stands in the file. Null while one is missing. */
    fun resultOf(given: List<Int>): String? {
        if (given.size != questions.size || given.any { it < 0 }) return null
        return parts.joinToString("-") { p ->
            val mine = questions.indices.filter { questions[it].part == p.key }
            val sum = mine.sumOf { val q = questions[it]; if (q.options.isNotEmpty()) q.options[given[it]].points else if (q.against) 4 - given[it] else given[it] }
            Math.round(sum * 100.0 / (mine.size * 4)).toString()
        }
    }

    /** The strongest part gives the name; the first one when two are the same. */
    fun read(code: String?): Result? {
        if (!SHAPE.matches(code.orEmpty())) return null
        val each = code!!.split("-").map { it.toInt() }
        if (each.any { it > 100 }) return null
        return Result(parts[each.indexOf(each.max())], parts.mapIndexed { i, p -> p.name to each[i] })
    }

    companion object {
        private val SHAPE = Regex("\\d{1,3}(-\\d{1,3}){4}")
        @Volatile private var kept: Feelings? = null
        fun parse(json: String): Feelings = Json.decodeFromString(serializer(), json)
        fun get(context: Context): Feelings = kept ?: context.applicationContext.assets.open("feelings.json").use { parse(it.readBytes().decodeToString()) }.also { kept = it }
    }
}
