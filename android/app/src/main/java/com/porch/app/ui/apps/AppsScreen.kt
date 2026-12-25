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
import com.porch.app.ui.components.Text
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
import com.porch.app.data.MiniEvent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    Trip("Trip alarm", PorchIcons.Place, Color(0xFF4C5BD4)),
    Streaks("Streaks", PorchIcons.Flame, Color(0xFFF2711C)),
    Games("Games", PorchIcons.Game, Color(0xFF8E4EC6)),
    Coins("Coins", PorchIcons.Coins, CoinGold),
    Shop("Shop", PorchIcons.Shop, Color(0xFFE0457B)),
}

/** Counts that come from the server, kept while the app is open so the tab never starts empty. */
private object AppsMemory { var who: String? = null; var coins: Long? = null; var moves = 0 }

/** "New note" and the others on the Apps tab: the app looks here when it opens and starts a new one. */
object MiniStart {
    var app: MiniApp? = null
    fun take(which: MiniApp): Boolean = (app == which).also { if (it) app = null }
}

/** One prayer in the strip on the day card. */
internal data class PrayerSpot(val name: String, val time: String, val next: Boolean, val passed: Boolean)

/** What the big tiles show before an app is opened. */
internal class AppsLook(
    val prayers: List<PrayerSpot> = emptyList(), val nextPrayer: String = "",
    val notes: List<String> = emptyList(), val noteCount: Int = 0,
    val open: Int = 0, val dueToday: Int = 0, val doneToday: Int = 0,
    val event: Pair<LocalDate, MiniEvent>? = null,
    val spent: Double? = null, val week: List<Double> = emptyList(),
    val short: Map<MiniApp, String> = emptyMap(),
)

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
    val accounts by MiniApps.accounts.rows.collectAsState()
    val streaks by MiniApps.streaks.rows.collectAsState()
    val streakLogs by MiniApps.streakLogs.rows.collectAsState()
    val birthdays by Birthdays.list.collectAsState()
    // tasks ticked here stay in view, crossed out, so a wrong tap can be undone
    var ticked by remember(me.id) { mutableStateOf(emptySet<String>()) }
    val date = now.toLocalDate()
    val today = date.toString()
    // taka only: money of different currencies is never added together
    val taka = remember(entries, accounts) { val other = accounts.filter { it.currency != "BDT" }.map { it.id }.toSet(); entries.filter { it.kind == "expense" && it.accountId !in other } }
    val spent = remember(taka, today) { cents(taka.filter { it.happenedOn.startsWith(today.take(7)) }.sumOf { it.amount }) }
    val (prayer, prayerAt) = PrayerTimes.next(com.porch.app.PorchApp.instance)
    // the chosen city can be in another time zone than the phone
    val cityNow = now.atZone(ZoneId.systemDefault()).withZoneSameInstant(PrayerTimes.zoneOf(PrayerTimes.city(com.porch.app.PorchApp.instance))).toLocalDateTime()

    val trip by com.porch.app.notify.TripAlarm.now.collectAsState()
    val day = buildList {
        trip?.takeIf { !it.test }?.let { add(DayLine("trip", MiniApp.Trip, "Trip alarm: ${it.trip.name}", it.metres?.let { m -> kmText(m) + " away" } ?: "On")) }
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
        MiniApp.Trip -> trip?.let { "On, for ${it.trip.name}" } ?: "Wakes you near your stop"
    }

    val prayers = remember(cityNow.toLocalDate(), prayerAt) {
        PrayerTimes.today(com.porch.app.PorchApp.instance).let { t -> listOf("Fajr" to t[0], "Dhuhr" to t[2], "Asr" to t[3], "Maghrib" to t[4], "Isha" to t[5]) }
            .map { (n, at) -> PrayerSpot(n, PrayerTimes.clock(if (n == prayer) prayerAt.toLocalTime() else at).substringBefore(' '), n == prayer, n != prayer && cityNow.toLocalDate().atTime(at).isBefore(cityNow)) }
    }
    val written = remember(notes) { notes.filter { !it.archived && !it.isEmpty() } }
    val look = AppsLook(
        prayers, "$prayer ${untilText(cityNow, prayerAt)}",
        // names only, never what's written: someone may be looking over your shoulder
        notes = remember(written) { written.sortedWith(compareByDescending<com.porch.app.data.MiniNote> { it.pinned }.thenByDescending { placeOf(it) }).map { it.title.trim() }.filter { it.isNotEmpty() }.take(2) }, noteCount = written.size,
        open = tasks.count { !it.done }, dueToday = tasks.count { !it.done && it.dueOn != null && it.dueOn <= today },
        doneToday = tasks.count { t -> t.done && com.porch.app.data.parseInstant(t.doneAt)?.atZone(ZoneId.systemDefault())?.toLocalDate() == date },
        event = remember(events, date) { (0L..45L).firstNotNullOfOrNull { n -> date.plusDays(n).let { d -> events.filter { it.on(d) }.minByOrNull { it.startTime ?: "" }?.let { d to it } } } },
        spent = spent.takeIf { entries.isNotEmpty() }, week = remember(taka, today) { (6L downTo 0L).map { n -> date.minusDays(n).toString().let { d -> taka.filter { it.happenedOn == d }.sumOf { it.amount } } } },
        short = mapOf(
            MiniApp.Prayer to PrayerTimes.city(com.porch.app.PorchApp.instance).name,
            MiniApp.Streaks to (streaks.filter { !it.archived }.maxOfOrNull { StreakMath.current(it, streakLogs) }?.let { StreakMath.short(it) } ?: "Start one"),
            MiniApp.Games to if (moves > 0) "Your move" else "Play", MiniApp.Coins to (coinsNow?.takeIf { it > 0 }?.let { shortMoney(it.toDouble()) } ?: "Send"), MiniApp.Shop to "Your style", MiniApp.Trip to if (trip?.test == false) "On" else "Wake up there"),
    )

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Apps", fontWeight = FontWeight.Bold) })
        AppsBody(date, day, ::line, waiting = if (moves > 0) setOf(MiniApp.Games) else emptySet(), onOpen = onOpen, onTick = { id ->
            tasks.firstOrNull { it.id == id }?.let { t ->
                ticked = ticked + id
                MiniApps.tasks.put(t.copy(done = !t.done, doneAt = if (t.done) null else java.time.Instant.now().toString()))
            }
        }, look = look, onNew = { MiniStart.app = it; onOpen(it) })
    }
}

/** The tiles in the owner's read-only view: nothing is counted before an app is opened, because opening it is logged. */
internal fun viewLine(app: MiniApp): String = when (app) {
    MiniApp.Notes, MiniApp.Tasks, MiniApp.Calendar, MiniApp.Wallet -> "Opening it is logged"
    MiniApp.Streaks -> "Always private"
    MiniApp.Prayer -> "Shows your own city"
    MiniApp.Trip -> "Your own, on this phone"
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

private const val DAY_LINES = 4
private val Big = listOf(MiniApp.Notes, MiniApp.Tasks, MiniApp.Calendar, MiniApp.Wallet)
private val TileShape = RoundedCornerShape(22.dp)

/** [look] is null in the owner's read-only view: then the tiles say nothing about what's inside. */
@Composable
internal fun AppsBody(date: LocalDate, day: List<DayLine>, line: (MiniApp) -> String, waiting: Set<MiniApp>, onOpen: (MiniApp) -> Unit, onTick: (String) -> Unit, look: AppsLook? = null, onNew: ((MiniApp) -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.lg).padding(bottom = Space.lg),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.fillMaxWidth().clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = Space.sm)) {
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Open Calendar") { onOpen(MiniApp.Calendar) }.padding(horizontal = Space.lg, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(date.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text(date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (look != null && look.prayers.isNotEmpty()) PrayerStrip(look) { onOpen(MiniApp.Prayer) }
            day.take(DAY_LINES).forEach { l -> key(l.id) { DayRow(l, onOpen = { onOpen(l.app) }, onTick = { onTick(l.id) }) } }
            val more = day.drop(DAY_LINES)
            if (more.isNotEmpty()) QuietRow("${more.size} more today") { onOpen(more.first().app) }
            else if (day.none { it.app != MiniApp.Prayer }) Text("Nothing else planned today", Modifier.padding(horizontal = Space.lg, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onNew != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(MiniApp.Notes to "Note", MiniApp.Tasks to "Task", MiniApp.Calendar to "Event", MiniApp.Wallet to "Money").forEach { (app, name) ->
                Row(Modifier.weight(1f).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClickLabel = "Add") { onNew(app) }.heightIn(min = 44.dp).semantics(mergeDescendants = true) { },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(PorchIcons.Plus, null, Modifier.size(17.dp), tint = app.tint)
                    Text(name, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        Big.chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { app -> BigTile(app, line(app), look, date, pair.any { look.has(it) }, Modifier.weight(1f).fillMaxHeight()) { onOpen(app) } }
            }
        }
        Column(Modifier.fillMaxWidth().clip(TileShape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(6.dp)) {
            (MiniApp.entries - Big.toSet()).chunked(3).forEach { three -> Row { three.forEach { app ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Open ${app.label}") { onOpen(app) }.padding(vertical = 10.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "${app.label}, ${line(app)}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        AppIcon(app, 46)
                        if (app in waiting) Box(Modifier.align(Alignment.TopEnd).size(13.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(2.dp).clip(CircleShape).background(Color(0xFFE5484D)))
                    }
                    Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(app.label, Modifier.padding(top = 7.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                        look?.short?.get(app)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = if (app in waiting) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            } } }
        }
    }
}

/** Today's five prayers in a line, the next one lit. */
@Composable
private fun PrayerStrip(look: AppsLook, onOpen: () -> Unit) {
    val teal = MiniApp.Prayer.tint
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open Prayers", onClick = onOpen).padding(horizontal = Space.md, vertical = 6.dp)) {
        Row(Modifier.padding(start = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(MiniApp.Prayer.icon, null, Modifier.size(18.dp), tint = teal)
            Text(look.nextPrayer, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            look.prayers.forEach { p ->
                val ink = if (p.next) Color.White else if (p.passed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurface
                Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (p.next) teal else Color.Transparent).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(p.name, style = MaterialTheme.typography.labelSmall, color = ink, maxLines = 1, softWrap = false)
                    Text(p.time, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun AppIcon(app: MiniApp, size: Int) =
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.32f).dp)).background(app.tint), contentAlignment = Alignment.Center) { Icon(app.icon, null, Modifier.size((size * 0.56f).dp), tint = Color.White) }

/** There is something of your own to show on the tile, so the row needs its full height. */
private fun AppsLook?.has(app: MiniApp) = this != null && when (app) {
    MiniApp.Notes -> notes.isNotEmpty(); MiniApp.Tasks -> open > 0; MiniApp.Calendar -> event != null; MiniApp.Wallet -> spent != null; else -> false
}

/** Notes, Tasks, Calendar and Wallet: a look at what's inside. */
@Composable
private fun BigTile(app: MiniApp, line: String, look: AppsLook?, date: LocalDate, tall: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun Big(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    @Composable fun Small(text: String, lines: Int = 1) = Text(text, style = MaterialTheme.typography.bodySmall, color = quiet, maxLines = lines, overflow = TextOverflow.Ellipsis)
    Column(modifier.clip(TileShape).background(app.tint.copy(alpha = 0.12f)).clickable(onClickLabel = "Open ${app.label}", onClick = onClick).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, 32)
            Text(app.label, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.heightIn(min = if (tall) 52.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            when {
                app == MiniApp.Notes && look != null && look.notes.isNotEmpty() -> {
                    look.notes.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    (look.noteCount - look.notes.size).let { if (it > 0) Small("and $it more") }
                }
                app == MiniApp.Tasks && look != null && look.open > 0 -> {
                    Big("${look.open} to do")
                    if (look.dueToday > 0) {
                        val all = look.dueToday + look.doneToday
                        Box(Modifier.padding(vertical = 3.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(app.tint.copy(alpha = 0.25f))) {
                            Box(Modifier.fillMaxWidth(look.doneToday / all.toFloat()).fillMaxHeight().clip(CircleShape).background(app.tint)) }
                        Small("${look.dueToday} for today")
                    } else Small("Nothing due today")
                }
                app == MiniApp.Calendar && look?.event != null -> look.event.let { (d, e) ->
                    Text(e.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Small((if (d == date) "Today" else dayLabel(d)) + (parseTime(e.startTime)?.let { ", " + PrayerTimes.clock(it) } ?: ""))
                }
                app == MiniApp.Wallet && look?.spent != null -> {
                    Big("৳${money(look.spent)}")
                    Row(verticalAlignment = Alignment.Bottom) {
                        Box(Modifier.weight(1f)) { Small("this month") }
                        val top = look.week.maxOrNull() ?: 0.0
                        if (top > 0) Row(Modifier.height(22.dp).clearAndSetSemantics { contentDescription = "The last 7 days" }, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                            look.week.forEachIndexed { i, v -> Box(Modifier.size(5.dp, (3 + 19 * (v / top)).dp).clip(CircleShape).background(app.tint.copy(alpha = if (i == look.week.lastIndex) 1f else 0.5f))) }
                        }
                    }
                }
                else -> Small(line, 2)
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
