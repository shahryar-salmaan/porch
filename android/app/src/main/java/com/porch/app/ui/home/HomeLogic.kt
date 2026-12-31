package com.porch.app.ui.home

import com.porch.app.data.ChatSummary
import com.porch.app.data.parseInstant
import com.porch.app.ui.apps.MiniApp
import java.time.Instant
import java.time.LocalTime

// What your own Home works out without drawing anything. The website does the same (src/lib/homePage.js).

internal fun greeting(hour: Int) = when (hour) { in 4..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

/** The first word of a name; a name that starts with something very short ("Md. Rahim", "A K") stays whole. */
internal fun callName(name: String) = name.trim().split(Regex("\\s+")).let { if (it.first().trimEnd('.').length < 3) name.trim() else it.first() }

/** Chats on Home: [news] have something new (never muted ones or requests), [more] is how many others do; [recent] is who you wrote with last. */
internal class HomeChats(val news: List<ChatSummary>, val more: Int, val recent: List<ChatSummary>)
internal fun homeChats(chats: List<ChatSummary>, now: Instant): HomeChats {
    val mine = chats.filter { it.requestState == "open" }.sortedByDescending { it.lastMessageAt.orEmpty() }
    val new = mine.filter { it.unread > 0 && parseInstant(it.mutedUntil)?.isAfter(now) != true }
    return HomeChats(new.take(3), maxOf(0, new.size - 3), if (new.isEmpty()) mine.filter { it.lastMessageAt != null }.take(5) else emptyList())
}

/** The day in a few lines: how many and when, never a title or an amount (Home stands open for everyone to see). */
internal fun homeToday(tasks: Int, late: Int, events: List<LocalTime?>, now: LocalTime, bills: Int): List<Pair<MiniApp, String>> = buildList {
    if (tasks > 0) add(MiniApp.Tasks to (if (tasks == 1) "1 task" else "$tasks tasks") + (if (late == 0) " for today" else if (late == tasks) ", late" else ", $late late"))
    if (events.isNotEmpty()) {
        val next = events.filterNotNull().filter { it >= now }.minOrNull()
        add(MiniApp.Calendar to (if (events.size == 1) "1 event today" else "${events.size} events today") + (next?.let { ", " + (if (events.size == 1) "at " else "next at ") + com.porch.app.ui.apps.PrayerTimes.clock(it) } ?: ""))
    }
    if (bills > 0) add(MiniApp.Wallet to if (bills == 1) "1 bill to pay" else "$bills bills to pay")
}
