package com.porch.app.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.porch.app.R
import com.porch.app.ui.apps.PrayerTimes
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Prayer reminders, worked out on the phone: only the next one is set, and when it rings
 * the one after is set (also after the phone restarts). Android may deliver it a few
 * minutes late to save battery.
 */
object PrayerAlarm {
    private const val CHANNEL = "prayer"
    private fun prefs(c: Context) = c.getSharedPreferences("prayer", Context.MODE_PRIVATE)

    /** Which prayers remind you (Fajr, Dhuhr, Asr, Maghrib, Isha); none at first. */
    fun enabled(c: Context): Set<String> = prefs(c).getStringSet("remind", emptySet()) ?: emptySet()
    fun setEnabled(c: Context, names: Set<String>) { prefs(c).edit().putStringSet("remind", names).apply(); schedule(c) }

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(c, 4100, Intent(c, PrayerReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        val on = enabled(c)
        if (on.isEmpty()) return
        val city = PrayerTimes.city(c)
        val zone = PrayerTimes.zoneOf(city)
        val now = LocalDateTime.now(zone)
        for (day in -1..2) {
            val date = now.toLocalDate().plusDays(day.toLong())
            val times = PrayerTimes.moments(date, city.lat, city.lng, zone, PrayerTimes.shafi(c), PrayerTimes.method(c))
            for (i in times.indices) {
                val name = PrayerTimes.names[i]
                if (name !in on) continue
                val at = times[i]
                if (!at.isAfter(now)) continue
                prefs(c).edit().putString("next", name).apply()
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.atZone(zone).toInstant().toEpochMilli(), pi)
                return
            }
        }
    }

    fun notify(c: Context) {
        val name = prefs(c).getString("next", null) ?: return
        if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Prayer times", NotificationManager.IMPORTANCE_HIGH).apply { description = "A reminder when it's time to pray" })
        val open = PendingIntent.getActivity(c, 4101, Intent(Intent.ACTION_VIEW, Notifier.deepLink("apps/prayer"), c, com.porch.app.MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_porch)
            .setContentTitle("It's time for $name")
            .setContentText(PrayerTimes.city(c).name)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { NotificationManagerCompat.from(c).notify("prayer", 1, n) }
    }
}

class PrayerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_TIMEZONE_CHANGED) PrayerAlarm.notify(context)
        PrayerAlarm.schedule(context)
    }
}
