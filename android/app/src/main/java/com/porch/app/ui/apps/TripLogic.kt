package com.porch.app.ui.apps

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** A place to wake up at. [area] is what helps to tell two of the same name apart ("Railway station, Sylhet"). */
data class TripPlace(val name: String, val area: String, val lat: Double, val lng: Double, val kind: Char = 'p', val other: String = "")

/** Why the alarm rings. */
enum class TripRing { Near, Passed, Lost, Time }

/** Metres between two places. */
fun metresBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val r = PI / 180
    val a = sin((lat2 - lat1) * r / 2).pow(2) + cos(lat1 * r) * cos(lat2 * r) * sin((lng2 - lng1) * r / 2).pow(2)
    return 2 * 6_371_000.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
}

/** What a trip knew when the phone closed Porch, so it can go on where it was. Times are how long ago, because the phone's clock may have started again. */
@kotlinx.serialization.Serializable
data class TripState(val metres: Double?, val first: Double, val nearest: Double?, val alreadyThere: Boolean, val longest: Double, val foundAgo: Long, val startedAgo: Long,
    val lat: Double? = null, val lng: Double? = null, val thereAgo: Long = 0)

/**
 * Decides when a trip alarm rings, from the places the phone finds itself at. Times are milliseconds of a clock that
 * never jumps. When it isn't sure it rings: waking someone early is a small thing, sleeping past the stop is not.
 */
class TripWatch(private val lat: Double, private val lng: Double, private val radius: Int, private val startedAt: Long) {
    /** How far the stop is; null until the phone has found itself. */
    var metres: Double? = null; private set
    var foundAt = startedAt; private set
    /** The trip began inside the circle: it rings once you have left and come back. */
    var alreadyThere = false; private set
    private var first = 0.0
    private var nearest = Double.MAX_VALUE
    private var sureAt: Long? = null
    private var before: Triple<Double, Double, Long>? = null
    private var began = startedAt
    private val way = ArrayDeque<Pair<Long, Double>>()   // when, and how far the stop was: the last quarter of an hour

    /** The longest way it has been, for the line that fills up. */
    var longest = 0.0; private set
    /** About how many minutes are left, going on as in the last quarter of an hour. Null while standing still or just started. */
    var minutes: Int? = null; private set

    private fun pace(away: Double, now: Long) {
        longest = maxOf(longest, away)
        if (way.isEmpty() || now - way.last().first >= 30_000) way.addLast(now to away)
        while (way.size > 2 && now - way.first().first > 15 * 60_000) way.removeFirst()
        val (since, was) = way.first()
        val speed = if (now - since < 3 * 60_000) 0.0 else (was - away) / ((now - since) / 1000.0)   // metres a second, towards the stop
        minutes = if (speed < 1.5) null else (away / speed / 60).roundToInt().takeIf { it < 24 * 60 }
    }

    fun save(now: Long) = TripState(metres, first, nearest.takeIf { it < Double.MAX_VALUE }, alreadyThere, longest, now - foundAt, now - began, before?.first, before?.second, before?.let { now - it.third } ?: 0)
    /** Goes on with [s], saved [ago] milliseconds before now. */
    fun goOn(s: TripState, ago: Long, now: Long) {
        metres = s.metres; first = s.first; nearest = s.nearest ?: Double.MAX_VALUE; alreadyThere = s.alreadyThere; longest = s.longest
        foundAt = now - s.foundAgo - ago; began = now - s.startedAgo - ago
        if (s.lat != null && s.lng != null) before = Triple(s.lat, s.lng, now - s.thereAgo - ago)
    }

    /** With a short distance a bus is there in half a minute: ring up to 45 seconds sooner, at most twice the distance. */
    private fun lead(): Double {
        if (radius > 1_000 || way.size < 2) return 0.0
        val (t0, d0) = way[maxOf(0, way.size - 4)]; val (t1, d1) = way.last()
        return if (t1 <= t0) 0.0 else ((d0 - d1) / ((t1 - t0) / 1000.0) * 45).coerceIn(0.0, radius.toDouble())
    }

    fun found(atLat: Double, atLng: Double, accuracy: Float, now: Long): TripRing? {
        val away = metresBetween(atLat, atLng, lat, lng)
        val sure = accuracy <= maxOf(200, radius / 2)
        if (!sure) {
            // from the mobile network: only when GPS has nothing, and only when it says something
            if (sureAt?.let { now - it < 90_000 } == true) return null
            if (accuracy > 3_000 && away < radius + accuracy) return null
        }
        val fresh = metres == null
        metres = away; foundAt = now
        if (sure) { sureAt = now; pace(away, now) }
        if (fresh) {
            first = away
            // ten minutes without finding you and then inside: you travelled there, so that is the stop
            if (away <= radius && now - began < 10 * 60_000) alreadyThere = true
        }
        if (alreadyThere) {
            if (sure && away > radius * 1.2 + 100) { alreadyThere = false; first = away; nearest = away; before = Triple(atLat, atLng, now) }
            return null
        }
        nearest = minOf(nearest, away)
        if (away <= radius + (if (sure) lead() else 0.0)) return TripRing.Near
        // a fast train can be through the circle between two looks
        val last = before
        if (sure) before = Triple(atLat, atLng, now)
        if (sure && last != null && now - last.third < 10 * 60_000 && closest(last.first, last.second, atLat, atLng) <= radius) return TripRing.Near
        // it came close and is now going away again
        if (nearest <= radius + 3_000 && nearest <= first - 3_000 && away >= nearest + 3_000) return TripRing.Passed
        return null
    }

    /** Asked now and then: rings when the phone has not known where it is for so long that the stop may be here. */
    fun waited(now: Long): TripRing? = if (!alreadyThere && now - foundAt > patience()) TripRing.Lost else null

    /** The person is awake and knows where they are: wait afresh. */
    fun trust(now: Long) { foundAt = now }

    private fun patience(): Long {
        val away = metres ?: return 10 * 60_000L
        return ((away - radius) / 25 * 1000).toLong().coerceIn(5 * 60_000L, 45 * 60_000L)   // 90 km an hour
    }

    /** How soon to look again: often near the stop, once a minute far away, to save battery. */
    fun nextLook(): Long = metres?.let { ((it - radius) / 30 / 3 * 1000).toLong().coerceIn(3_000L, 60_000L) } ?: 3_000L

    private fun closest(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val k = 111_195.0; val kx = k * cos(lat * PI / 180)
        val ax = (aLng - lng) * kx; val ay = (aLat - lat) * k
        val dx = (bLng - lng) * kx - ax; val dy = (bLat - lat) * k - ay
        val len = dx * dx + dy * dy
        val t = if (len == 0.0) 0.0 else (-(ax * dx + ay * dy) / len).coerceIn(0.0, 1.0)
        return hypot(ax + t * dx, ay + t * dy)
    }
}

/** "850 m", "2.4 km", "214 km". */
fun kmText(metres: Double): String = when {
    metres < 950 -> "${(metres / 50).roundToInt() * 50} m"
    metres < 9_950 -> "${(metres / 100).roundToInt() / 10.0} km".replace(".0 ", " ")
    else -> "${(metres / 1000).roundToInt()} km"
}

/** The distances to choose from, and the one that suits a trip of this length. */
val TripRadii = listOf(500, 1_000, 2_000, 5_000, 10_000)
fun suggestedRadius(metres: Double?): Int = when { metres == null -> 5_000; metres > 40_000 -> 5_000; metres > 12_000 -> 2_000; metres > 5_000 -> 1_000; else -> 500 }

/** About how long that is in a bus or train doing 50 km an hour. */
fun minutesText(radius: Int): String = (radius / 833.0).let { if (it < 1) "under 1 min" else "${it.roundToInt()} min" }

/** "about 8 min", "about 1 h 40 min": to the nearest five when it is long, because it is only a guess. */
fun leftText(minutes: Int): String {
    val m = if (minutes > 20) (minutes / 5.0).roundToInt() * 5 else maxOf(1, minutes)
    return "about " + if (m < 60) "$m min" else "${m / 60} h" + if (m % 60 == 0) "" else " ${m % 60} min"
}

// ---------- finding a place ----------

/** The list inside the app: one place a line, "name, area, kind, lat, lng, other spellings", with tabs between. */
fun readPlaces(text: String): List<TripPlace> = text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { l ->
    val p = l.split('\t')
    if (p.size < 5) null else TripPlace(p[0], p[1], p[3].toDoubleOrNull() ?: return@mapNotNull null, p[4].toDoubleOrNull() ?: return@mapNotNull null, p[2].firstOrNull() ?: 'p', p.getOrElse(5) { "" })
}.toList()

private fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() || it == ' ' || it.category.let { c -> c == CharCategory.NON_SPACING_MARK || c == CharCategory.COMBINING_SPACING_MARK } }.trim()

/** Best matches first: the name begins with it, then a word of it, then another spelling, then anywhere. */
fun searchPlaces(all: List<TripPlace>, typed: String, most: Int = 40): List<TripPlace> {
    val words = plain(typed).split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val q = words.joinToString(" ")
    return all.mapNotNull { p ->
        val name = plain(p.name); val whole = name + " " + plain(p.area) + " " + p.other
        val rank = when {
            name == q -> 0
            name.startsWith(q) -> 1
            p.other.split(',').any { it.startsWith(q) } -> 2
            name.contains(" $q") -> 3
            words.all { whole.contains(it) } -> 4
            else -> return@mapNotNull null
        }
        p to rank * 10 + "cdubrsfa".indexOf(p.kind).let { if (it < 0) 8 else it }
    }.sortedBy { it.second }.take(most).map { it.first }
}

/** What a post says you are at: "Dhanmondi, Dhaka"; a town, station or airport by its name alone. (The website: `placeLabel` in places.js.) */
fun placeLabel(p: TripPlace): String {
    val part = if (p.kind == 'w') p.area.substringBefore(", ") else p.area.substringAfterLast(", ")
    return (if (p.kind in "cabrf" || part.isBlank() || part == p.name) p.name else "${p.name}, $part").take(80)
}

/** What to call a spot on the map: the place it is in, or the nearest one it is by. */
fun placeAt(all: List<TripPlace>, lat: Double, lng: Double): TripPlace {
    val kx = cos(lat * PI / 180)
    val p = all.minByOrNull { val x = (it.lng - lng) * kx; val y = it.lat - lat; x * x + y * y }
    val away = p?.let { metresBetween(lat, lng, it.lat, it.lng) } ?: Double.MAX_VALUE
    return when {
        p == null || away > 40_000 -> TripPlace("Pinned place", "", lat, lng)
        away < 700 && p.kind != 'u' -> TripPlace(p.name, p.area, lat, lng)
        else -> TripPlace("Near ${p.name}", p.area.substringAfterLast(", ").takeIf { "istrict" !in it } ?: "", lat, lng)
    }
}

/** "23.81, 90.41", or a map link with that in it. */
fun placeInText(text: String): Pair<Double, Double>? {
    val m = Regex("(-?\\d{1,2}\\.\\d{2,})\\s*(?:,|%2C)\\s*\\+?(-?\\d{1,3}\\.\\d{2,})").find(text) ?: return null
    val lat = m.groupValues[1].toDouble(); val lng = m.groupValues[2].toDouble()
    return if (abs(lat) <= 85 && abs(lng) <= 180) lat to lng else null
}

// ---------- the map: the whole world is a square, 0 to 1 each way ----------

fun mapX(lng: Double) = (lng + 180) / 360
fun mapY(lat: Double) = (lat.coerceIn(-85.0, 85.0) * PI / 180).let { (1 - ln(tan(it) + 1 / cos(it)) / PI) / 2 }
fun mapLng(x: Double) = x * 360 - 180
fun mapLat(y: Double) = (2 * atan(exp(PI * (1 - 2 * y))) - PI / 2) * 180 / PI
/** How much of the square that many metres are, at this height on the globe. */
fun mapSpan(metres: Double, lat: Double) = metres / (40_075_017.0 * cos(lat * PI / 180))
