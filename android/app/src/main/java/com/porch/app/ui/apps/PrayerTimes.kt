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
 * formulas. Defaults suit Bangladesh: University of Islamic Sciences, Karachi angles
 * (Fajr and Isha at 18°) and Hanafi Asr. Times are calculated, so they can differ from a
 * local mosque's by a minute or two.
 */
object PrayerTimes {
    data class City(val name: String, val lat: Double, val lng: Double, val zone: String)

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
        City("Kolkata", 22.5726, 88.3639, "Asia/Kolkata"),
        City("Makkah", 21.3891, 39.8579, "Asia/Riyadh"),
        City("Madinah", 24.5247, 39.5692, "Asia/Riyadh"),
        City("Dubai", 25.2048, 55.2708, "Asia/Dubai"),
        City("Doha", 25.2854, 51.5310, "Asia/Qatar"),
        City("Riyadh", 24.7136, 46.6753, "Asia/Riyadh"),
        City("Kuala Lumpur", 3.1390, 101.6869, "Asia/Kuala_Lumpur"),
        City("Singapore", 1.3521, 103.8198, "Asia/Singapore"),
        City("London", 51.5072, -0.1276, "Europe/London"),
        City("New York", 40.7128, -74.0060, "America/New_York"),
        City("Toronto", 43.6532, -79.3832, "America/Toronto"),
        City("Sydney", -33.8688, 151.2093, "Australia/Sydney"),
    )

    val names = listOf("Fajr", "Sunrise", "Dhuhr", "Asr", "Maghrib", "Isha")

    // Settings, kept on the phone.
    private fun prefs(context: Context) = context.getSharedPreferences("prayer", Context.MODE_PRIVATE)
    fun city(context: Context): City = prefs(context).getString("city", null)?.let { n -> cities.firstOrNull { it.name == n } } ?: cities[0]
    fun setCity(context: Context, c: City) = prefs(context).edit().putString("city", c.name).apply()
    /** Asr: false = Hanafi (most of Bangladesh), true = the earlier Shafi'i time. */
    fun shafi(context: Context) = prefs(context).getBoolean("shafi", false)
    fun setShafi(context: Context, on: Boolean) = prefs(context).edit().putBoolean("shafi", on).apply()

    /** The six times for a day, in that place's own time zone. */
    fun forDay(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false): List<LocalTime> {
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
        fun angleTime(angle: Double, t: Double, before: Boolean): Double {
            val decl = sun(t).first
            val x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            val span = darccos(x.coerceIn(-1.0, 1.0)) / 15.0
            return noon(t) + if (before) -span else span
        }
        fun asr(t: Double): Double {
            val decl = sun(t).first
            val angle = -darccot((if (shafi) 1.0 else 2.0) + dtan(abs(lat - decl)))
            return angleTime(angle, t, false)
        }
        val raw = listOf(
            angleTime(18.0, 5.0, true),      // Fajr
            angleTime(0.833, 6.0, true),     // Sunrise
            noon(12.0),                      // Dhuhr
            asr(13.0),                       // Asr
            angleTime(0.833, 18.0, false),   // Maghrib
            angleTime(18.0, 18.0, false),    // Isha
        )
        return raw.map { h ->
            val hours = fixHour(h + offset - lng / 15.0)
            val minutes = floor(hours * 60.0 + 0.5).toInt() % (24 * 60)
            LocalTime.of(minutes / 60, minutes % 60)
        }
    }

    fun today(context: Context, date: LocalDate? = null): List<LocalTime> {
        val c = city(context)
        val zone = ZoneId.of(c.zone)
        return forDay(date ?: LocalDate.now(zone), c.lat, c.lng, zone, shafi(context))
    }

    /** The next prayer (Sunrise is skipped) and when it is, e.g. "Asr at 3:38 PM". */
    fun next(context: Context): Pair<String, LocalDateTime> {
        val c = city(context)
        val zone = ZoneId.of(c.zone)
        val now = LocalDateTime.now(zone)
        for (day in 0..1) {
            val date = now.toLocalDate().plusDays(day.toLong())
            val times = forDay(date, c.lat, c.lng, zone, shafi(context))
            for (i in times.indices) {
                if (i == 1) continue
                val at = date.atTime(times[i])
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
    fun waqts(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false): List<Waqt> {
        val t = forDay(date, lat, lng, zone, shafi)
        val nextFajr = forDay(date.plusDays(1), lat, lng, zone, shafi)[0]
        fun at(x: LocalTime) = date.atTime(x)
        return listOf(
            Waqt("Fajr", at(t[0]), at(t[1])),
            Waqt("Dhuhr", at(t[2]), at(t[3])),
            Waqt("Asr", at(t[3]), at(t[4])),
            Waqt("Maghrib", at(t[4]), at(t[5])),
            Waqt("Isha", at(t[5]), date.plusDays(1).atTime(nextFajr)),
        )
    }

    /** The times to avoid praying: about 15 minutes after sunrise, about 10 minutes before Dhuhr (zawal), about 15 minutes before sunset. */
    fun avoid(date: LocalDate, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false): List<Avoid> {
        val t = forDay(date, lat, lng, zone, shafi)
        fun at(x: LocalTime) = date.atTime(x)
        return listOf(
            Avoid("Sunrise", at(t[1]), at(t[1]).plusMinutes(15)),
            Avoid("Zawal (midday)", at(t[2]).minusMinutes(10), at(t[2])),
            Avoid("Sunset", at(t[4]).minusMinutes(15), at(t[4])),
        )
    }

    /** The waqt you're in now (Isha after midnight belongs to the day before), or null between sunrise and Dhuhr. */
    fun current(now: LocalDateTime, lat: Double, lng: Double, zone: ZoneId, shafi: Boolean = false): Waqt? =
        (waqts(now.toLocalDate().minusDays(1), lat, lng, zone, shafi).takeLast(1) + waqts(now.toLocalDate(), lat, lng, zone, shafi))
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
