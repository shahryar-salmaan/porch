package com.porch.app.ui.apps

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.FriendBirthday
import com.porch.app.data.MiniApps
import com.porch.app.data.MiniEvent
import com.porch.app.data.MiniTask
import com.porch.app.data.OfflineStore
import com.porch.app.data.Repo
import com.porch.app.ui.theme.Space
import kotlinx.serialization.builtins.ListSerializer
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val TaskBlue = Color(0xFF2F80ED)
private val EventRed = Color(0xFFE5484D)
private val BirthdayPink = Color(0xFFE5489F)
private val priorityColors = listOf(Color.Unspecified, Color(0xFFF5A623), Color(0xFFE5484D))

private fun today() = LocalDate.now()
private fun parseDate(s: String?) = s?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
private fun parseTime(s: String?) = s?.let { runCatching { LocalTime.parse(it.take(5)) }.getOrNull() }

/** "Today", "Tomorrow", "Yesterday", "Fri", or "12 Jan" (with the year if it's not this year). */
fun dayLabel(d: LocalDate): String {
    val t = today()
    return when (d) {
        t -> "Today"
        t.plusDays(1) -> "Tomorrow"
        t.minusDays(1) -> "Yesterday"
        else -> if (d.isAfter(t) && d.isBefore(t.plusDays(7))) d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
        else d.format(DateTimeFormatter.ofPattern(if (d.year == t.year) "d MMM" else "d MMM yyyy"))
    }
}

/** Does a (maybe repeating) event happen on this day? */
fun MiniEvent.on(d: LocalDate): Boolean {
    val start = parseDate(startsOn) ?: return false
    val end = parseDate(endsOn) ?: start
    if (!d.isBefore(start) && !d.isAfter(end)) return true
    if (d.isBefore(start)) return false
    return when (repeat) {
        "weekly" -> d.dayOfWeek == start.dayOfWeek
        "monthly" -> d.dayOfMonth == start.dayOfMonth
        "yearly" -> d.dayOfMonth == start.dayOfMonth && d.month == start.month
        else -> false
    }
}

/** Friends' birthdays for the next year, kept on the phone so the calendar works offline. */
private object Birthdays {
    val list = kotlinx.coroutines.flow.MutableStateFlow<List<FriendBirthday>>(emptyList())
    private var loadedFor: String? = null
    suspend fun load(profileId: String) {
        val context = OfflineStore.app ?: return
        val ser = ListSerializer(FriendBirthday.serializer())
        if (loadedFor != profileId) {
            list.value = OfflineStore.load(context, profileId, "birthdays", ser).orEmpty()
            loadedFor = profileId
        }
        runCatching { Repo.friendBirthdays(366) }.onSuccess { list.value = it; OfflineStore.save(context, profileId, "birthdays", ser, it) }
    }
    fun on(d: LocalDate) = list.value.filter { b -> parseDate(b.nextBirthday)?.let { it.month == d.month && it.dayOfMonth == d.dayOfMonth } == true }
}

// Tasks --------------------------------------------------------------------------------------

/** Your to-do list: quick add, dates, priorities and lists. Tasks with a date show in the Calendar. */
@Composable
fun TasksScreen(onBack: () -> Unit, onCalendar: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.tasks.open(me.id) }
    val tasks by MiniApps.tasks.rows.collectAsState()
    var filter by rememberSaveable { mutableStateOf("all") }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MiniTask?>(null) }
    val lists = remember(tasks) { tasks.map { it.list }.filter { it.isNotBlank() }.distinct().sorted() }
    val t = today()
    val open = tasks.filter { !it.done }.filter { task ->
        val due = parseDate(task.dueOn)
        when (filter) {
            "all" -> true
            "today" -> due != null && !due.isAfter(t)
            "upcoming" -> due != null && due.isAfter(t)
            else -> task.list == filter
        }
    }
    val done = tasks.filter { it.done && (filter == "all" || filter == it.list) }.sortedByDescending { it.doneAt ?: "" }
    val groups = open.groupBy { task ->
        val due = parseDate(task.dueOn)
        when {
            due == null -> "No date"
            due.isBefore(t) -> "Overdue"
            due == t -> "Today"
            due == t.plusDays(1) -> "Tomorrow"
            due.isBefore(t.plusDays(7)) -> "This week"
            else -> "Later"
        }
    }
    val order = listOf("Overdue", "Today", "Tomorrow", "This week", "Later", "No date")

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Tasks", fontWeight = FontWeight.Bold) },
                actions = { IconButton(onClick = onCalendar) { Icon(Icons.Outlined.CalendarMonth, "Calendar") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item { QuickAdd(filter.takeIf { it in lists }.orEmpty()) }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "All", "today" to "Today", "upcoming" to "Upcoming").forEach { (k, l) -> FilterChip(filter == k, { filter = k }, { Text(l) }) }
                    lists.forEach { l -> FilterChip(filter == l, { filter = if (filter == l) "all" else l }, { Text(l) }) }
                }
            }
            if (open.isEmpty() && done.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.TaskAlt, null, Modifier.size(64.dp), tint = TaskBlue)
                    Spacer(Modifier.height(Space.md))
                    Text(if (filter == "all") "Nothing to do yet" else "Nothing here", style = MaterialTheme.typography.titleMedium)
                    Text("Type a task above and press enter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            order.forEach { g ->
                val rows = groups[g] ?: return@forEach
                item(key = "h-$g") { GroupTitle(g, rows.size, if (g == "Overdue") EventRed else null) }
                items(rows.sortedWith(compareBy<MiniTask>({ it.dueOn ?: "9" }, { it.dueTime ?: "9" }, { -it.priority }, { it.createdAt ?: "9" })), key = { it.id }) { task ->
                    TaskRow(task, onOpen = { editing = task })
                }
            }
            if (done.isNotEmpty()) {
                item(key = "done") {
                    TextButton(onClick = { showDone = !showDone }, modifier = Modifier.padding(horizontal = Space.sm)) {
                        Text(if (showDone) "Hide completed (${done.size})" else "Completed (${done.size})")
                    }
                }
                if (showDone) items(done, key = { it.id }) { task -> TaskRow(task, onOpen = { editing = task }) }
            }
        }
    }
    editing?.let { task -> TaskSheet(task, onDismiss = { editing = null }) }
}

@Composable
private fun GroupTitle(text: String, n: Int, color: Color?) =
    Text("$text  ·  $n", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
        color = color ?: MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.lg, top = Space.md, bottom = 4.dp))

@Composable
private fun QuickAdd(list: String) {
    val me = AppState.me ?: return
    var text by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    fun add() {
        if (text.isBlank()) return
        MiniApps.tasks.put(MiniTask(MiniApps.newId(), me.id, text.trim().take(300), list = list, dueOn = due))
        text = ""
    }
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
        OutlinedTextField(
            text, { text = it.take(300) }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Add a task") }, shape = RoundedCornerShape(16.dp),
            leadingIcon = { Icon(Icons.Filled.Add, null) },
            trailingIcon = { if (text.isNotBlank()) IconButton(onClick = { add() }) { Icon(Icons.Filled.CheckCircle, "Add", tint = TaskBlue) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
        )
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val t = today().toString(); val tm = today().plusDays(1).toString()
            FilterChip(due == t, { due = if (due == t) null else t }, { Text("Today") })
            FilterChip(due == tm, { due = if (due == tm) null else tm }, { Text("Tomorrow") })
            FilterChip(due != null && due != t && due != tm, { picking = true },
                { Text(if (due != null && due != t && due != tm) dayLabel(LocalDate.parse(due)) else "Pick a date") },
                leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(16.dp)) })
        }
    }
    if (picking) PickDate(parseDate(due), onDismiss = { picking = false }) { due = it?.toString(); picking = false }
}

@Composable
private fun TaskRow(task: MiniTask, onOpen: () -> Unit) {
    val tint by animateColorAsState(if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, label = "done")
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Space.sm, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = {
            MiniApps.tasks.put(task.copy(done = !task.done, doneAt = if (task.done) null else Instant.now().toString()))
        }) {
            Icon(if (task.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, if (task.done) "Mark not done" else "Mark done",
                tint = if (task.done) TaskBlue else priorityColors[task.priority].takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.outline)
        }
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(task.title, color = tint, textDecoration = if (task.done) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val due = parseDate(task.dueOn)
            val bits = listOfNotNull(
                due?.let { dayLabel(it) + (parseTime(task.dueTime)?.let { t -> " " + PrayerTimes.clock(t) } ?: "") },
                task.list.takeIf { it.isNotBlank() },
                task.notes.takeIf { it.isNotBlank() }?.lines()?.first(),
            )
            if (bits.isNotEmpty()) Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (!task.done && due != null && due.isBefore(today())) EventRed else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (task.priority > 0 && !task.done) Icon(Icons.Filled.Flag, if (task.priority == 2) "High priority" else "Medium priority",
            Modifier.padding(end = Space.md).size(18.dp), tint = priorityColors[task.priority])
    }
}

@Composable
private fun TaskSheet(start: MiniTask, onDismiss: () -> Unit) {
    var task by remember { mutableStateOf(start) }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    fun save() { if (task != start && task.title.isNotBlank()) MiniApps.tasks.put(task); onDismiss() }
    ModalBottomSheet(onDismissRequest = { save() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            OutlinedTextField(task.title, { task = task.copy(title = it.take(300)) }, Modifier.fillMaxWidth(), label = { Text("Task") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            OutlinedTextField(task.notes, { task = task.copy(notes = it.take(2000)) }, Modifier.fillMaxWidth(), label = { Text("Details") }, minLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(task.dueOn != null, { pickingDate = true }, { Text(parseDate(task.dueOn)?.let { dayLabel(it) } ?: "Add date") },
                    leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(16.dp)) })
                if (task.dueOn != null) FilterChip(task.dueTime != null, { pickingTime = true }, { Text(parseTime(task.dueTime)?.let { PrayerTimes.clock(it) } ?: "Add time") },
                    leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp)) })
                if (task.dueOn != null) TextButton(onClick = { task = task.copy(dueOn = null, dueTime = null) }) { Text("No date") }
            }
            Text("Priority", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("None", "Medium", "High").forEachIndexed { i, l ->
                    FilterChip(task.priority == i, { task = task.copy(priority = i) }, { Text(l) },
                        leadingIcon = if (i > 0) ({ Icon(Icons.Filled.Flag, null, Modifier.size(16.dp), tint = priorityColors[i]) }) else null)
                }
            }
            OutlinedTextField(task.list, { task = task.copy(list = it.take(40)) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("List") }, placeholder = { Text("Like Home, Work or Shopping") })
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { MiniApps.tasks.put(start.copy(deleted = true)); onDismiss() }) {
                    Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { save() }, enabled = task.title.isNotBlank()) { Text("Done") }
            }
        }
    }
    if (pickingDate) PickDate(parseDate(task.dueOn), onDismiss = { pickingDate = false }) { task = task.copy(dueOn = it?.toString(), dueTime = if (it == null) null else task.dueTime); pickingDate = false }
    if (pickingTime) PickTime(parseTime(task.dueTime), onDismiss = { pickingTime = false }) { task = task.copy(dueTime = it?.toString()); pickingTime = false }
}

// Calendar ---------------------------------------------------------------------------------------

/** A month at a glance: your events, tasks with dates and friends' birthdays, and the chosen day's plan. */
@Composable
fun CalendarScreen(onBack: () -> Unit, onTasks: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.events.open(me.id); MiniApps.tasks.open(me.id); Birthdays.load(me.id) }
    val events by MiniApps.events.rows.collectAsState()
    val tasks by MiniApps.tasks.rows.collectAsState()
    val birthdays by Birthdays.list.collectAsState()
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selected by rememberSaveable { mutableStateOf(today().toString()) }
    var editing by remember { mutableStateOf<MiniEvent?>(null) }
    var editingTask by remember { mutableStateOf<MiniTask?>(null) }
    val ym = YearMonth.parse(month)
    val day = LocalDate.parse(selected)

    fun marks(d: LocalDate): List<Color> = buildList {
        if (events.any { it.on(d) }) add(EventRed)
        if (tasks.any { !it.done && it.dueOn == d.toString() }) add(TaskBlue)
        if (birthdays.any { b -> parseDate(b.nextBirthday)?.let { it.month == d.month && it.dayOfMonth == d.dayOfMonth } == true }) add(BirthdayPink)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Calendar", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = { month = YearMonth.now().toString(); selected = today().toString() }) { Text("Today") }
                    IconButton(onClick = onTasks) { Icon(Icons.Outlined.TaskAlt, "Tasks") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = MiniEvent(MiniApps.newId(), me.id, "", startsOn = selected) }) { Icon(Icons.Filled.Add, "New event") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = ym.minusMonths(1).toString() }) { Icon(Icons.Filled.ChevronLeft, "Previous month") }
                    Text(ym.format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    IconButton(onClick = { month = ym.plusMonths(1).toString() }) { Icon(Icons.Filled.ChevronRight, "Next month") }
                }
            }
            item { MonthGrid(ym, day, ::marks) { d -> selected = d.toString(); if (YearMonth.from(d) != ym) month = YearMonth.from(d).toString() } }
            item { HorizontalDivider(Modifier.padding(vertical = Space.sm)) }
            item {
                Text(day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = Space.lg, vertical = 4.dp))
            }
            val bdays = Birthdays.on(day).takeIf { birthdays.isNotEmpty() }.orEmpty()
            val dayEvents = events.filter { it.on(day) }.sortedBy { it.startTime ?: "" }
            val dayTasks = tasks.filter { it.dueOn == selected }.sortedWith(compareBy({ it.done }, { it.dueTime ?: "9" }))
            if (bdays.isEmpty() && dayEvents.isEmpty() && dayTasks.isEmpty()) item {
                Text("Nothing planned. Tap + to add an event.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.md))
            }
            items(bdays, key = { "b" + it.profileId }) { b ->
                AgendaRow(BirthdayPink, Icons.Outlined.Cake, "${b.displayName}'s birthday", "Friend", onClick = { onOpenProfile(b.username) })
            }
            items(dayEvents, key = { "e" + it.id }) { e ->
                val time = parseTime(e.startTime)?.let { s -> PrayerTimes.clock(s) + (parseTime(e.endTime)?.let { " – " + PrayerTimes.clock(it) } ?: "") } ?: "All day"
                val rep = when (e.repeat) { "weekly" -> " · every week"; "monthly" -> " · every month"; "yearly" -> " · every year"; else -> "" }
                AgendaRow(EventRed, Icons.Outlined.Event, e.title, time + rep, onClick = { editing = e })
            }
            items(dayTasks, key = { "t" + it.id }) { t ->
                AgendaRow(TaskBlue, if (t.done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, t.title,
                    parseTime(t.dueTime)?.let { PrayerTimes.clock(it) } ?: "Task", done = t.done,
                    onIcon = { MiniApps.tasks.put(t.copy(done = !t.done, doneAt = if (t.done) null else Instant.now().toString())) },
                    onClick = { editingTask = t })
            }
        }
    }
    editing?.let { e -> EventSheet(e, onDismiss = { editing = null }) }
    editingTask?.let { t -> TaskSheet(t, onDismiss = { editingTask = null }) }
}

@Composable
private fun MonthGrid(ym: YearMonth, selected: LocalDate, marks: (LocalDate) -> List<Color>, onPick: (LocalDate) -> Unit) {
    // Weeks start on Sunday, as on most calendars in Bangladesh.
    val first = ym.atDay(1)
    val lead = first.dayOfWeek.value % 7          // Sunday = 0
    val start = first.minusDays(lead.toLong())
    val t = today()
    Column(Modifier.padding(horizontal = Space.sm)) {
        Row {
            listOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY).forEach { d ->
                Text(d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val weeks = ((lead + ym.lengthOfMonth()) + 6) / 7
        for (w in 0 until weeks) {
            Row {
                for (i in 0..6) {
                    val d = start.plusDays((w * 7 + i).toLong())
                    val inMonth = YearMonth.from(d) == ym
                    val isSel = d == selected
                    val isToday = d == t
                    Column(
                        Modifier.weight(1f).aspectRatio(1f).padding(2.dp).clip(CircleShape)
                            .background(if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .then(if (isToday && !isSel) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                            .clickable(onClickLabel = d.toString()) { onPick(d) },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text("${d.dayOfMonth}", style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = when { isSel -> MaterialTheme.colorScheme.onPrimary; !inMonth -> MaterialTheme.colorScheme.outline; else -> MaterialTheme.colorScheme.onSurface })
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(6.dp)) {
                            marks(d).forEach { c -> Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSel) MaterialTheme.colorScheme.onPrimary else c)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AgendaRow(color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, done: Boolean = false,
                      onIcon: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, textDecoration = if (done) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onIcon != null) IconButton(onClick = onIcon) { Icon(icon, if (done) "Mark not done" else "Mark done", tint = color) }
        else Icon(icon, null, tint = color)
    }
}

@Composable
private fun EventSheet(start: MiniEvent, onDismiss: () -> Unit) {
    var e by remember { mutableStateOf(start) }
    var picking by remember { mutableStateOf<String?>(null) }    // "start", "end", "from", "to"
    val exists = MiniApps.events.get(start.id) != null
    fun save() { if (e.title.isNotBlank() && e != start) MiniApps.events.put(e); onDismiss() }
    ModalBottomSheet(onDismissRequest = { save() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            Text(if (exists) "Event" else "New event", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(e.title, { e = e.copy(title = it.take(200)) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(true, { picking = "start" }, { Text(dayLabel(LocalDate.parse(e.startsOn))) }, leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(16.dp)) })
                FilterChip(e.endsOn != null, { picking = "end" }, { Text(parseDate(e.endsOn)?.let { "Until " + dayLabel(it) } ?: "Several days?") })
                FilterChip(e.startTime != null, { picking = "from" }, { Text(parseTime(e.startTime)?.let { PrayerTimes.clock(it) } ?: "All day") },
                    leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(16.dp)) })
                if (e.startTime != null) FilterChip(e.endTime != null, { picking = "to" }, { Text(parseTime(e.endTime)?.let { "to " + PrayerTimes.clock(it) } ?: "End time") })
            }
            Text("Repeat", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                listOf("none" to "Never", "weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly").forEach { (k, l) ->
                    FilterChip(e.repeat == k, { e = e.copy(repeat = k) }, { Text(l) })
                }
            }
            OutlinedTextField(e.notes, { e = e.copy(notes = it.take(2000)) }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) TextButton(onClick = { MiniApps.events.put(start.copy(deleted = true)); onDismiss() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { save() }, enabled = e.title.isNotBlank()) { Text("Save") }
            }
        }
    }
    when (picking) {
        "start" -> PickDate(parseDate(e.startsOn), allowClear = false, onDismiss = { picking = null }) { d ->
            if (d != null) e = e.copy(startsOn = d.toString(), endsOn = e.endsOn?.takeIf { it >= d.toString() }); picking = null }
        "end" -> PickDate(parseDate(e.endsOn) ?: parseDate(e.startsOn), onDismiss = { picking = null }) { d ->
            e = e.copy(endsOn = d?.takeIf { it.toString() > e.startsOn }?.toString()); picking = null }
        "from" -> PickTime(parseTime(e.startTime), onDismiss = { picking = null }) { t -> e = e.copy(startTime = t?.toString(), endTime = if (t == null) null else e.endTime); picking = null }
        "to" -> PickTime(parseTime(e.endTime), onDismiss = { picking = null }) { t -> e = e.copy(endTime = t?.takeIf { s -> parseTime(e.startTime)?.let { s > it } != false }?.toString()); picking = null }
    }
}

// Pickers -------------------------------------------------------------------------------------------

@Composable
fun PickDate(initial: LocalDate?, allowClear: Boolean = true, onDismiss: () -> Unit, onPick: (LocalDate?) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: today()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onPick(state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }) }) { Text("OK") }
        },
        dismissButton = {
            Row {
                if (allowClear && initial != null) TextButton(onClick = { onPick(null) }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    ) { DatePicker(state) }
}

@Composable
fun PickTime(initial: LocalTime?, onDismiss: () -> Unit, onPick: (LocalTime?) -> Unit) {
    val now = initial ?: LocalTime.now().withMinute(0).plusHours(1)
    val state = rememberTimePickerState(now.hour, now.minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state) },
        confirmButton = { TextButton(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = { onPick(null) }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
