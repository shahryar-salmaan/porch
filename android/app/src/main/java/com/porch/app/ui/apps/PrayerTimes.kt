package com.porch.app.ui.apps

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.tan

/**
 * Prayer times worked out on the phone (no internet needed), with the usual astronomy
 * formulas, for any city in the world, by the rule usual in its country. Times are calculated,
 * so they can differ from a local mosque's by a few minutes.
 */
object PrayerTimes {
    /** [country]: two letters, "MA". The list of all cities is in [WorldCities]. */
    data class City(val name: String, val lat: Double, val lng: Double, val zone: String, val country: String = "BD")

    /** The first versions knew these by name; a phone can still have one saved so. */
    val cities = listOf(
        City("Dhaka", 23.8103, 90.4125, "Asia/Dhaka"),
        City("Chattogram", 22.3569, 91.7832, "Asia/Dhaka"),
        City("Sylhet", 24.8949, 91.8687, "Asia/Dhaka"),
        City("Khulna", 22.8456, 89.5403, "Asia/Dhaka"),
        City("Rajshahi", 24.3745, 88.6042, "Asia/Dhaka"),
        City("Barishal", 22.7010, 90.3535, "Asia/Dhaka"),
        City("Rangpur", 25.7439, 89.2752, "Asia/Dhaka"),
        City("Mymensingh", 24.7471, 90.4203, "Asia/Dhaka"),
        City("Cumilla", 23.4607, 91.1809, "Asia/Dhaka"),
        City("Gazipur", 23.9999, 90.4203, "Asia/Dhaka"),
        City("Narayanganj", 23.6238, 90.5000, "Asia/Dhaka"),
        City("Cox's Bazar", 21.4272, 92.0058, "Asia/Dhaka"),
        City("Bogura", 24.8465, 89.3773, "Asia/Dhaka"),
        City("Jashore", 23.1664, 89.2081, "Asia/Dhaka"),
        City("Kolkata", 22.5726, 88.3639, "Asia/Kolkata", "IN"),
        City("Makkah", 21.3891, 39.8579, "Asia/Riyadh", "SA"),
        City("Madinah", 24.5247, 39.5692, "Asia/Riyadh", "SA"),
        City("Dubai", 25.2048, 55.2708, "Asia/Dubai", "AE"),
        City("Doha", 25.2854, 51.5310, "Asia/Qatar", "QA"),
        City("Riyadh", 24.7136, 46.6753, "Asia/Riyadh", "SA"),
        City("Kuala Lumpur", 3.1390, 101.6869, "Asia/Kuala_Lumpur", "MY"),
        City("Singapore", 1.3521, 103.8198, "Asia/Singapore", "SG"),
        City("London", 51.5072, -0.1276, "Europe/London", "GB"),
        City("New York", 40.7128, -74.0060, "America/New_York", "US"),
        City("Toronto", 43.6532, -79.3832, "America/Toronto", "CA"),
        City("Sydney", -33.8688, 151.2093, "Australia/Sydney", "AU"),
    )
    val DHAKA = cities[0]

    /**
     * How a country works its times out: the sun's angle below the horizon at Fajr and Isha, or minutes after Maghrib for Isha;
     * [maghribAngle] where Maghrib is later than sunset; [plus]: minutes the ministry adds to each of the six times.
     * The website has the same list (src/lib/apps/prayer.js). Source: the published conventions (api.aladhan.com/v1/methods).
     */
    data class Method(val key: String, val label: String, val fajr: Double, val isha: Double, val ishaMinutes: Int = 0, val maghribAngle: Double = 0.0, val plus: List<Int> = listOf(0, 0, 0, 0, 0, 0),
        /** Minutes you added yourself, so the times are your mosque's. */
        val mine: List<Int> = NONE)
    val NONE = List(6) { 0 }
    /** The most minutes you can add or take away. */
    const val MOST_MINE = 30

    val methods = listOf(
        Method("karachi", "University of Islamic Sciences, Karachi", 18.0, 18.0),
        Method("mwl", "Muslim World League", 18.0, 17.0),
        Method("morocco", "Morocco, Ministry of Habous", 19.0, 17.0, plus = listOf(0, 0, 5, 0, 5, 0)),
        Method("algeria", "Algeria, Ministry of Religious Affairs", 18.0, 17.0),
        Method("tunisia", "Tunisia, Ministry of Religious Affairs", 18.0, 18.0),
        Method("egypt", "Egyptian General Authority of Survey", 19.5, 17.5),
        Method("makkah", "Umm al-Qura University, Makkah", 18.5, 0.0, ishaMinutes = 90),
        Method("gulf", "Gulf region", 19.5, 0.0, ishaMinutes = 90),
        Method("dubai", "United Arab Emirates", 18.2, 18.2, plus = listOf(0, 0, 3, 0, 3, 0)),
        Method("qatar", "Qatar", 18.0, 0.0, ishaMinutes = 90),
        Method("kuwait", "Kuwait", 18.0, 17.5),
        Method("jordan", "Jordan, Ministry of Awqaf", 18.0, 18.0, plus = listOf(0, 0, 0, 0, 5, 0)),
        Method("turkey", "Turkey, Diyanet", 18.0, 17.0, plus = listOf(0, -7, 5, 4, 7, 0)),
        Method("tehran", "University of Tehran", 17.7, 14.0, maghribAngle = 4.5),
        Method("singapore", "Malaysia, Singapore and Indonesia", 20.0, 18.0),
        Method("russia", "Russia, Spiritual Administration of Muslims", 16.0, 15.0),
        Method("france", "France, UOIF", 12.0, 12.0),
        Method("portugal", "Portugal, Islamic Community of Lisbon", 18.0, 0.0, ishaMinutes = 77, plus = listOf(0, 0, 0, 0, 3, 0)),
        Method("isna", "Islamic Society of North America", 15.0, 15.0),
    )
    private fun method(key: String) = methods.first { it.key == key }
    val KARACHI = method("karachi")

    /** The rule usual in a country; the Muslim World League's where there is no own one. */
    fun methodOf(country: String): Method = method(when (country) {
        "BD", "PK", "IN", "AF", "LK", "NP", "BT", "MM" -> "karachi"
        "MA", "EH" -> "morocco"; "DZ" -> "algeria"; "TN" -> "tunisia"
        "EG", "SD", "LY", "SY", "LB", "IQ", "PS" -> "egypt"
        "SA", "YE" -> "makkah"; "BH", "OM" -> "gulf"; "AE" -> "dubai"; "QA" -> "qatar"; "KW" -> "kuwait"; "JO" -> "jordan"
        "TR" -> "turkey"; "IR" -> "tehran"; "MY", "SG", "ID", "BN" -> "singapore"
        "RU" -> "russia"; "FR" -> "france"; "PT" -> "portugal"; "US", "CA" -> "isna"
        else -> "mwl"
    })
    /** Where most mosques pray the later (Hanafi) Asr. */
    fun hanafi(country: String) = country in setOf("BD", "PK", "IN", "AF", "NP", "BT", "MM", "UZ", "KZ", "KG", "TJ", "TM")

    /** A time zone this phone doesn't know (an old phone, a new zone): the hour of the sun there. */
    fun zoneOf(c: City): ZoneId = runCatching { ZoneId.of(c.zone) }.getOrElse { java.time.ZoneOffset.ofHours(Math.round(c.lng / 15).toInt().coerceIn(-12, 14)) }

    val names = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")

    // Settings, kept on the phone.
    private fun prefs(context: Context) = context.getSharedPreferences("prayer", Context.MODE_PRIVATE)
    fun city(context: Context): City {
        val p = prefs(context)
        p.getString("place", null)?.let { read(it) }?.let { return it }
        // chosen before there was a world list, when only the name was kept
        p.getString("city", null)?.let { old -> return cities.firstOrNull { it.name == old } ?: DHAKA }
        // Nothing chosen yet: the biggest city with this phone's clock. Only the time zone is read, never where you are.
        val here = ZoneId.systemDefault().id
        if (here == DHAKA.zone) return DHAKA
        val guess = p.getString("guess", null)?.takeIf { it.startsWith("$here>") }?.substringAfter('>')?.let { read(it) }
        return guess ?: (WorldCities.biggestIn(context, here) ?: DHAKA).also { p.edit().putString("guess", "$here>${write(it)}").apply() }
    }
    fun setCity(context: Context, c: City) = prefs(context).edit().putString("place", write(c)).remove("city").apply().also { setMine(context, NONE) }
    internal fun write(c: City) = listOf(c.name, c.lat, c.lng, c.zone, c.country).joinToString("|")
    internal fun read(s: String): City? = s.split('|').takeIf { it.size == 5 }?.let { (n, a, b, z, c) -> City(n, a.toDoubleOrNull() ?: return null, b.toDoubleOrNull() ?: return null, z, c) }

    /** Asr: false = Hanafi, true = the earlier time most other countries use. Until you choose, the country decides. */
    fun shafi(context: Context) = prefs(context).let { if (it.contains("shafi")) it.getBoolean("shafi", false) else !hanafi(city(context).country) }
    fun setShafi(context: Context, on: Boolean) = prefs(context).edit().putBoolean("shafi", on).apply()

    /** The rule you picked yourself, or null: the country's own. */
    fun chosenMethod(context: Context): Method? = prefs(context).getString("method", null)?.let { k -> methods.firstOrNull { it.key == k } }
    fun setMethod(context: Context, m: Method?) = prefs(context).edit().apply { if (m == null) remove("method") else putString("method", m.key) }.apply().also { setMine(context, NONE) }
    fun method(context: Context): Method = (chosenMethod(context) ?: methodOf(city(context).country)).copy(mine = mine(context))

    /** Your own minutes for the six times. They belong to one city and calculation: choosing another starts at 0 again. */
    fun mine(context: Context): List<Int> = readMine(prefs(context).getString("mine", null))
    fun setMine(context: Context, m: List<Int>) = prefs(context).edit().apply { if (m.all { it == 0 }) remove("mine") else putString("mine", m.joinToString(",")) }.apply()
    internal fun readMine(s: String?): List<Int> = s?.split(',')?.map { (it.toIntOrNull() ?: 0).coerceIn(-MOST_MINE, MOST_MINE) }?.takeIf { it.size == 6 } ?: NONE

    /** The six times for a day, in that place's own time zone. */
    fun forDay(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false, method: Method = KARACHI): List<LocalTime> =
        moments(date, lat, lng, zone, shafi, method).map { it.toLocalTime() }

    /** The same with their day: far north in summer, Maghrib and Isha can come after midnight. */
    fun moments(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false, method: Method = KARACHI): List<LocalDateTime> {
        val offset = zone.rules.getOffset(date.atTime(12, 0)).totalSeconds / 3600.0
        val jd = julian(date) - lng / (15.0 * 24.0)
        fun sun(t: Double): Pair<Double, Double> {           // declination, equation of time
            val d = jd + t / 24.0 - 2451545.0
            val g = fixAngle(357.529 + 0.98560028 * d)
            val q = fixAngle(280.459 + 0.98564736 * d)
            val l = fixAngle(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g))
            val e = 23.439 - 0.00000036 * d
            val ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15.0
            return darcsin(dsin(e) * dsin(l)) to (q / 15.0 - fixHour(ra))
        }
        fun noon(t: Double) = fixHour(12 - sun(t).second)
        fun side(angle: Double, t: Double, at: Double): Double { val decl = sun(t).first; return (-dsin(angle) - dsin(decl) * dsin(at)) / (dcos(decl) * dcos(at)) }
        // Where the sun doesn't rise or set at all that day: the nearest place in the same direction where it does.
        var there = lat
        while (abs(there) > 50 && (abs(side(0.833, 6.0, there)) >= 1 || abs(side(0.833, 18.0, there)) >= 1)) there -= if (there > 0) 0.5 else -0.5
        /** Null: the sun never gets that low that night. */
        fun angleTime(angle: Double, t: Double, before: Boolean): Double? {
            val x = side(angle, t, there)
            if (x < -1 || x > 1) return null
            val span = darccos(x) / 15.0
            return noon(t) + if (before) -span else span
        }
        val sunrise = angleTime(0.833, 6.0, true)!!
        val sunset = angleTime(0.833, 18.0, false)!!
        val night = 24 - (sunset - sunrise)
        val asr = angleTime(-darccot((if (shafi) 1.0 else 2.0) + dtan(abs(there - sun(13.0).first))), 13.0, false)!!
        // In northern summers dawn and dusk meet: then Fajr and Isha take their share of the night, as mosques there do.
        val fajr = maxOf(angleTime(method.fajr, 5.0, true) ?: -99.0, sunrise - method.fajr / 60 * night)
        val maghrib = if (method.maghribAngle > 0) minOf(angleTime(method.maghribAngle, 18.0, false) ?: 99.0, sunset + method.maghribAngle / 60 * night) else sunset
        val isha = if (method.ishaMinutes > 0) maghrib + (ishaMinutes(method, date) + method.plus[4]) / 60.0
        else minOf(angleTime(method.isha, 18.0, false) ?: 99.0, sunset + method.isha / 60 * night)
        val middle = noon(12.0)
        val shift = offset - lng / 15.0
        val clock = fixHour(middle + shift) - middle   // from the sun's hours to that place's clock
        return listOf(fajr, sunrise, middle, asr, maghrib, isha).mapIndexed { i, h ->
            date.atStartOfDay().plusMinutes(floor((h + clock) * 60.0 + 0.5).toLong() + method.plus[i] + method.mine[i])
        }
    }

    /** Umm al-Qura: Isha is 90 minutes after Maghrib, in Ramadan two hours. */
    private fun ishaMinutes(m: Method, date: LocalDate): Int =
        if (m.key == "makkah" && runCatching { java.time.chrono.HijrahDate.from(date).get(java.time.temporal.ChronoField.MONTH_OF_YEAR) }.getOrNull() == 9) 120 else m.ishaMinutes

    fun today(context: Context, date: LocalDate? = null): List<LocalTime> {
        val c = city(context)
        val zone = zoneOf(c)
        return forDay(date ?: LocalDate.now(zone), c.lat, c.lng, zone, shafi(context), method(context))
    }

    /** The next prayer (Sunrise is skipped) and when it is, e.g. "Asr at 3:38 PM". */
    fun next(context: Context): Pair<String, LocalDateTime> {
        val c = city(context)
        val zone = zoneOf(c)
        val now = LocalDateTime.now(zone)
        for (day in -1..1) {   // (yesterday's Isha can still be coming, far north)
            val times = moments(now.toLocalDate().plusDays(day.toLong()), c.lat, c.lng, zone, shafi(context), method(context))
            for (i in times.indices) {
                if (i == 1) continue
                val at = times[i]
                if (at.isAfter(now)) return names[i] to at
            }
        }
        return names[0] to now
    }

    fun nextLine(): String {
        val context = com.porch.app.PorchApp.instance
        val (name, at) = next(context)
        return "$name at ${clock(at.toLocalTime())}"
    }

    fun clock(t: LocalTime): String = t.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))

    /** A prayer's waqt: when it starts and ends. Isha ends at the next day's Fajr. */
    data class Waqt(val name: String, val start: LocalDateTime, val end: LocalDateTime)
    /** A time to avoid praying (sunrise, zawal, sunset). */
    data class Avoid(val name: String, val start: LocalDateTime, val end: LocalDateTime)

    /**
     * The five waqts of [date] with their start and end, from the same times as [forDay]:
     * Fajr until sunrise, Dhuhr until Asr, Asr until Maghrib, Maghrib until Isha, Isha until Fajr the next day.
     */
    fun waqts(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false, method: Method = KARACHI): List<Waqt> {
        val t = moments(date, lat, lng, zone, shafi, method)
        val nextFajr = moments(date.plusDays(1), lat, lng, zone, shafi, method)[0]
        return listOf(
            Waqt("Fajr", t[0], t[1]),
            Waqt("Dhuhr", t[2], t[3]),
            Waqt("Asr", t[3], t[4]),
            Waqt("Maghrib", t[4], t[5]),
            Waqt("Isha", t[5], nextFajr),
        )
    }

    /** The times to avoid praying: about 15 minutes after sunrise, about 10 minutes before Dhuhr (zawal), about 15 minutes before sunset. */
    fun avoid(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false, method: Method = KARACHI): List<Avoid> {
        val t = moments(date, lat, lng, zone, shafi, method)
        return listOf(
            Avoid("Sunrise", t[1], t[1].plusMinutes(15)),
            Avoid("Zawal (midday)", t[2].minusMinutes(10), t[2]),
            Avoid("Sunset", t[4].minusMinutes(15), t[4]),
        )
    }

    /** The waqt you're in now (Isha after midnight belongs to the day before), or null between sunrise and Dhuhr. */
    fun current(now: LocalDateTime, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false, method: Method = KARACHI): Waqt? =
        (waqts(now.toLocalDate().minusDays(1), lat, lng, zone, shafi, method).takeLast(1) + waqts(now.toLocalDate(), lat, lng, zone, shafi, method))
            .firstOrNull { !now.isBefore(it.start) && now.isBefore(it.end) }

    // the maths
    private fun julian(date: LocalDate): Double {
        var y = date.year; var m = date.monthValue
        if (m <= 2) { y -= 1; m += 12 }
        val a = floor(y / 100.0); val b = 2 - a + floor(a / 4)
        return floor(365.25 * (y + 4716)) + floor(30.6001 * (m + 1)) + date.dayOfMonth + b - 1524.5
    }
    private fun rad(d: Double) = d * Math.PI / 180.0
    private fun deg(r: Double) = r * 180.0 / Math.PI
    private fun dsin(d: Double) = sin(rad(d))
    private fun dcos(d: Double) = cos(rad(d))
    private fun dtan(d: Double) = tan(rad(d))
    private fun darcsin(x: Double) = deg(asin(x))
    private fun darccos(x: Double) = deg(acos(x))
    private fun darctan2(y: Double, x: Double) = deg(atan2(y, x))
    private fun darccot(x: Double) = deg(atan(1 / x))
    private fun fixAngle(a: Double) = a - 360.0 * floor(a / 360.0)
    private fun fixHour(a: Double) = a - 24.0 * floor(a / 24.0)
}
