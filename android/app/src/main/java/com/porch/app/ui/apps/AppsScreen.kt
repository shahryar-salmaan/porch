package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.MiniApps
import com.porch.app.ui.theme.Space
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.IconButton
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The mini apps Porch has: where each opens, and a line about what's in it today. */
enum class MiniApp(val label: String, val icon: ImageVector, val tint: Color) {
    Notes("Notes", PorchIcons.Note, Color(0xFFF5B700)),
    Tasks("Tasks", PorchIcons.Done, Color(0xFF2F80ED)),
    Calendar("Calendar", PorchIcons.Calendar, Color(0xFFE5484D)),
    Wallet("Wallet", PorchIcons.Wallet, Color(0xFF1FA35B)),
    Prayer("Prayers", Icons.Outlined.Mosque, Color(0xFF0E8C8C)),
    Streaks("Streaks", PorchIcons.Flame, Color(0xFFF2711C)),
    Games("Games", PorchIcons.Game, Color(0xFF8E4EC6)),
    Coins("Coins", PorchIcons.Coins, CoinGold),
    Shop("Shop", PorchIcons.Shop, Color(0xFFE0457B)),
}

/** Counts that come from the server, kept while the app is open so the tab never starts empty. */
private object AppsMemory { var who: String? = null; var coins: Long? = null; var moves = 0 }

/** One line of the day: a prayer, birthday, event or task. */
internal data class DayLine(val id: String, val app: MiniApp, val title: String, val detail: String, val done: Boolean? = null, val late: Boolean = false)

/** The Apps tab: your day on top, then every mini app. The planner parts work offline. */
@Composable
fun AppsScreen(onOpen: (MiniApp) -> Unit) {
    val me = AppState.me ?: return
    if (com.porch.app.data.ViewAs.on) {
        // The privacy page promises Streaks is never shown; the database doesn't show it either.
        AppsBody(LocalDate.now(), listOf(DayLine("their-day", MiniApp.Calendar, "Their day", "Open Calendar")), ::viewLine, emptySet(),
            onOpen = { if (it == MiniApp.Streaks) AppState.toast("Streaks is always private, so it isn't part of this view.") else onOpen(it) }, onTick = {})
        return
    }
    if (AppsMemory.who != me.id) { AppsMemory.who = me.id; AppsMemory.coins = null; AppsMemory.moves = 0 }
    var coinsNow by remember(me.id) { mutableStateOf(AppsMemory.coins) }
    var moves by remember(me.id) { mutableIntStateOf(AppsMemory.moves) }
    LaunchedEffect(me.id) {
        MiniApps.notes.open(me.id); MiniApps.tasks.open(me.id); MiniApps.events.open(me.id)
        MiniApps.accounts.open(me.id); MiniApps.entries.open(me.id)
        MiniApps.streaks.open(me.id); MiniApps.streakLogs.open(me.id)
        MiniApps.cleanup()
        launch { Birthdays.load(me.id) }
        launch { attempt { Repo.myCoins() }.onSuccess { if (AppsMemory.who == me.id) { AppsMemory.coins = it.balance; lastBalance = it.balance }; coinsNow = it.balance } }
        attempt {
            Repo.myGames().count { it.status == "playing" && it.turnId() == me.id && me.id !in it.hiddenBy } +
                Repo.myLudo().count { it.status == "playing" && it.players.getOrNull(it.turn) == me.id && me.id !in it.hiddenBy }
        }.onSuccess { if (AppsMemory.who == me.id) AppsMemory.moves = it; moves = it }
    }
    // the clock on the day card: once a minute, only while this tab is on screen
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { now = LocalDateTime.now(); delay(60_000L - System.currentTimeMillis() % 60_000L) } }
    }
    val notes by MiniApps.notes.rows.collectAsState()
    val tasks by MiniApps.tasks.rows.collectAsState()
    val events by MiniApps.events.rows.collectAsState()
    val entries by MiniApps.entries.rows.collectAsState()
    val streaks by MiniApps.streaks.rows.collectAsState()
    val streakLogs by MiniApps.streakLogs.rows.collectAsState()
    val birthdays by Birthdays.list.collectAsState()
    // tasks ticked here stay in view, crossed out, so a wrong tap can be undone
    var ticked by remember(me.id) { mutableStateOf(emptySet<String>()) }
    val date = now.toLocalDate()
    val today = date.toString()
    val spent = entries.filter { it.kind == "expense" && it.happenedOn.startsWith(today.take(7)) }.sumOf { it.amount }
    val (prayer, prayerAt) = PrayerTimes.next(com.porch.app.PorchApp.instance)
    // the chosen city can be in another time zone than the phone
    val cityNow = now.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneId.of(PrayerTimes.city(com.porch.app.PorchApp.instance).zone)).toLocalDateTime()

    val day = buildList {
        add(DayLine("prayer", MiniApp.Prayer, prayer, "${PrayerTimes.clock(prayerAt.toLocalTime())} · ${untilText(cityNow, prayerAt)}"))
        birthdays.filter { b -> parseDate(b.nextBirthday)?.let { it.month == date.month && it.dayOfMonth == date.dayOfMonth } == true }
            .forEach { add(DayLine("b-${it.username}", MiniApp.Calendar, "${it.displayName}'s birthday", "Today")) }
        events.filter { it.on(date) }.sortedBy { it.startTime ?: "" }
            .forEach { add(DayLine("e-${it.id}", MiniApp.Calendar, it.title, parseTime(it.startTime)?.let(PrayerTimes::clock) ?: "All day")) }
        tasks.filter { it.dueOn != null && it.dueOn <= today && (!it.done || it.id in ticked) }.sortedWith(compareBy({ it.dueOn }, { it.dueTime ?: "9" }, { -it.priority }))
            .forEach { t ->
                val due = parseDate(t.dueOn)
                val late = !t.done && due != null && due < date
                add(DayLine(t.id, MiniApp.Tasks, t.title, if (late) "Due " + if (due == date.minusDays(1)) "yesterday" else dayLabel(due) else parseTime(t.dueTime)?.let(PrayerTimes::clock) ?: "Today", done = t.done, late = late))
            }
    }

    fun line(app: MiniApp): String = when (app) {
        MiniApp.Notes -> notes.count { !it.archived }.let { if (it == 0) "Ideas, lists, anything" else if (it == 1) "1 note" else "$it notes" }
        MiniApp.Tasks -> tasks.count { !it.done }.let { if (it == 0) "Plan your day" else "$it to do" }
        MiniApp.Calendar -> (1L..7L).firstNotNullOfOrNull { n -> date.plusDays(n).let { d -> events.firstOrNull { it.on(d) }?.let { "${dayLabel(d)}: ${it.title}" } } } ?: "Your month and events"
        MiniApp.Wallet -> if (entries.isEmpty()) "Track your money" else "৳${money(spent)} this month"
        MiniApp.Prayer -> PrayerTimes.city(com.porch.app.PorchApp.instance).name
        // no names here: someone glancing at the screen shouldn't learn what you're quitting
        MiniApp.Streaks -> streaks.filter { !it.archived }.let { live ->
            if (live.isEmpty()) "Count your clean days"
            else "Best now: " + StreakMath.short(live.maxOf { StreakMath.current(it, streakLogs) })
        }
        MiniApp.Games -> if (moves == 0) "Alone or with friends" else if (moves == 1) "Your move in 1 game" else "Your move in $moves games"
        MiniApp.Coins -> coinsNow?.takeIf { it > 0 }?.let { if (it == 1L) "You have 1" else "You have ${coins(it)}" } ?: "Send some to a friend"
        MiniApp.Shop -> "Frames, names and themes"
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Apps", fontWeight = FontWeight.Bold) })
        AppsBody(date, day, ::line, waiting = if (moves > 0) setOf(MiniApp.Games) else emptySet(), onOpen = onOpen, onTick = { id ->
            tasks.firstOrNull { it.id == id }?.let { t ->
                ticked = ticked + id
                MiniApps.tasks.put(t.copy(done = !t.done, doneAt = if (t.done) null else java.time.Instant.now().toString()))
            }
        })
    }
}

/** The tiles in the owner's read-only view: nothing is counted before an app is opened, because opening it is logged. */
internal fun viewLine(app: MiniApp): String = when (app) {
    MiniApp.Notes, MiniApp.Tasks, MiniApp.Calendar, MiniApp.Wallet -> "Opening it is logged"
    MiniApp.Streaks -> "Always private"
    MiniApp.Prayer -> "Shows your own city"
    else -> "Open"
}

/** "in 2 h 36 min", "in 5 min", "now". */
internal fun untilText(now: LocalDateTime, at: LocalDateTime): String {
    // seconds don't count: 11:56:40 is "in 1 min" from 11:57, as the clock shows it
    val m = Duration.between(now.truncatedTo(ChronoUnit.MINUTES), at.truncatedTo(ChronoUnit.MINUTES)).toMinutes()
    return when {
        m <= 0 -> "now"
        m < 60 -> "in $m min"
        m % 60 == 0L -> "in ${m / 60} h"
        else -> "in ${m / 60} h ${m % 60} min"
    }
}

private const val DAY_LINES = 5

@Composable
internal fun AppsBody(date: LocalDate, day: List<DayLine>, line: (MiniApp) -> String, waiting: Set<MiniApp>, onOpen: (MiniApp) -> Unit, onTick: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg).padding(bottom = Space.lg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = Space.sm)) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open Calendar") { onOpen(MiniApp.Calendar) }.padding(horizontal = Space.lg, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(date.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            day.take(DAY_LINES).forEach { l -> key(l.id) { DayRow(l, onOpen = { onOpen(l.app) }, onTick = { onTick(l.id) }) } }
            val more = day.drop(DAY_LINES)
            if (more.isNotEmpty()) QuietRow("${more.size} more today") { onOpen(more.first().app) }
            else if (day.none { it.app != MiniApp.Prayer }) QuietRow("Nothing planned. Add a task") { onOpen(MiniApp.Tasks) }
        }
        MiniApp.entries.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { app -> AppTile(app, line(app), app in waiting, Modifier.weight(1f).fillMaxHeight()) { onOpen(app) } }
            }
        }
    }
}

@Composable
private fun QuietRow(text: String, onClick: () -> Unit) =
    Text(text, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 60.dp, end = Space.lg, top = 12.dp, bottom = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun DayRow(l: DayLine, onOpen: () -> Unit, onTick: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${l.app.label}", onClick = onOpen).heightIn(min = 48.dp).padding(start = 6.dp, end = Space.lg), verticalAlignment = Alignment.CenterVertically) {
        if (l.done != null) IconButton(onClick = onTick) {
            Icon(if (l.done) Icons.Filled.CheckCircle else PorchIcons.Circle, if (l.done) "Mark not done" else "Mark done", Modifier.size(24.dp), tint = if (l.done) l.app.tint else MaterialTheme.colorScheme.outline)
        } else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(l.app.icon, null, Modifier.size(22.dp), tint = l.app.tint) }
        Text(l.title, Modifier.weight(1f).padding(start = 6.dp, end = Space.sm), maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (l.done == true) quiet else MaterialTheme.colorScheme.onSurface, textDecoration = if (l.done == true) TextDecoration.LineThrough else null)
        Text(l.detail, style = MaterialTheme.typography.bodySmall, color = if (l.late) MaterialTheme.colorScheme.error else quiet, maxLines = 1)
    }
}

@Composable
private fun AppTile(app: MiniApp, line: String, waiting: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(app.tint.copy(alpha = 0.12f)).clickable(onClickLabel = "Open ${app.label}", onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(app.tint), contentAlignment = Alignment.Center) {
                Icon(app.icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(app.label, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(line, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (waiting) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (waiting) FontWeight.Bold else null)
    }
}

/** 1234.5 → "1,234.50"; whole numbers without decimals. */
fun money(v: Double): String {
    val f = java.text.DecimalFormat(if (v % 1.0 == 0.0) "#,##0" else "#,##0.00")
    return f.format(v)
}

/** A mini app that isn't ready yet. */
@Composable
fun ComingSoon(app: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
            title = { Text(app.replaceFirstChar { it.uppercase() }) },
        )
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Coming soon", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
