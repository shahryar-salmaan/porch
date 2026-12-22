package com.porch.app.ui.apps

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.MiniApps
import com.porch.app.data.MiniStreak
import com.porch.app.data.StreakLog
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val StreakOrange = Color(0xFFF2711C)
private val StreakGreen = Color(0xFF1FA35B)
private val StreakRed = Color(0xFFE5484D)

/** Common things people quit, to start a streak in one tap. */
private val suggestions = listOf(
    "🚭" to "Smoking", "🍺" to "Alcohol", "💊" to "Drugs", "🙈" to "Adult content", "📱" to "Social media",
    "🎰" to "Gambling", "🎮" to "Gaming", "🍬" to "Sugar", "🍔" to "Junk food", "☕" to "Caffeine", "💸" to "Impulse buying",
)
private val quickEmojis = listOf("🚭", "🍺", "💊", "🙈", "📱", "🎰", "🎮", "🍬", "🍔", "☕", "💸", "🌿", "💪", "🌱", "⭐", "🔥")
private val moods = listOf("😞", "😕", "😐", "🙂", "😄")

private fun zone(): ZoneId = ZoneId.systemDefault()
private fun nowIso(): String = Instant.now().toString()

/**
 * Streaks: a private counter for people quitting something. Clean time ticks live, a relapse
 * starts a new try (kindly), daily check-ins, milestones, a calendar of clean days, and an
 * "I need help now" corner. Only you can see any of it.
 */
@Composable
fun StreaksScreen(onBack: () -> Unit, onOpenChats: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.streaks.open(me.id); MiniApps.streakLogs.open(me.id) }
    val streaks by MiniApps.streaks.rows.collectAsState()
    val logs by MiniApps.streakLogs.rows.collectAsState()
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<MiniStreak?>(null) }
    var help by rememberSaveable { mutableStateOf(false) }
    var checkingIn by remember { mutableStateOf<MiniStreak?>(null) }
    val now by produceState(Instant.now()) { while (true) { value = Instant.now(); delay(1000) } }

    val open = openId?.let { id -> streaks.firstOrNull { it.id == id } }
    if (open != null) {
        androidx.activity.compose.BackHandler { openId = null }
        StreakDetail(open, logs, now, onBack = { openId = null }, onEdit = { editing = open }, onHelp = { help = true })
    } else {
        StreakList(streaks, logs, now, onBack, onOpen = { openId = it.id }, onHelp = { help = true },
            onNew = { name, emoji -> editing = MiniStreak(MiniApps.newId(), me.id, name, emoji, startedAt = nowIso(), position = streaks.size) },
            onCheckIn = { checkingIn = it })
    }
    editing?.let { s ->
        EditStreakSheet(s, isNew = streaks.none { it.id == s.id }, onDismiss = { editing = null }, onDeleted = { openId = null; editing = null }) { saved ->
            MiniApps.streaks.put(saved); editing = null
        }
    }
    checkingIn?.let { s -> CheckInSheet(s, onDismiss = { checkingIn = null }) }
    if (help) HelpSheet(streaks.filter { !it.archived }, onDismiss = { help = false }, onOpenChats = { help = false; onOpenChats() })
}

// The list ---------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun StreakList(
    streaks: List<MiniStreak>, logs: List<StreakLog>, now: Instant, onBack: () -> Unit,
    onOpen: (MiniStreak) -> Unit, onHelp: () -> Unit, onNew: (String, String) -> Unit, onCheckIn: (MiniStreak) -> Unit,
) {
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val live = streaks.filter { !it.archived }.sortedWith(compareBy({ it.position }, { it.createdAt ?: "" }))
    val archived = streaks.filter { it.archived }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Streaks", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = onHelp) {
                        Icon(Icons.Outlined.FavoriteBorder, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Need help?")
                    }
                },
            )
        },
        floatingActionButton = { if (live.isNotEmpty()) FloatingActionButton(onClick = { onNew("", "") }) { Icon(Icons.Filled.Add, "New streak") } },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = Space.lg, end = Space.lg, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(Space.md)) {
            if (live.isEmpty()) item {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(Brush.linearGradient(listOf(StreakOrange, Color(0xFFE5484D)))).padding(Space.xl),
                ) {
                    Text("🌱", fontSize = 40.sp)
                    Spacer(Modifier.height(Space.sm))
                    Text("Every clean day counts", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text("Count your time free from a habit or an addiction, check in each day, and see how far you've come. If you slip, you simply start again: that counts too.",
                        color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (live.isEmpty()) item {
                Column {
                    Text("What would you like to quit?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(Space.sm))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestions.forEach { (e, n) ->
                            Row(
                                Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable(onClickLabel = "Start a streak for $n") { onNew(n, e) }.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) { Text(e); Spacer(Modifier.width(6.dp)); Text(n, style = MaterialTheme.typography.labelLarge) }
                        }
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                                .clickable { onNew("", "") }.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { Icon(Icons.Filled.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Something else", style = MaterialTheme.typography.labelLarge) }
                    }
                }
            }
            items(live, key = { it.id }) { s -> StreakCard(s, logs, now, onClick = { onOpen(s) }, onCheckIn = { onCheckIn(s) }) }
            if (archived.isNotEmpty()) item {
                TextButton(onClick = { showArchived = !showArchived }) { Text(if (showArchived) "Hide archived" else "Archived (${archived.size})") }
            }
            if (showArchived) items(archived, key = { it.id }) { s -> StreakCard(s, logs, now, onClick = { onOpen(s) }, onCheckIn = null) }
            item {
                Row(Modifier.fillMaxWidth().padding(top = Space.sm), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text("Private: only you can see your streaks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun StreakCard(s: MiniStreak, logs: List<StreakLog>, now: Instant, onClick: () -> Unit, onCheckIn: (() -> Unit)?) {
    val d = StreakMath.current(s, logs, now)
    val days = d.toDays()
    val next = StreakMath.nextMilestone(days)
    val prev = StreakMath.previousMilestone(days)
    val progress = ((d.seconds / 86400.0 - prev) / (next - prev)).toFloat().coerceIn(0f, 1f)
    val checked = StreakMath.checkedIn(s, logs, LocalDate.now(zone()))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClickLabel = "Open ${s.name}", onClick = onClick).padding(Space.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Ring(progress, Modifier.fillMaxSize(), stroke = 5.dp)
            Text(s.emoji.ifBlank { "🔥" }, fontSize = 26.sp)
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (days >= 1) "$days" else "%d:%02d".format(d.toHours(), d.toMinutes() % 60), fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                Text(if (days >= 1) (if (days == 1L) "day" else "days") + "  " + "%02d:%02d:%02d".format(d.toHours() % 24, d.toMinutes() % 60, d.seconds % 60) else "hours",
                    Modifier.padding(bottom = 5.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Next: ${StreakMath.plural(next.toLong(), "day")} · best ${StreakMath.short(StreakMath.longest(s, logs, now))}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (onCheckIn != null) {
            if (checked) Text("✓ Today", Modifier.padding(start = 6.dp), color = StreakGreen, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            else TextButton(onClick = onCheckIn) { Text("Check in") }
        }
    }
}

/** A progress ring; the part done in the streaks colour. */
@Composable
private fun Ring(progress: Float, modifier: Modifier, stroke: androidx.compose.ui.unit.Dp, color: Color = StreakOrange) {
    val shown by animateFloatAsState(progress, tween(700, easing = FastOutSlowInEasing), label = "ring")
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier) {
        val w = stroke.toPx()
        val box = Size(size.width - w, size.height - w)
        val at = Offset(w / 2, w / 2)
        drawArc(track, 0f, 360f, false, at, box, style = Stroke(w))
        drawArc(color, -90f, 360f * shown, false, at, box, style = Stroke(w, cap = StrokeCap.Round))
    }
}

// One streak ---------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StreakDetail(s: MiniStreak, logs: List<StreakLog>, now: Instant, onBack: () -> Unit, onEdit: () -> Unit, onHelp: () -> Unit) {
    val mine = logs.filter { it.streakId == s.id }
    val d = StreakMath.current(s, logs, now)
    val days = d.toDays()
    val next = StreakMath.nextMilestone(days)
    val prev = StreakMath.previousMilestone(days)
    val progress = ((d.seconds / 86400.0 - prev) / (next - prev)).toFloat().coerceIn(0f, 1f)
    val longest = StreakMath.longest(s, logs, now)
    var checkingIn by remember { mutableStateOf(false) }
    var relapsing by remember { mutableStateOf(false) }
    var afterRelapse by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<StreakLog?>(null) }
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val checkedToday = StreakMath.checkedIn(s, logs, LocalDate.now(zone()))

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = onHelp) { Icon(Icons.Outlined.FavoriteBorder, "I need help now") }
                    IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem(text = { Text(if (s.archived) "Bring back" else "Archive") }, onClick = {
                                menu = false; MiniApps.streaks.put(s.copy(archived = !s.archived))
                                if (!s.archived) onBack()
                            })
                        }
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = Space.lg, end = Space.lg, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(Space.md)) {
            item {
                // the big ring with the clean time
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                        Ring(progress, Modifier.fillMaxSize(), stroke = 14.dp)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(s.emoji.ifBlank { "🔥" }, fontSize = 30.sp)
                            Text("$days", fontSize = 56.sp, fontWeight = FontWeight.Black, lineHeight = 58.sp)
                            Text(if (days == 1L) "day clean" else "days clean", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(Space.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        TimeBox(d.toHours() % 24, "hours"); TimeBox(d.toMinutes() % 60, "min"); TimeBox(d.seconds % 60, "sec")
                    }
                    Spacer(Modifier.height(Space.sm))
                    val left = Duration.ofDays(next.toLong()).minus(d)
                    Text("${StreakMath.long(left)} to your ${StreakMath.plural(next.toLong(), "day")} milestone",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            // a milestone reached in the last day
            val justReached = StreakMath.reached(days).lastOrNull()?.takeIf { d.minus(Duration.ofDays(it.toLong())) < Duration.ofDays(1) }
            if (justReached != null) item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(StreakGreen.copy(alpha = 0.14f)).padding(Space.lg)) {
                    Text("🎉 ${StreakMath.plural(justReached.toLong(), "day")}!", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(StreakMath.cheer(justReached), style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (!s.archived) item {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Button(onClick = { checkingIn = true }, Modifier.weight(1f), enabled = !checkedToday,
                        colors = ButtonDefaults.buttonColors(containerColor = StreakOrange)) { Text(if (checkedToday) "Checked in ✓" else "Daily check-in") }
                    OutlinedButton(onClick = { relapsing = true }, Modifier.weight(1f)) { Text("I relapsed") }
                }
            }
            item {
                val stats = buildList {
                    add("Longest" to StreakMath.short(longest))
                    add("Clean days" to "${StreakMath.cleanDays(s, logs)}")
                    add("Relapses" to "${StreakMath.relapseCount(s, logs)}")
                    add("Check-ins in a row" to "${StreakMath.checkInRun(s, logs)}")
                    StreakMath.saved(s, logs, now)?.let { add("Money saved" to "৳" + money(Math.round(it).toDouble())) }
                    s.goalDays?.let { g -> add("Goal" to if (days >= g) "Reached 🎯" else "$days / $g days") }
                }
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    stats.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                            pair.forEach { (label, value) -> Stat(label, value, Modifier.weight(1f)) }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            if (s.reason.isNotBlank()) item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(StreakOrange.copy(alpha = 0.10f)).padding(Space.lg)) {
                    Text("Why I'm doing this", style = MaterialTheme.typography.labelLarge, color = StreakOrange, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(s.reason, style = MaterialTheme.typography.bodyLarge)
                }
            }
            item {
                Text("Milestones", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(Space.sm))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (StreakMath.milestones + listOfNotNull((730).takeIf { days >= 365 })).forEach { m ->
                        val got = days >= m
                        Column(
                            Modifier.width(64.dp).clip(RoundedCornerShape(16.dp))
                                .background(if (got) StreakOrange.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(if (got) "🏅" else "🔒", fontSize = 20.sp)
                            Text(if (m >= 365) "${m / 365}y" else "${m}d", fontWeight = FontWeight.Bold,
                                color = if (got) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item { StreakCalendar(s, logs, YearMonth.parse(month)) { month = it.toString() } }
            item { Text("Your tries", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
            items(StreakMath.attempts(s, logs, now).take(30), key = { "try-" + it.from.toEpochMilli() }) { a ->
                val fmt = DateTimeFormatter.ofPattern("d MMM yyyy")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (a.ongoing) StreakOrange else MaterialTheme.colorScheme.outlineVariant))
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text(StreakMath.long(a.length) + if (a.ongoing) " (now)" else "", fontWeight = if (a.ongoing) FontWeight.Bold else FontWeight.Normal)
                        Text(a.from.atZone(zone()).format(fmt) + " – " + if (a.ongoing) "today" else a.to.atZone(zone()).format(fmt),
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (a.length == longest && longest.toHours() >= 1) Text("Best", color = StreakOrange, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
            val journal = mine.filter { !it.deleted && (it.note.isNotBlank() || it.mood != null || it.kind == "relapse") }
                .sortedByDescending { it.happenedAt }.take(60)
            if (journal.isNotEmpty()) {
                item { HorizontalDivider(); Spacer(Modifier.height(Space.sm)); Text("Journal", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) }
                items(journal, key = { it.id }) { l -> JournalRow(l, onRemove = { removing = l }) }
            }
        }
    }
    if (checkingIn) CheckInSheet(s, onDismiss = { checkingIn = false })
    if (relapsing) RelapseSheet(s, onDismiss = { relapsing = false }) { before -> relapsing = false; afterRelapse = StreakMath.afterRelapse(before) }
    afterRelapse?.let { text ->
        AlertDialog(
            onDismissRequest = { afterRelapse = null },
            icon = { Text("🌱", fontSize = 32.sp) },
            title = { Text("A new try has started") },
            text = { Text(text + "\n\nWhat led to it? Noticing that is how the next try gets longer.") },
            confirmButton = { TextButton(onClick = { afterRelapse = null }) { Text("Keep going") } },
        )
    }
    removing?.let { l ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(if (l.kind == "relapse") "Remove this relapse?" else "Remove this check-in?") },
            text = { Text(if (l.kind == "relapse") "Your clean time will be counted as if it hadn't happened." else "It will be removed from your journal.") },
            confirmButton = { TextButton(onClick = { MiniApps.streakLogs.put(l.copy(deleted = true)); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TimeBox(value: Long, label: String) {
    Column(
        Modifier.width(72.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("%02d".format(value), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(Space.md)) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun JournalRow(l: StreakLog, onRemove: () -> Unit) {
    val at = StreakMath.instant(l.happenedAt)?.atZone(zone())
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(if (l.kind == "relapse") "🌱" else l.mood?.let { moods.getOrNull(it - 1) } ?: "✅", fontSize = 22.sp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(
                (if (l.kind == "relapse") "Started again" else "Checked in") + (l.urge?.let { " · urges $it/10" } ?: ""),
                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
            )
            at?.let { Text(it.format(DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (l.note.isNotBlank()) Text(l.note, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = onRemove) { Icon(Icons.Outlined.Delete, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** A month of days: green clean, red a relapse, blank before the start. */
@Composable
private fun StreakCalendar(s: MiniStreak, logs: List<StreakLog>, ym: YearMonth, onMonth: (YearMonth) -> Unit) {
    val today = LocalDate.now(zone())
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(Space.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonth(ym.minusMonths(1)) }) { Icon(Icons.Filled.ChevronLeft, "Previous month") }
            Text(ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
            IconButton(onClick = { onMonth(ym.plusMonths(1)) }, enabled = ym < YearMonth.from(today)) { Icon(Icons.Filled.ChevronRight, "Next month") }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("S", "M", "T", "W", "T", "F", "S").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val first = ym.atDay(1)
        val lead = first.dayOfWeek.value % 7    // Sunday first
        val cells = List(lead) { null } + (1..ym.lengthOfMonth()).map { ym.atDay(it) }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    Box(Modifier.weight(1f).aspectRatio(1f).padding(3.dp), contentAlignment = Alignment.Center) {
                        if (date != null) {
                            val kind = StreakMath.day(s, logs, date, zone(), today)
                            val bg = when (kind) {
                                StreakMath.Day.Clean -> StreakGreen.copy(alpha = 0.22f)
                                StreakMath.Day.Relapse -> StreakRed.copy(alpha = 0.22f)
                                else -> Color.Transparent
                            }
                            Box(Modifier.fillMaxSize().clip(CircleShape).background(bg)
                                .then(if (date == today) Modifier.border(2.dp, StreakOrange, CircleShape) else Modifier), contentAlignment = Alignment.Center) {
                                Text("${date.dayOfMonth}", style = MaterialTheme.typography.labelMedium,
                                    color = if (kind == StreakMath.Day.Future || kind == StreakMath.Day.Before) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.onSurface)
                                if (StreakMath.checkedIn(s, logs, date, zone()))
                                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(4.dp).clip(CircleShape).background(StreakOrange))
                            }
                        }
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(Space.md), verticalAlignment = Alignment.CenterVertically) {
            Legend(StreakGreen.copy(alpha = 0.5f), "Clean"); Legend(StreakRed.copy(alpha = 0.5f), "Relapse"); Legend(StreakOrange, "Check-in")
        }
    }
}

@Composable
private fun Legend(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(c)); Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// Sheets -------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CheckInSheet(s: MiniStreak, onDismiss: () -> Unit) {
    var mood by remember { mutableIntStateOf(0) }
    var urge by remember { mutableStateOf(0f) }
    var note by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("Daily check-in", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("${s.emoji} ${s.name}".trim(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.lg))
            Text("How are you feeling?", fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth().padding(vertical = Space.sm), horizontalArrangement = Arrangement.SpaceBetween) {
                moods.forEachIndexed { i, e ->
                    val on = mood == i + 1
                    Box(
                        Modifier.size(54.dp).clip(CircleShape).background(if (on) StreakOrange.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerLow)
                            .clickable(onClickLabel = "Mood ${i + 1} of 5") { mood = i + 1 },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 26.sp, modifier = Modifier.scale(if (on) 1.15f else 1f)) }
                }
            }
            Spacer(Modifier.height(Space.md))
            Text("How strong were the urges today? ${urge.toInt()}/10", fontWeight = FontWeight.SemiBold)
            Slider(urge, { urge = it }, valueRange = 0f..10f, steps = 9)
            OutlinedTextField(note, { note = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text("Anything on your mind? (optional, private)") }, minLines = 2)
            Spacer(Modifier.height(Space.lg))
            Button(onClick = {
                MiniApps.streakLogs.put(StreakLog(MiniApps.newId(), s.profileId, s.id, "checkin", nowIso(), mood.takeIf { it > 0 }, urge.toInt(), note.trim()))
                AppState.toast(if (urge >= 7) "That was a hard day, and you got through it. 💪" else "Checked in. Keep going! 💪")
                onDismiss()
            }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = StreakOrange)) { Text("Check in") }
            Spacer(Modifier.height(Space.lg))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RelapseSheet(s: MiniStreak, onDismiss: () -> Unit, onDone: (Duration) -> Unit) {
    val logs by MiniApps.streakLogs.rows.collectAsState()
    var at by remember { mutableStateOf(LocalDateTime.now()) }
    var picking by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState())) {
            Text("It's okay", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("A slip doesn't erase your progress. Log it honestly, then start a new try.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.lg))
            Text("When did it happen?", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                OutlinedButton(onClick = { picking = "date" }) { Text(at.toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy"))) }
                OutlinedButton(onClick = { picking = "time" }) { Text(at.toLocalTime().format(DateTimeFormatter.ofPattern("h:mm a"))) }
            }
            Spacer(Modifier.height(Space.md))
            OutlinedTextField(note, { note = it.take(1000) }, Modifier.fillMaxWidth(), minLines = 2,
                label = { Text("What led to it? (optional, private)") }, placeholder = { Text("Stress, boredom, a place, a person...") })
            Spacer(Modifier.height(Space.lg))
            Button(onClick = {
                val whenAt = at.atZone(zone()).toInstant().coerceAtMost(Instant.now())
                val before = Duration.between(StreakMath.currentStart(s, logs), whenAt).coerceAtLeast(Duration.ZERO)
                MiniApps.streakLogs.put(StreakLog(MiniApps.newId(), s.profileId, s.id, "relapse", whenAt.toString(), note = note.trim()))
                onDone(before)
            }, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = StreakOrange)) { Text("Start a new try") }
            TextButton(onClick = onDismiss, Modifier.fillMaxWidth()) { Text("Cancel") }
            Spacer(Modifier.height(Space.lg))
        }
    }
    when (picking) {
        "date" -> PickDate(at.toLocalDate(), allowClear = false, onDismiss = { picking = null }) { d ->
            if (d != null && d <= LocalDate.now()) at = d.atTime(at.toLocalTime()); picking = null }
        "time" -> PickTime(at.toLocalTime(), onDismiss = { picking = null }) { t -> if (t != null) at = at.toLocalDate().atTime(t); picking = null }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditStreakSheet(start: MiniStreak, isNew: Boolean, onDismiss: () -> Unit, onDeleted: () -> Unit, onSave: (MiniStreak) -> Unit) {
    var s by remember { mutableStateOf(start) }
    var picking by remember { mutableStateOf<String?>(null) }
    var cost by remember { mutableStateOf(start.dailyCost?.let { money(it).replace(",", "") } ?: "") }
    var deleting by remember { mutableStateOf(false) }
    val began = StreakMath.started(s).atZone(zone()).toLocalDateTime()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Space.md)) {
            Text(if (isNew) "New streak" else "Edit streak", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                quickEmojis.forEach { e ->
                    Box(Modifier.size(42.dp).clip(CircleShape).background(if (s.emoji == e) StreakOrange.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surfaceContainerLow)
                        .clickable { s = s.copy(emoji = e) }, contentAlignment = Alignment.Center) { Text(e, fontSize = 20.sp) }
                }
            }
            OutlinedTextField(s.name, { s = s.copy(name = it.take(60)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("What are you quitting?") })
            Text("Clean since", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                OutlinedButton(onClick = { picking = "date" }) { Text(began.toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy"))) }
                OutlinedButton(onClick = { picking = "time" }) { Text(began.toLocalTime().format(DateTimeFormatter.ofPattern("h:mm a"))) }
            }
            OutlinedTextField(s.reason, { s = s.copy(reason = it.take(1000)) }, Modifier.fillMaxWidth(), minLines = 2,
                label = { Text("Why are you doing this? (optional)") }, placeholder = { Text("For my health, my family, my faith...") })
            Text("A goal (optional)", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null, 7, 30, 90, 365).forEach { g ->
                    FilterChip(s.goalDays == g, { s = s.copy(goalDays = g) }, label = { Text(g?.let { if (it == 365) "1 year" else "$it days" } ?: "None") })
                }
            }
            OutlinedTextField(cost, { cost = it.filter { c -> c.isDigit() || c == '.' }.take(9) }, Modifier.fillMaxWidth(), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text("What it cost you a day, ৳ (optional)") }, supportingText = { Text("To show how much money you're saving") })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Daily check-in reminder", fontWeight = FontWeight.SemiBold)
                    Text(s.reminderTime?.let { "At " + LocalTime.parse(it.take(8)).format(DateTimeFormatter.ofPattern("h:mm a")) } ?: "Off",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(enabled = s.reminderTime != null) { picking = "reminder" })
                }
                Switch(s.reminderTime != null, { on -> if (on) picking = "reminder" else s = s.copy(reminderTime = null) })
            }
            Text("Reminders say only \"Time for your daily check-in\", never what you're quitting.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                onSave(s.copy(name = s.name.trim(), reason = s.reason.trim(), dailyCost = cost.toDoubleOrNull()?.takeIf { it > 0 && it < 1e8 }))
            }, Modifier.fillMaxWidth(), enabled = s.name.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = StreakOrange)) {
                Text(if (isNew) "Start my streak" else "Save")
            }
            if (!isNew) TextButton(onClick = { deleting = true }, Modifier.fillMaxWidth()) { Text("Delete this streak", color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(Space.sm))
        }
    }
    when (picking) {
        "date" -> PickDate(began.toLocalDate(), allowClear = false, onDismiss = { picking = null }) { d ->
            if (d != null && d <= LocalDate.now()) s = s.copy(startedAt = d.atTime(began.toLocalTime()).atZone(zone()).toInstant().coerceAtMost(Instant.now()).toString())
            picking = null
        }
        "time" -> PickTime(began.toLocalTime(), onDismiss = { picking = null }) { t ->
            if (t != null) s = s.copy(startedAt = began.toLocalDate().atTime(t).atZone(zone()).toInstant().coerceAtMost(Instant.now()).toString())
            picking = null
        }
        "reminder" -> PickTime(s.reminderTime?.let { LocalTime.parse(it.take(8)) } ?: LocalTime.of(21, 0), onDismiss = { picking = null }) { t ->
            s = s.copy(reminderTime = t?.toString()); picking = null
        }
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete this streak?") },
        text = { Text("Its whole history goes too. If you only want it out of the way, Archive keeps the history.") },
        confirmButton = { TextButton(onClick = {
            MiniApps.streakLogs.rows.value.filter { it.streakId == start.id }.forEach { MiniApps.streakLogs.put(it.copy(deleted = true)) }
            MiniApps.streaks.put(start.copy(deleted = true)); deleting = false; onDeleted()
        }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

/** "I need help now": breathe, remember why, reach out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpSheet(streaks: List<MiniStreak>, onDismiss: () -> Unit, onOpenChats: () -> Unit) {
    // breathe in 4 s, hold 4 s, out 6 s
    val phase by produceState(0 to 4) {
        while (true) {
            for ((p, secs) in listOf(0 to 4, 1 to 4, 2 to 6)) for (left in secs downTo 1) { value = p to left; delay(1000) }
        }
    }
    val big = phase.first == 0 || phase.first == 1
    val size by animateFloatAsState(if (big) 1f else 0.55f, tween(if (phase.first == 0) 4000 else if (phase.first == 2) 6000 else 300, easing = FastOutSlowInEasing), label = "breath")
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl).navigationBarsPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("You've got this", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("An urge is like a wave: it rises, peaks and passes, usually within 20 to 30 minutes. Breathe with the circle.",
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.lg))
            Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxSize().scale(size).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(StreakOrange.copy(alpha = 0.55f), StreakOrange.copy(alpha = 0.15f)))))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(listOf("Breathe in", "Hold", "Breathe out")[phase.first], fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text("${phase.second}", fontSize = 28.sp, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(Space.lg))
            val reasons = streaks.filter { it.reason.isNotBlank() }
            if (reasons.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(StreakOrange.copy(alpha = 0.10f)).padding(Space.lg)) {
                    Text("Remember why", style = MaterialTheme.typography.labelLarge, color = StreakOrange, fontWeight = FontWeight.Bold)
                    reasons.forEach { Text("${it.emoji} ${it.reason}".trim(), Modifier.padding(top = 4.dp)) }
                }
                Spacer(Modifier.height(Space.md))
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(Space.lg)) {
                Text("Try one of these", fontWeight = FontWeight.Bold)
                listOf(
                    "💧 Drink a glass of water", "🚶 Go for a short walk, or step outside", "🚿 Wash your face with cold water",
                    "🤲 Pray, or sit quietly for a minute", "📝 Write down what you're feeling", "⏳ Wait 10 minutes before deciding anything",
                ).forEach { Text(it, Modifier.padding(top = 6.dp)) }
            }
            Spacer(Modifier.height(Space.md))
            Button(onClick = onOpenChats, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = StreakOrange)) {
                Text("Message someone you trust")
            }
            Spacer(Modifier.height(Space.sm))
            Text("If you are in danger or might hurt yourself, call 999 now.", textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.lg))
        }
    }
}
