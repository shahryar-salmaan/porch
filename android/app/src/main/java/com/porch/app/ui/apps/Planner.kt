package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import com.porch.app.data.CheckItem
import com.porch.app.ui.components.PorchSheet
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.launch
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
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
internal fun parseDate(s: String?) = s?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
internal fun parseTime(s: String?) = s?.let { runCatching { LocalTime.parse(it.take(5)) }.getOrNull() }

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

/** Friends' birthdays for the next year, kept on the phone so the calendar works offline. */
internal object Birthdays {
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

private val taskGroups = listOf("Overdue", "Today", "Tomorrow", "This week", "Later", "No date")
private fun groupOf(due: LocalDate?, t: LocalDate) = when {
    due == null -> "No date"
    due.isBefore(t) -> "Overdue"
    due == t -> "Today"
    due == t.plusDays(1) -> "Tomorrow"
    due.isBefore(t.plusDays(7)) -> "This week"
    else -> "Later"
}
private val taskOrder = compareBy<MiniTask>({ it.dueOn ?: "9" }, { it.dueTime ?: "9" }, { -it.priority }, { it.createdAt ?: "9" })

/** Ticks a task, with a way back. A repeating one says when it comes again. */
private fun tickAndTell(task: MiniTask) {
    val undo = tick(task)
    if (com.porch.app.data.ViewAs.on || task.done) return
    val next = nextDue(parseDate(task.dueOn) ?: today(), task.repeat, today())
    AppState.toast(if (next != null) "Done. Next: ${dayLabel(next)}" else "Done", "Undo", undo)
}

private fun removeTask(task: MiniTask) {
    MiniApps.tasks.put(task.copy(deleted = true))
    if (!com.porch.app.data.ViewAs.on) AppState.toast("Task deleted", "Undo") { MiniApps.tasks.put(task) }
}

/** Your to-do list: quick add that understands days and times, repeats, steps, priorities and lists. Tasks with a date show in the Calendar. */
@Composable
fun TasksScreen(onBack: () -> Unit, onCalendar: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.tasks.open(me.id) }
    val tasks by MiniApps.tasks.rows.collectAsState()
    var filter by rememberSaveable { mutableStateOf("all") }
    var list by rememberSaveable { mutableStateOf<String?>(null) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MiniTask?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val t = today()
    val lists = remember(tasks) { tasks.map { it.list }.filter { it.isNotBlank() }.distinct().sorted() }
    if (list != null && list !in lists) list = null
    val mine = remember(tasks, list) { if (list == null) tasks else tasks.filter { it.list == list } }
    val groups = remember(mine, filter, t) {
        mine.filter { !it.done }.filter { task ->
            val due = parseDate(task.dueOn)
            when (filter) { "today" -> due != null && !due.isAfter(t); "upcoming" -> due != null && due.isAfter(t); else -> true }
        }.sortedWith(taskOrder).groupBy { groupOf(parseDate(it.dueOn), t) }
    }
    val done = remember(mine, filter) { if (filter == "all") mine.filter { it.done }.sortedByDescending { it.doneAt ?: "" } else emptyList() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text("Tasks", fontWeight = FontWeight.Bold) },
                actions = { IconButton(onClick = onCalendar) { Icon(PorchIcons.Calendar, "Calendar") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item(key = "add") { QuickAdd(list.orEmpty()) }
            item(key = "filters") {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "All", "today" to "Today", "upcoming" to "Upcoming").forEach { (k, l) -> FilterChip(filter == k, { filter = k }, { Text(l) }) }
                    lists.forEach { l -> FilterChip(list == l, { list = if (list == l) null else l }, { Text(l) }, leadingIcon = { Icon(PorchIcons.Tag, null, Modifier.size(16.dp)) }) }
                }
            }
            item(key = "progress") { TodayProgress(mine, t) }
            if (groups.isEmpty()) item(key = "empty") {
                Column(Modifier.animateItem().fillMaxWidth().padding(horizontal = Space.xl, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val allDone = done.isNotEmpty()
                    Icon(PorchIcons.Done, null, Modifier.size(64.dp), tint = TaskBlue)
                    Spacer(Modifier.height(Space.md))
                    Text(when { allDone -> "All done"; filter == "all" && list == null -> "Nothing to do yet"; else -> "Nothing here" }, style = MaterialTheme.typography.titleMedium)
                    Text(if (allDone) "Nothing left on this list. Enjoy it." else "Try “Call Ma tomorrow 5pm” or “Gym every Friday”.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            taskGroups.forEach { g ->
                val rows = groups[g] ?: return@forEach
                item(key = "h-$g") {
                    Row(Modifier.animateItem().fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.sm).heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("$g  ·  ${rows.size}", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            color = if (g == "Overdue") EventRed else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (g == "Overdue") TextButton(onClick = {
                            MiniApps.tasks.putAll(rows.map { it.copy(dueOn = today().toString()) })
                            if (!com.porch.app.data.ViewAs.on) AppState.toast("Moved to today", "Undo") { MiniApps.tasks.putAll(rows) }
                        }) { Text("Move to today") }
                    }
                }
                items(rows, key = { it.id }) { task -> TaskRow(task, Modifier.animateItem(), onOpen = { editing = task }) }
            }
            if (done.isNotEmpty()) {
                item(key = "done") {
                    val turn by animateFloatAsState(if (showDone) 90f else 0f, label = "arrow")
                    Row(Modifier.animateItem().fillMaxWidth().clickable { showDone = !showDone }.padding(start = Space.lg, end = Space.sm).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(PorchIcons.Right, null, Modifier.size(18.dp).graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Completed  ·  ${done.size}", Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (showDone) TextButton(onClick = { confirmClear = true }) { Text("Delete all") }
                    }
                }
                if (showDone) items(done, key = { it.id }) { task -> TaskRow(task, Modifier.animateItem(), onOpen = { editing = task }) }
            }
        }
    }
    editing?.let { task -> TaskSheet(task, lists, onDismiss = { editing = null }) }
    if (confirmClear) PorchDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Delete completed tasks?") },
        text = { Text(if (done.size == 1) "1 task goes from all your devices." else "${done.size} tasks go from all your devices.") },
        confirmButton = { DialogConfirm(danger = true, onClick = {
            val gone = done; MiniApps.tasks.putAll(gone.map { it.copy(deleted = true) }); confirmClear = false
            if (!com.porch.app.data.ViewAs.on) AppState.toast("Completed tasks deleted", "Undo") { MiniApps.tasks.putAll(gone) }
        }) { Text("Delete") } },
        dismissButton = { DialogCancel(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

/** "2 of 5 done today", with a ring that fills up. Not there on a day with nothing planned. */
@Composable
private fun TodayProgress(tasks: List<MiniTask>, t: LocalDate) {
    val (all, done) = remember(tasks, t) {
        val zone = java.time.ZoneId.systemDefault()
        val finished = tasks.count { it.done && com.porch.app.data.parseInstant(it.doneAt)?.atZone(zone)?.toLocalDate() == t }
        val waiting = tasks.count { task -> !task.done && parseDate(task.dueOn)?.let { !it.isAfter(t) } == true }
        finished + waiting to finished
    }
    com.porch.app.ui.components.GrowIn((all to done).takeIf { all > 0 }) { (n, d) ->
        val part by animateFloatAsState(d / n.toFloat(), tween(500), label = "today")
        Row(Modifier.padding(horizontal = Space.lg, vertical = Space.sm).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(TaskBlue.copy(alpha = 0.12f)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.CircularProgressIndicator(progress = { part }, Modifier.size(38.dp), color = TaskBlue, trackColor = TaskBlue.copy(alpha = 0.2f), strokeWidth = 5.dp, gapSize = 0.dp)
            Column(Modifier.padding(start = Space.md)) {
                Text(if (d == n) "Everything for today is done" else "$d of $n done today", fontWeight = FontWeight.SemiBold)
                Text(if (d == n) "Well done." else if (n - d == 1) "One to go" else "${n - d} to go", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun QuickAdd(list: String) {
    val me = AppState.me ?: return
    var text by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf<String?>(null) }   // a day chosen with a button wins over one typed
    var plain by rememberSaveable { mutableStateOf(false) }            // "keep my words": nothing in this one is read as a date
    var picking by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val field = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { if (MiniStart.take(MiniApp.Tasks)) { kotlinx.coroutines.delay(260); runCatching { field.requestFocus() } } }   // after the page has slid in
    val read = remember(text, plain) { if (plain) Quick(text.trim()) else parseQuick(text, today(), LocalTime.now()) }
    val due = picked?.let(::parseDate) ?: read.due
    fun add() {
        if (text.isBlank()) return
        MiniApps.tasks.put(MiniTask(MiniApps.newId(), me.id, read.title.take(300), list = list, dueOn = due?.toString(), dueTime = read.time?.toString(),
            priority = read.priority, repeat = read.repeat))
        text = ""; plain = false
    }
    Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
        OutlinedTextField(
            text, { text = it.take(300); if (it.isBlank()) plain = false }, Modifier.fillMaxWidth().focusRequester(field).onFocusChanged { focused = it.isFocused }, singleLine = true,
            placeholder = { Text(if (list.isEmpty()) "Add a task" else "Add to $list") }, shape = RoundedCornerShape(16.dp),
            leadingIcon = { Icon(PorchIcons.Plus, null) },
            trailingIcon = { if (text.isNotBlank()) IconButton(onClick = { add() }) { Icon(Icons.Filled.CheckCircle, "Add", tint = TaskBlue) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
        )
        // what was understood from the words
        val bits = listOfNotNull(due?.takeIf { read.due != null || read.time != null }?.let { d -> dayLabel(d) + (read.time?.let { " " + PrayerTimes.clock(it) } ?: "") },
            everyLabel(read.repeat), listOf(null, "medium priority", "high priority")[read.priority])
        com.porch.app.ui.components.GrowIn(bits.joinToString(" · ").takeIf { it.isNotEmpty() }) {
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.Sparkles, null, Modifier.size(16.dp), tint = TaskBlue)
                Text(it, Modifier.weight(1f).padding(horizontal = 6.dp), color = TaskBlue, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { plain = true }) { Text("Keep my words") }
            }
        }
        com.porch.app.ui.components.GrowIn(focused || text.isNotBlank() || picked != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val t = today(); val tm = t.plusDays(1)
                fun pick(d: LocalDate) { picked = if (due == d && picked != null) null else d.toString() }
                FilterChip(due == t, { pick(t) }, { Text("Today") })
                FilterChip(due == tm, { pick(tm) }, { Text("Tomorrow") })
                val other = due != null && due != t && due != tm
                FilterChip(other, { picking = true }, { Text(if (other) dayLabel(due!!) else "Pick a date") }, leadingIcon = { Icon(PorchIcons.Calendar, null, Modifier.size(16.dp)) })
            }
        }
    }
    if (picking) PickDate(due, onDismiss = { picking = false }) { picked = it?.toString(); picking = false }
}

@Composable
private fun TaskRow(task: MiniTask, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val tint by animateColorAsState(if (task.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, label = "done")
    SwipeRow(modifier, onDelete = { removeTask(task) }, onDone = { tickAndTell(task) }, doneLabel = if (task.done) "Not done" else "Done", doneColor = TaskBlue) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Space.sm, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            TickButton(task.done, TaskBlue, priorityColors[task.priority].takeIf { it != Color.Unspecified } ?: MaterialTheme.colorScheme.outline) { tickAndTell(task) }
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(task.title, color = tint, textDecoration = if (task.done) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val due = parseDate(task.dueOn)
                val steps = task.steps.orEmpty()
                val bits = listOfNotNull(
                    due?.let { dayLabel(it) + (parseTime(task.dueTime)?.let { t -> " " + PrayerTimes.clock(t) } ?: "") },
                    everyLabel(task.repeat),
                    steps.takeIf { it.isNotEmpty() }?.let { "${it.count { s -> s.d }} of ${it.size} steps" },
                    task.list.takeIf { it.isNotBlank() },
                    task.notes.takeIf { it.isNotBlank() }?.lines()?.first(),
                )
                if (bits.isNotEmpty()) Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (!task.done && due != null && due.isBefore(today())) EventRed else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (task.repeat != "none") Icon(PorchIcons.Refresh, "Repeats", Modifier.padding(end = Space.md).size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (task.priority > 0 && !task.done) Icon(PorchIcons.FlagFull, if (task.priority == 2) "High priority" else "Medium priority",
                Modifier.padding(end = Space.md).size(18.dp), tint = priorityColors[task.priority])
        }
    }
}

@Composable
private fun TaskSheet(start: MiniTask, lists: List<String>, onDismiss: () -> Unit) {
    var task by remember { mutableStateOf(start) }
    var gone by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    var pickingTime by remember { mutableStateOf(false) }
    var newStep by remember { mutableStateOf("") }
    val steps = task.steps.orEmpty()
    fun withStep() = if (newStep.isBlank()) task else task.copy(steps = (steps + CheckItem(newStep.trim().take(200))).take(50))
    // swiping the sheet away keeps what was changed
    fun leave() {
        val last = withStep().let { it.copy(title = it.title.trim(), list = it.list.trim()) }
        if (gone) removeTask(start) else if (last != start && last.title.isNotBlank()) MiniApps.tasks.put(last)
        onDismiss()
    }
    PorchSheet("Task", onDismiss = { leave() }) { close ->
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            OutlinedTextField(task.title, { task = task.copy(title = it.take(300)) }, Modifier.fillMaxWidth(), label = { Text("Task") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(task.dueOn != null, { pickingDate = true }, { Text(parseDate(task.dueOn)?.let { dayLabel(it) } ?: "Add date") },
                    leadingIcon = { Icon(PorchIcons.Calendar, null, Modifier.size(16.dp)) })
                if (task.dueOn != null) FilterChip(task.dueTime != null, { pickingTime = true }, { Text(parseTime(task.dueTime)?.let { PrayerTimes.clock(it) } ?: "Add time") },
                    leadingIcon = { Icon(PorchIcons.Clock, null, Modifier.size(16.dp)) })
                if (task.dueOn != null) TextButton(onClick = { task = task.copy(dueOn = null, dueTime = null, repeat = "none") }) { Text("No date") }
            }
            if (task.dueTime != null) Text("Your phone reminds you at this time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Repeat", style = MaterialTheme.typography.labelLarge)
            RepeatChips(task.repeat) { r -> task = task.copy(repeat = r, dueOn = task.dueOn ?: if (r == "none") null else today().toString()) }
            Text("Steps", style = MaterialTheme.typography.labelLarge)
            Column {
                steps.forEachIndexed { i, s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TickButton(s.d, TaskBlue, MaterialTheme.colorScheme.outline) { task = task.copy(steps = steps.toMutableList().also { it[i] = s.copy(d = !s.d) }) }
                        Text(s.t, Modifier.weight(1f), textDecoration = if (s.d) TextDecoration.LineThrough else null,
                            color = if (s.d) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                        IconButton(onClick = { task = task.copy(steps = steps.filterIndexed { j, _ -> j != i }.ifEmpty { null }) }) { Icon(PorchIcons.Close, "Remove step", Modifier.size(18.dp)) }
                    }
                }
                if (steps.size < 50) OutlinedTextField(newStep, { newStep = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Add a step") }, shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(PorchIcons.Plus, null, Modifier.size(18.dp)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { task = withStep(); newStep = "" }))
            }
            Text("Priority", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("None", "Medium", "High").forEachIndexed { i, l ->
                    FilterChip(task.priority == i, { task = task.copy(priority = i) }, { Text(l) },
                        leadingIcon = if (i > 0) ({ Icon(PorchIcons.FlagFull, null, Modifier.size(16.dp), tint = priorityColors[i]) }) else null)
                }
            }
            OutlinedTextField(task.list, { task = task.copy(list = it.take(40)) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("List") }, placeholder = { Text("Like Home, Work or Shopping") })
            val others = lists.filter { it != task.list }
            if (others.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                others.forEach { l -> FilterChip(false, { task = task.copy(list = l) }, { Text(l) }) }
            }
            OutlinedTextField(task.notes, { task = task.copy(notes = it.take(2000)) }, Modifier.fillMaxWidth(), label = { Text("Details") }, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { gone = true; close {} }) {
                    Icon(PorchIcons.Trash, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp))
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { close {} }, enabled = task.title.isNotBlank()) { Text("Save") }
            }
        }
    }
    if (pickingDate) PickDate(parseDate(task.dueOn), onDismiss = { pickingDate = false }) {
        task = task.copy(dueOn = it?.toString(), dueTime = if (it == null) null else task.dueTime, repeat = if (it == null) "none" else task.repeat); pickingDate = false }
    if (pickingTime) PickTime(parseTime(task.dueTime), onDismiss = { pickingTime = false }) { task = task.copy(dueTime = it?.toString()); pickingTime = false }
}

@Composable
private fun RepeatChips(value: String, onPick: (String) -> Unit) =
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        repeatNames.forEach { (k, l) -> FilterChip(value == k, { onPick(k) }, { Text(l) }) }
    }

// Calendar ---------------------------------------------------------------------------------------

/** Everything on one day, in the order it is shown. */
internal class DayPlan(val holiday: String?, val birthdays: List<FriendBirthday>, val events: List<MiniEvent>, val tasks: List<MiniTask>, val money: List<com.porch.app.data.WalletPlan> = emptyList()) {
    val empty get() = holiday == null && birthdays.isEmpty() && events.isEmpty() && tasks.isEmpty() && money.isEmpty()
    /** The dots under a day: one per colour, at most three. */
    val dots: List<Color> get() = (events.map { eventColor(it.color) } + listOfNotNull(TaskBlue.takeIf { tasks.any { !it.done } }, MoneyAmber.takeIf { money.isNotEmpty() }, BirthdayPink.takeIf { birthdays.isNotEmpty() },
        HolidayGreen.takeIf { holiday != null })).distinct().take(3)
}
private val HolidayGreen = Color(0xFF1FA35B)
private val MoneyAmber = Color(0xFFD9A300)

/** Looks days up without going through every task and birthday each time. */
internal class Agenda(private val events: List<MiniEvent>, tasks: List<MiniTask>, birthdays: List<FriendBirthday>, private val money: Map<LocalDate, List<com.porch.app.data.WalletPlan>> = emptyMap()) {
    private val tasksOn = tasks.filter { it.dueOn != null }.groupBy { it.dueOn!!.take(10) }
    private val cakes = birthdays.groupBy { it.nextBirthday.drop(5).take(5) }   // "12-25"
    private val kept = HashMap<LocalDate, DayPlan>()
    fun on(d: LocalDate): DayPlan = kept.getOrPut(d) {
        DayPlan(holiday(d), cakes[d.toString().takeLast(5)].orEmpty(), events.filter { it.on(d) }.sortedBy { it.startTime ?: "" },
            tasksOn[d.toString()].orEmpty().sortedWith(compareBy({ it.done }, { it.dueTime ?: "9" })), money[d].orEmpty())
    }
}

private val baseMonth = YearMonth.of(2000, 1)
private const val MONTHS = 1200
private fun pageOf(ym: YearMonth) = java.time.temporal.ChronoUnit.MONTHS.between(baseMonth, ym).toInt().coerceIn(0, MONTHS - 1)
private fun leadOf(ym: YearMonth) = ym.atDay(1).dayOfWeek.value % 7          // Sunday = 0, as on most calendars in Bangladesh
private fun weeksOf(ym: YearMonth) = (leadOf(ym) + ym.lengthOfMonth() + 6) / 7

/** A month at a glance (swipe for the next): events, tasks with dates, friends' birthdays and holidays, the chosen day's plan, and what comes after. */
@Composable
fun CalendarScreen(onBack: () -> Unit, onTasks: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.events.open(me.id); MiniApps.tasks.open(me.id); MiniApps.plans.open(me.id); Birthdays.load(me.id); com.porch.app.notify.Reminders.openCards(me.id) }
    val events by MiniApps.events.rows.collectAsState()
    val tasks by MiniApps.tasks.rows.collectAsState()
    val birthdays by Birthdays.list.collectAsState()
    val plans by MiniApps.plans.rows.collectAsState()   // bills and debts from the Wallet, on their days
    val accounts by MiniApps.accounts.rows.collectAsState()
    val spending by MiniApps.entries.rows.collectAsState()
    val cards = remember(accounts, spending) { if (accounts.none { it.dueDay != null }) emptyList() else cardsDue(accounts, balances(accounts, spending), spending, today()) }
    val agenda = remember(events, tasks, birthdays, plans, cards) { Agenda(events, tasks, birthdays, moneyDays(plans + cards, today().plusMonths(13))) }
    val lists = remember(tasks) { tasks.map { it.list }.filter { it.isNotBlank() }.distinct().sorted() }
    var selected by rememberSaveable { mutableStateOf(today().toString()) }
    var editing by remember { mutableStateOf<MiniEvent?>(null) }
    var editingTask by remember { mutableStateOf<MiniTask?>(null) }
    val day = LocalDate.parse(selected)
    val pager = rememberPagerState(pageOf(YearMonth.from(day))) { MONTHS }
    val scope = rememberCoroutineScope()
    fun go(d: LocalDate) {
        selected = d.toString()
        val page = pageOf(YearMonth.from(d))
        // far away: jump next to it first, so it doesn't fly past every month between
        if (page != pager.currentPage) scope.launch {
            if (kotlin.math.abs(page - pager.currentPage) > 2) pager.scrollToPage(page + if (page > pager.currentPage) -1 else 1)
            pager.animateScrollToPage(page)
        }
    }
    LaunchedEffect(Unit) { if (MiniStart.take(MiniApp.Calendar)) { kotlinx.coroutines.delay(260); editing = MiniEvent(MiniApps.newId(), me.id, "", startsOn = selected) } }
    val plan = agenda.on(day)
    val coming = remember(agenda, selected) { (1L..45L).asSequence().map { day.plusDays(it) }.map { it to agenda.on(it) }.filter { !it.second.empty }.take(5).toList() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text("Calendar", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = { go(today()) }) { Text("Today") }
                    IconButton(onClick = onTasks) { Icon(PorchIcons.Done, "Tasks") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = MiniEvent(MiniApps.newId(), me.id, "", startsOn = selected) }) { Icon(PorchIcons.Plus, "New event") }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            item(key = "month") {
                MonthTitle(baseMonth.plusMonths(pager.targetPage.toLong()), onStep = { n -> scope.launch { pager.animateScrollToPage((pager.targetPage + n).coerceIn(0, MONTHS - 1)) } })
                MonthPager(pager, day, agenda, ::go)
            }
            item(key = "line") { HorizontalDivider(Modifier.padding(vertical = Space.sm)) }
            item(key = "day") { DayTitle(day) }
            if (plan.empty) item(key = "empty") {
                Text("Nothing planned. Tap + to add an event.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.animateItem().padding(horizontal = Space.lg, vertical = Space.md))
            }
            dayRows(day, plan, onOpenProfile, { editing = it }, { editingTask = it })
            if (coming.isNotEmpty()) {
                item(key = "coming") {
                    Text("Coming up", Modifier.animateItem().padding(start = Space.lg, top = Space.xl, bottom = 2.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                coming.forEach { (d, p) ->
                    item(key = "c$d") {
                        Text(dayLabel(d) + if (d.isBefore(today().plusDays(7))) "" else d.format(DateTimeFormatter.ofPattern(", EEEE", Locale.ENGLISH)),
                            Modifier.animateItem().fillMaxWidth().clickable(onClickLabel = "Go to this day") { go(d) }.padding(start = Space.lg, end = Space.lg, top = Space.md, bottom = 2.dp),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    dayRows(d, p, onOpenProfile, { editing = it }, { editingTask = it })
                }
            }
        }
    }
    editing?.let { e -> EventSheet(e, onDismiss = { editing = null }) }
    editingTask?.let { t -> TaskSheet(t, lists, onDismiss = { editingTask = null }) }
}

@Composable
private fun DayTitle(day: LocalDate) = Row(Modifier.padding(horizontal = Space.lg, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(day.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    val away = java.time.temporal.ChronoUnit.DAYS.between(today(), day)
    Text(when { away == 0L -> "Today"; away == 1L -> "Tomorrow"; away == -1L -> "Yesterday"; away > 0 -> "in $away days"; else -> "${-away} days ago" },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun androidx.compose.foundation.lazy.LazyListScope.dayRows(day: LocalDate, p: DayPlan, onOpenProfile: (String) -> Unit, onEvent: (MiniEvent) -> Unit, onTask: (MiniTask) -> Unit) {
    if (p.holiday != null) item(key = "h$day") { AgendaRow(HolidayGreen, PorchIcons.Flag, p.holiday, "Bangladesh", Modifier.animateItem()) }
    items(p.birthdays, key = { "b$day" + it.profileId }) { b ->
        AgendaRow(BirthdayPink, PorchIcons.Cake, "${b.displayName}'s birthday", "Friend", Modifier.animateItem(), onClick = { onOpenProfile(b.username) })
    }
    items(p.events, key = { "e$day" + it.id }) { e ->
        val time = parseTime(e.startTime)?.let { s -> PrayerTimes.clock(s) + (parseTime(e.endTime)?.let { " – " + PrayerTimes.clock(it) } ?: "") } ?: "All day"
        AgendaRow(eventColor(e.color), PorchIcons.Calendar, e.title, listOfNotNull(time, everyLabel(e.repeat), e.notes.lines().first().takeIf { it.isNotBlank() }).joinToString(" · "),
            Modifier.animateItem(), onClick = { onEvent(e) })
    }
    items(p.money, key = { "m$day" + it.id }) { m ->
        // the Wallet's amounts stay in the Wallet
        AgendaRow(MoneyAmber, PorchIcons.Wallet, m.name.ifBlank { "Wallet" }, when { m.kind == "lent" -> "Owes you"; m.kind == "borrowed" -> "You owe"; m.flow == "income" -> "Money coming in"; cardOf(m) != null -> "Card to pay"; else -> "Bill" } + " · Wallet",
            Modifier.animateItem(), onClick = { com.porch.app.ui.PendingLink.uri.value = android.net.Uri.parse("porch://apps/wallet") })
    }
    items(p.tasks, key = { "t$day" + it.id }) { t ->
        AgendaRow(TaskBlue, null, t.title, listOfNotNull(parseTime(t.dueTime)?.let { PrayerTimes.clock(it) } ?: "Task", everyLabel(t.repeat)).joinToString(" · "),
            Modifier.animateItem(), done = t.done, onTick = { tickAndTell(t) }, onClick = { onTask(t) })
    }
}

/** The month's name between two arrows; a new name slides in from the side it comes from. */
@Composable
internal fun MonthTitle(ym: YearMonth, canGoOn: Boolean = true, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onStep(-1) }) { Icon(PorchIcons.Left, "Previous month") }
        androidx.compose.animation.AnimatedContent(ym, Modifier.weight(1f), transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (androidx.compose.animation.slideInHorizontally(tween(220)) { way * it / 6 } + androidx.compose.animation.fadeIn(tween(220))) togetherWith
                (androidx.compose.animation.slideOutHorizontally(tween(160)) { -way * it / 6 } + androidx.compose.animation.fadeOut(tween(120)))
        }, contentAlignment = Alignment.Center, label = "month") { m ->
            Text(m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        IconButton(onClick = { onStep(1) }, enabled = canGoOn) { Icon(PorchIcons.Right, "Next month") }
    }
}

@Composable
private fun MonthPager(pager: PagerState, selected: LocalDate, agenda: Agenda, onPick: (LocalDate) -> Unit) {
    Column(Modifier.padding(horizontal = Space.sm)) {
        Row {
            listOf(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY).forEach { d ->
                Text(d.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), Modifier.weight(1f).padding(vertical = 4.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().layout { measurable, limits ->
            // As tall as the month needs; between a month of five weeks and one of six it grows with your finger.
            val at = pager.currentPage + pager.currentPageOffsetFraction
            val left = kotlin.math.floor(at).toInt(); val part = at - left
            fun weeks(p: Int) = weeksOf(baseMonth.plusMonths(p.coerceIn(0, MONTHS - 1).toLong()))
            val tall = ((weeks(left) * (1 - part) + weeks(left + 1) * part) * DAY.toPx()).toInt()
            val page = measurable.measure(limits.copy(minHeight = (6 * DAY.toPx()).toInt(), maxHeight = (6 * DAY.toPx()).toInt()))
            layout(page.width, tall) { page.place(0, 0) }
        }, beyondViewportPageCount = 1, verticalAlignment = Alignment.Top, key = { it }) { page ->
            MonthGrid(baseMonth.plusMonths(page.toLong()), selected, agenda, onPick)
        }
    }
}
private val DAY = 50.dp

@Composable
private fun MonthGrid(ym: YearMonth, selected: LocalDate, agenda: Agenda, onPick: (LocalDate) -> Unit) {
    val start = ym.atDay(1).minusDays(leadOf(ym).toLong())
    val t = today()
    Column {
        for (w in 0 until weeksOf(ym)) Row {
            for (i in 0..6) {
                val d = start.plusDays((w * 7 + i).toLong())
                DayCell(d, YearMonth.from(d) == ym, d == selected, d == t, agenda.on(d).dots, Modifier.weight(1f)) { onPick(d) }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, inMonth: Boolean, chosen: Boolean, isToday: Boolean, dots: List<Color>, modifier: Modifier, onPick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.primary
    val fill by animateFloatAsState(if (chosen) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 600f), label = "day")
    Box(
        modifier.height(DAY).drawBehind {
            val r = 21.dp.toPx()
            if (fill > 0f) drawCircle(ink, r * (0.6f + 0.4f * fill), alpha = fill.coerceIn(0f, 1f))
            if (isToday && !chosen) drawCircle(ink, r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
        }.clickable(interactionSource = null, indication = null, onClickLabel = d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)), onClick = onPick),
        contentAlignment = Alignment.Center,
    ) {
        Text("${d.dayOfMonth}", style = MaterialTheme.typography.bodyMedium, fontWeight = if (isToday || chosen) FontWeight.Bold else FontWeight.Normal,
            color = when { chosen -> MaterialTheme.colorScheme.onPrimary; !inMonth -> MaterialTheme.colorScheme.outline; else -> MaterialTheme.colorScheme.onSurface })
        if (dots.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            dots.forEach { c -> Box(Modifier.size(5.dp).background(if (chosen) MaterialTheme.colorScheme.onPrimary else if (inMonth) c else c.copy(alpha = 0.4f), CircleShape)) }
        }
    }
}

@Composable
private fun AgendaRow(color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector?, title: String, sub: String, modifier: Modifier = Modifier, done: Boolean = false,
                      onTick: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(start = Space.lg, end = Space.sm).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(36.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, textDecoration = if (done) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onTick != null) TickButton(done, color, color, onTick)
        else if (icon != null) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(22.dp), tint = color) }
    }
}

private val reminders = listOf(null to "When it starts", 10 to "10 min before", 30 to "30 min before", 60 to "1 hour before", 1440 to "1 day before", -1 to "None")

@Composable
private fun EventSheet(start: MiniEvent, onDismiss: () -> Unit) {
    var e by remember { mutableStateOf(start) }
    var gone by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }    // "start", "end", "from", "to"
    val exists = remember { MiniApps.events.get(start.id) != null }
    fun leave() {
        if (gone) {
            MiniApps.events.put(start.copy(deleted = true))
            if (!com.porch.app.data.ViewAs.on) AppState.toast("Event deleted", "Undo") { MiniApps.events.put(start) }
        } else if (e.title.isNotBlank() && e != start) MiniApps.events.put(e.copy(title = e.title.trim()))
        onDismiss()
    }
    PorchSheet(if (exists) "Event" else "New event", onDismiss = { leave() }) { close ->
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            OutlinedTextField(e.title, { e = e.copy(title = it.take(200)) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(true, { picking = "start" }, { Text(dayLabel(LocalDate.parse(e.startsOn))) }, leadingIcon = { Icon(PorchIcons.Calendar, null, Modifier.size(16.dp)) })
                FilterChip(e.endsOn != null, { picking = "end" }, { Text(parseDate(e.endsOn)?.let { "Until " + dayLabel(it) } ?: "Several days?") })
                FilterChip(e.startTime != null, { picking = "from" }, { Text(parseTime(e.startTime)?.let { PrayerTimes.clock(it) } ?: "All day") },
                    leadingIcon = { Icon(PorchIcons.Clock, null, Modifier.size(16.dp)) })
                if (e.startTime != null) FilterChip(e.endTime != null, { picking = "to" }, { Text(parseTime(e.endTime)?.let { "to " + PrayerTimes.clock(it) } ?: "End time") })
            }
            Text("Colour", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                eventColors.forEach { (name, _) ->
                    val on = e.color == name || name == "" && eventColors.none { it.first == e.color }
                    Box(Modifier.size(42.dp).clip(CircleShape).clickable(onClickLabel = name.ifEmpty { "red" }) { e = e.copy(color = name) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(30.dp).background(eventColor(name), CircleShape), contentAlignment = Alignment.Center) { if (on) Icon(PorchIcons.Check, "Chosen", Modifier.size(18.dp), tint = Color.White) }
                    }
                }
            }
            Text("Repeat", style = MaterialTheme.typography.labelLarge)
            RepeatChips(e.repeat) { r -> e = e.copy(repeat = r) }
            Text("Remind me", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                // an all-day event reminds in the morning, so minutes before it make no sense
                reminders.filter { (m, _) -> e.startTime != null || m == null || m == 1440 || m == -1 }.forEach { (m, l) ->
                    FilterChip(e.remindMin == m, { e = e.copy(remindMin = m) }, { Text(if (e.startTime == null && m == null) "That morning" else l) })
                }
            }
            OutlinedTextField(e.notes, { e = e.copy(notes = it.take(2000)) }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (exists) TextButton(onClick = { gone = true; close {} }) {
                    Icon(PorchIcons.Trash, null, tint = MaterialTheme.colorScheme.error); Spacer(Modifier.width(6.dp))
                    Text(if (start.repeat == "none") "Delete" else "Delete all of them", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { close {} }, enabled = e.title.isNotBlank()) { Text("Save") }
            }
        }
    }
    when (picking) {
        "start" -> PickDate(parseDate(e.startsOn), allowClear = false, onDismiss = { picking = null }) { d ->
            if (d != null) e = e.copy(startsOn = d.toString(), endsOn = e.endsOn?.takeIf { it >= d.toString() }); picking = null }
        "end" -> PickDate(parseDate(e.endsOn) ?: parseDate(e.startsOn), onDismiss = { picking = null }) { d ->
            e = e.copy(endsOn = d?.takeIf { it.toString() > e.startsOn }?.toString()); picking = null }
        "from" -> PickTime(parseTime(e.startTime), onDismiss = { picking = null }) { t ->
            e = e.copy(startTime = t?.toString(), endTime = if (t == null) null else e.endTime?.takeIf { x -> e.endsOn != null || parseTime(x)?.isAfter(t) == true },
                remindMin = if (t == null) e.remindMin?.takeIf { it == 1440 || it == -1 } else e.remindMin); picking = null }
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
    PorchDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pick a time") },
        text = { TimePicker(state, Modifier.fillMaxWidth()) },
        confirmButton = { DialogConfirm(onClick = { onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        dismissButton = { DialogCancel(onClick = onDismiss) { Text("Cancel") } },
        extraButton = { if (initial != null) TextButton(onClick = { onPick(null) }, Modifier.fillMaxWidth()) { Text("Clear") } },
    )
}
