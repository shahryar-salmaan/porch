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
import com.porch.app.data.MiniApps
import com.porch.app.data.MiniEvent
import com.porch.app.data.MiniNote
import com.porch.app.data.MiniStreak
import com.porch.app.data.MiniTask
import com.porch.app.data.StreakLog
import com.porch.app.ui.apps.StreakMath
import com.porch.app.ui.apps.balances
import com.porch.app.ui.apps.cardOf
import com.porch.app.ui.apps.cardsDue
import com.porch.app.ui.apps.on
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Reminders for tasks with a time, calendar events, and notes with a reminder, worked out on
 * the phone so they work offline. The coming ones are kept in a small list on the phone; only
 * the next is set with Android, and when it rings the one after is set (again after a restart).
 * All-day events remind at 8 in the morning.
 */
object Reminders {
    private const val CHANNEL = "reminders"
    private const val MORNING = 8
    private fun prefs(c: Context) = c.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    data class Item(val at: Long, val title: String, val text: String, val app: String, val key: String)

    /** The reminders due from now on, earliest first (at most 60, two weeks ahead). */
    fun upcoming(
        tasks: List<MiniTask>, events: List<MiniEvent>, notes: List<MiniNote>, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault(),
        streaks: List<MiniStreak> = emptyList(), streakLogs: List<StreakLog> = emptyList(), plans: List<com.porch.app.data.WalletPlan> = emptyList(),
    ): List<Item> {
        val out = mutableListOf<Item>()
        val today = now.atZone(zone).toLocalDate()
        fun time(s: String?) = s?.let { runCatching { LocalTime.parse(it.take(8)) }.getOrNull() }
        for (t in tasks) {
            if (t.done || t.deleted) continue
            val d = t.dueOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
            val tm = time(t.dueTime) ?: continue
            out += Item(d.atTime(tm).atZone(zone).toInstant().toEpochMilli(), t.title.ifBlank { "Task" }, "Task due now", "tasks", "t:${t.id}:$d")
        }
        for (e in events) {
            if (e.deleted || e.remindMin == -1) continue
            for (i in 0..15) {
                val d = today.plusDays(i.toLong())
                if (!e.on(d) || e.on(d.minusDays(1)) && e.repeat == "none") continue   // only the first day of a multi-day event
                val tm = time(e.startTime)
                val before = e.remindMin ?: 0
                val at = d.atTime(tm ?: LocalTime.of(MORNING, 0)).atZone(zone).toInstant().toEpochMilli() - before * 60_000L
                val text = when {
                    before == 0 -> if (tm == null) "Today" else "Starts now"
                    before >= 1440 -> if (before == 1440) "Tomorrow" else "In ${before / 1440} days"
                    before >= 60 -> "Starts in " + if (before == 60) "an hour" else "${before / 60} hours"
                    else -> "Starts in $before minutes"
                }
                out += Item(at, e.title.ifBlank { "Event" }, text, "calendar", "e:${e.id}:$d")
            }
        }
        for (n in notes) {
            if (n.deleted || n.archived) continue
            val at = com.porch.app.data.parseInstant(n.reminderAt) ?: continue
            out += Item(at.toEpochMilli(), n.title.ifBlank { n.body.take(60).ifBlank { "Note" } }, "Note reminder", "notes", "n:${n.id}:${at.toEpochMilli()}")
        }
        // The Wallet: what is due, never how much and never with whom, since a notification can show on the lock screen.
        for (p in plans) {
            if (p.deleted || p.done || !p.remind || p.kind !in setOf("bill", "lent", "borrowed") || p.kind == "bill" && p.auto) continue
            val d = p.nextOn?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: continue
            out += Item(d.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), if (p.kind == "bill") p.name.ifBlank { "Wallet" } else "Wallet",
                if (p.kind != "bill") "Something you lent or borrowed is due back today" else if (p.flow == "income") "Expected today" else "Due today", "wallet", "w:${p.id}:$d")
            // a card also the day before: banks can take a day
            if (cardOf(p) != null) out += Item(d.minusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli(), p.name.ifBlank { "Wallet" }, "Due tomorrow", "wallet", "w:${p.id}:$d:before")
        }
        // Streaks: they never say what you're quitting, since a notification can show on the lock screen.
        for (st in streaks) {
            if (st.deleted || st.archived) continue
            time(st.reminderTime)?.let { tm ->
                for (i in 0..14) {
                    val d = today.plusDays(i.toLong())
                    if (i == 0 && StreakMath.checkedIn(st, streakLogs, d, zone)) continue
                    out += Item(d.atTime(tm).atZone(zone).toInstant().toEpochMilli(), "Streaks", "Time for your daily check-in", "streaks", "s:${st.id}:$d")
                }
            }
            val began = StreakMath.currentStart(st, streakLogs)
            for (m in StreakMath.milestones + listOf(730, 1095)) {
                val at = began.plusSeconds(m * 86400L)
                out += Item(at.toEpochMilli(), "Streaks", "You reached a new milestone 🎉",
                    "streaks", "m:${st.id}:$m:${began.toEpochMilli()}")
            }
        }
        val from = now.toEpochMilli()
        val until = from + 15L * 24 * 3600 * 1000
        return out.filter { it.at in (from + 1)..until }.sortedBy { it.at }.take(100)
    }

    /** What the reminders of cards need. The entries can be many, so they are read only when a card has a day to pay, and news is asked for once a day at most. */
    suspend fun openCards(profileId: String) {
        val day = 24 * 3600_000L
        MiniApps.accounts.open(profileId, day)
        if (MiniApps.accounts.rows.value.none { it.dueDay != null && !it.archived }) return
        kotlinx.coroutines.delay(1500)   // after what is on the screen
        MiniApps.entries.open(profileId, day)
    }

    private fun cards(): List<com.porch.app.data.WalletPlan> {
        val accounts = MiniApps.accounts.rows.value; val entries = MiniApps.entries.rows.value
        if (MiniApps.entries.openFor == null || MiniApps.entries.openFor != MiniApps.accounts.openFor || accounts.none { it.dueDay != null }) return emptyList()
        return cardsDue(accounts, balances(accounts, entries), entries, LocalDate.now())
    }

    /** Keep the reminders in step with tasks, events and notes while you're signed in. */
    @OptIn(FlowPreview::class)
    fun watch(c: Context) {
        val app = c.applicationContext
        com.porch.app.data.MiniTable.scope.launch {
            combine(MiniApps.tasks.rows, MiniApps.events.rows, MiniApps.notes.rows, MiniApps.streaks.rows, MiniApps.streakLogs.rows) { t, e, n, s, l -> listOf(t, e, n, s, l) }
                .combine(MiniApps.plans.rows) { l, p -> l + listOf(p) }
                .combine(combine(MiniApps.accounts.rows, MiniApps.entries.rows) { _, _ -> }) { l, _ -> l }   // cards to pay
                .debounce(800)
                .collect { all ->
                    if (com.porch.app.data.ViewAs.on) return@collect   // somebody else's tasks never ring on your phone
                    // nothing loaded yet (the app is just starting, maybe for this very alarm): keep what's saved
                    if (MiniApps.tasks.openFor == null || MiniApps.events.openFor == null || MiniApps.notes.openFor == null) return@collect
                    @Suppress("UNCHECKED_CAST")
                    save(app, upcoming(all[0] as List<MiniTask>, all[1] as List<MiniEvent>, all[2] as List<MiniNote>,
                        streaks = if (MiniApps.streaks.openFor == null) emptyList() else all[3] as List<MiniStreak>,
                        streakLogs = all[4] as List<StreakLog>, plans = if (MiniApps.plans.openFor == null) emptyList() else all[5] as List<com.porch.app.data.WalletPlan> + cards()))
                }
        }
    }

    private fun save(c: Context, items: List<Item>) {
        prefs(c).edit().putString("items", json.encodeToString(ListSerializer(Item.serializer()), items)).apply()
        schedule(c)
    }

    private fun load(c: Context): List<Item> =
        prefs(c).getString("items", null)?.let { runCatching { json.decodeFromString(ListSerializer(Item.serializer()), it) }.getOrNull() } ?: emptyList()

    /** Signing out: forget them all. */
    fun clear(c: Context) { prefs(c).edit().clear().apply(); schedule(c) }

    fun schedule(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(c, 4200, Intent(c, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        am.cancel(pi)
        val next = load(c).firstOrNull { it.at > System.currentTimeMillis() } ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.at, pi)
    }

    /** The alarm rang: show what's due (allowing a little lateness), keep the rest, set the next. */
    fun ring(c: Context) {
        val now = System.currentTimeMillis()
        val (due, later) = load(c).partition { it.at <= now + 30_000 }
        if (due.isNotEmpty()) {
            if (Build.VERSION.SDK_INT >= 26) c.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply { description = "Tasks, calendar events, notes, bills and streaks" })
            due.filter { now - it.at < 6 * 3600 * 1000 }.forEach { item ->     // not ones many hours late (phone was off)
                val open = PendingIntent.getActivity(c, item.key.hashCode(),
                    Intent(Intent.ACTION_VIEW, Notifier.deepLink("apps/${item.app}"), c, com.porch.app.MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                val n = NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_porch)
                    .setContentTitle(item.title)
                    .setContentText(item.text)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .build()
                runCatching { NotificationManagerCompat.from(c).notify("reminder", item.key.hashCode(), n) }
            }
            prefs(c).edit().putString("items", json.encodeToString(ListSerializer(Item.serializer()), later)).apply()
        }
        schedule(c)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) Reminders.schedule(context)
        else Reminders.ring(context)
    }
}
