package com.porch.app.ui.apps

import android.content.Context
import java.text.Normalizer

/** The world's cities, from assets/cities.tsv (made by android/tools/cities.py). No internet, and never the phone's position. */
internal object WorldCities {
    class Place(val city: PrayerTimes.City, val other: List<String>) { val key = flat(city.name) }
    class Country(val code: String, val name: String, val other: List<String>) { val key = flat(name); val places = mutableListOf<Place>() }
    data class Found(val city: PrayerTimes.City, val country: String)

    @Volatile private var kept: java.lang.ref.SoftReference<List<Country>>? = null   // half a megabyte: let go when memory is short
    fun all(context: Context): List<Country> = kept?.get() ?: context.assets.open("cities.tsv").bufferedReader().useLines(::parse).also { kept = java.lang.ref.SoftReference(it) }

    fun parse(lines: Sequence<String>): List<Country> {
        val out = mutableListOf<Country>(); var zones = emptyList<String>()
        for (line in lines) when {
            line.isBlank() || line[0] == '#' -> Unit
            line[0] == '@' -> zones = line.drop(1).split(' ')
            line[0] == '=' -> line.drop(1).split('\t').let { out += Country(it[0], it[1], it.getOrElse(2) { "" }.split(',').filter(String::isNotEmpty)) }
            else -> line.split('\t').let { f -> val c = out.last()
                c.places += Place(PrayerTimes.City(f[0], f[1].toDouble(), f[2].toDouble(), zones[f[3].toInt()], c.code), f.getOrElse(4) { "" }.split(',').filter(String::isNotEmpty)) }
        }
        return out
    }

    private val marks = Regex("\\p{Mn}+")
    fun flat(s: String) = Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replace(marks, "").lowercase()

    /** Typed in English, French, Arabic...: cities whose name starts so, then those of a country, then the middle of a name. */
    fun search(all: List<Country>, typed: String, most: Int = 60): List<Found> {
        val q = flat(typed); if (q.isEmpty()) return emptyList()
        val steps = List(4) { mutableListOf<Pair<Int, Found>>() }   // with its size's place in its country: 0 is the biggest city
        all.forEach { c ->
            val land = q.length > 2 && (c.key.startsWith(q) || c.other.any { flat(it).startsWith(q) })
            c.places.forEachIndexed { size, p ->
                val step = when { p.key.startsWith(q) -> 0; p.other.any { flat(it).startsWith(q) } -> 1; land -> 2; q.length > 2 && q in p.key -> 3; else -> return@forEachIndexed }
                steps[step] += size to Found(p.city, c.name)
            }
        }
        return steps.flatMap { step -> step.sortedBy { it.first } }.map { it.second }.take(most)
    }

    fun biggestIn(context: Context, zone: String): PrayerTimes.City? = runCatching { biggestIn(all(context), zone) }.getOrNull()
    /** The first city of the country that has most cities on this clock. */
    fun biggestIn(all: List<Country>, zone: String): PrayerTimes.City? =
        all.maxByOrNull { c -> c.places.count { it.city.zone == zone } }?.places?.firstOrNull { it.city.zone == zone }?.city
}
