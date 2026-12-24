package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.CheckItem
import com.porch.app.data.MiniApps
import com.porch.app.data.MiniNote
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay

/** Keep-style note colours, soft enough for dark mode too. */
private val noteColors = listOf(
    "" to Color.Transparent, "red" to Color(0xFFF28B82), "orange" to Color(0xFFFBBC04), "yellow" to Color(0xFFFFF475),
    "green" to Color(0xFFCCFF90), "teal" to Color(0xFFA7FFEB), "blue" to Color(0xFFAECBFA), "purple" to Color(0xFFD7AEFB),
    "pink" to Color(0xFFFDCFE8), "brown" to Color(0xFFE6C9A8), "gray" to Color(0xFFE8EAED),
)

@Composable
private fun noteBg(name: String): Color {
    val c = noteColors.firstOrNull { it.first == name }?.second ?: Color.Transparent
    if (c == Color.Transparent) return MaterialTheme.colorScheme.surfaceContainerLow
    // in dark mode, a deep version of the same colour so text stays readable
    return if (MaterialTheme.colorScheme.background.luminance() < 0.5f) c.copy(alpha = 0.28f) else c.copy(alpha = 0.55f)
}

private fun Color.luminance() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private fun MiniNote.isEmpty() = title.isBlank() && body.isBlank() && checklist.isNullOrEmpty()

/** All your notes, like Google Keep: pinned first, colours, labels, an archive, and search. */
@Composable
fun NotesScreen(onBack: () -> Unit, onOpen: (String?) -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.notes.open(me.id) }
    val all by MiniApps.notes.rows.collectAsState()
    val waiting by MiniApps.notes.waiting.collectAsState()
    val online by com.porch.app.data.Connectivity.online.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var archive by rememberSaveable { mutableStateOf(false) }
    var wide by com.porch.app.ui.components.rememberLast("notes-wide", false)          // one note per line
    var sort by com.porch.app.ui.components.rememberLast("notes-sort", "edited")
    var menu by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }                      // hold a note to choose several
    var coloring by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val picked = remember(all, chosen) { all.filter { it.id in chosen } }
    androidx.activity.compose.BackHandler(chosen.isNotEmpty() || searching) { if (chosen.isNotEmpty()) { chosen = emptySet() } else { searching = false; query = "" } }
    fun change(said: String?, how: (MiniNote) -> MiniNote) {
        val before = picked
        MiniApps.notes.putAll(before.map(how)); chosen = emptySet(); coloring = false
        if (said != null && !com.porch.app.data.ViewAs.on) AppState.toast(said, "Undo") { MiniApps.notes.putAll(before) }
    }
    fun open(n: MiniNote) { if (chosen.isEmpty()) onOpen(n.id) else chosen = if (n.id in chosen) chosen - n.id else chosen + n.id }
    fun hold(n: MiniNote) { if (!com.porch.app.data.ViewAs.on) { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); chosen = chosen + n.id } }
    val labels = remember(all) { all.flatMap { it.labels }.distinct().sorted() }
    if (label != null && label !in labels) label = null
    val shown = remember(all, archive, label, query, sort) { all.filter { n ->
        n.archived == archive && !n.isEmpty() && (label == null || label in n.labels) &&
            (query.isBlank() || n.title.contains(query, true) || n.body.contains(query, true) ||
                n.checklist.orEmpty().any { it.t.contains(query, true) })
    }.sortedWith(when (sort) {
        "title" -> compareBy<MiniNote, String>(String.CASE_INSENSITIVE_ORDER) { it.title.ifBlank { it.body.ifBlank { "\uFFFF" } } }
        "created" -> compareByDescending { it.createdAt ?: "9999" }
        else -> compareByDescending { it.updatedAt ?: "9999" }
    }) }
    val pinned = remember(shown) { shown.filter { it.pinned } }
    val others = remember(shown) { shown.filterNot { it.pinned } }

    Scaffold(
        topBar = {
            if (chosen.isNotEmpty()) TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                navigationIcon = { IconButton(onClick = { chosen = emptySet() }) { Icon(PorchIcons.Close, "Stop choosing") } },
                title = { Text("${picked.size}", fontWeight = FontWeight.Bold) },
                actions = {
                    val allPinned = picked.all { it.pinned }
                    if (!archive) IconButton(onClick = { change(null) { it.copy(pinned = !allPinned) } }) { Icon(if (allPinned) PorchIcons.PinFull else PorchIcons.Pin, if (allPinned) "Unpin" else "Pin") }
                    IconButton(onClick = { coloring = !coloring }) { Icon(PorchIcons.Palette, "Colour") }
                    IconButton(onClick = { change(if (archive) "Back in your notes" else "Archived") { it.copy(archived = !archive, pinned = false) } }) {
                        Icon(if (archive) PorchIcons.Unarchive else PorchIcons.Archive, if (archive) "Unarchive" else "Archive") }
                    IconButton(onClick = { change(if (picked.size == 1) "Note deleted" else "${picked.size} notes deleted") { it.copy(deleted = true) } }) { Icon(PorchIcons.Trash, "Delete") }
                },
            )
            else TopAppBar(
                navigationIcon = { IconButton(onClick = { if (searching) { searching = false; query = "" } else if (archive) archive = false else onBack() }) { Icon(PorchIcons.Back, "Back") } },
                title = { if (searching) SearchField(query, "Search your notes") { query = it } else Text(if (archive) "Archive" else "Notes", fontWeight = FontWeight.Bold) },
                actions = {
                    if (!online && waiting > 0) Icon(PorchIcons.CloudOff, "$waiting changes will sync when you're online", Modifier.padding(end = 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!searching) IconButton(onClick = { searching = true }) { Icon(PorchIcons.Search, "Search notes") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(PorchIcons.More, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(if (wide) "Two in a row" else "One in a row") }, { wide = !wide; menu = false }, leadingIcon = { Icon(PorchIcons.Layers, null) })
                            DropdownMenuItem({ Text(if (archive) "Notes" else "Archive") }, { archive = !archive; label = null; menu = false }, leadingIcon = { Icon(if (archive) PorchIcons.Note else PorchIcons.Archive, null) })
                            androidx.compose.material3.HorizontalDivider()
                            listOf("edited" to "Last edited first", "created" to "Newest first", "title" to "A to Z").forEach { (k, l) ->
                                DropdownMenuItem({ Text(l) }, { sort = k; menu = false }, leadingIcon = { if (sort == k) Icon(PorchIcons.Check, "Chosen") })
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = { if (!archive && chosen.isEmpty()) FloatingActionButton(onClick = { onOpen(null) }) { Icon(PorchIcons.Plus, "New note") } },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            com.porch.app.ui.components.GrowIn(coloring && chosen.isNotEmpty()) { ColorRow(picked.map { it.color }.distinct().singleOrNull()) { c -> change(null) { it.copy(color = c) } } }
            if (labels.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(label == null, { label = null }, { Text("All") })
                labels.forEach { l -> FilterChip(label == l, { label = if (label == l) null else l }, { Text(l) }, leadingIcon = { Icon(PorchIcons.Tag, null, Modifier.size(16.dp)) }) }
            }
            if (shown.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(Space.xl), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (archive) PorchIcons.Archive else PorchIcons.Note, null, Modifier.size(64.dp), tint = Color(0xFFF5B700))
                    Spacer(Modifier.height(Space.md))
                    Text(when { query.isNotBlank() -> "No notes match"; archive -> "Archived notes show here"; else -> "Notes you add show here" },
                        style = MaterialTheme.typography.titleMedium)
                    if (!archive && query.isBlank()) Text("Lists, ideas, anything. They work without internet too.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                return@Column
            }
            LazyVerticalStaggeredGrid(
                if (wide) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(160.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Space.md, end = Space.md, top = Space.sm, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalItemSpacing = 8.dp,
            ) {
                if (pinned.isNotEmpty()) {
                    item(key = "pinned", span = StaggeredGridItemSpan.FullLine) { Section("Pinned", Modifier.animateItem()) }
                    items(pinned, key = { it.id }) { n -> NoteCard(n, n.id in chosen, Modifier.animateItem(), onHold = { hold(n) }) { open(n) } }
                    if (others.isNotEmpty()) item(key = "others", span = StaggeredGridItemSpan.FullLine) { Section("Others", Modifier.animateItem()) }
                }
                items(others, key = { it.id }) { n -> NoteCard(n, n.id in chosen, Modifier.animateItem(), onHold = { hold(n) }) { open(n) } }
            }
        }
    }
}

@Composable
private fun Section(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))

@Composable
private fun NoteCard(n: MiniNote, chosen: Boolean, modifier: Modifier, onHold: () -> Unit, onClick: () -> Unit) {
    val back by androidx.compose.animation.animateColorAsState(noteBg(n.color), label = "note")
    val edge by androidx.compose.animation.animateColorAsState(
        if (chosen) MaterialTheme.colorScheme.primary else if (n.color.isEmpty()) MaterialTheme.colorScheme.outlineVariant else Color.Transparent, label = "edge")
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(back)
            .border(BorderStroke(if (chosen) 2.5.dp else 1.dp, edge), RoundedCornerShape(14.dp))
            .combinedClickable(onLongClick = onHold, onLongClickLabel = "Choose", onClick = onClick).semantics { selected = chosen }.padding(12.dp),
    ) {
        if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (n.title.isNotBlank() && (n.body.isNotBlank() || !n.checklist.isNullOrEmpty())) Spacer(Modifier.height(4.dp))
        val list = n.checklist
        if (list != null) {
            val done = list.count { it.d }
            if (done > 0) Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.LinearProgressIndicator({ done / list.size.toFloat() }, Modifier.weight(1f).height(4.dp).clip(CircleShape), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), gapSize = 0.dp, drawStopIndicator = {})
                Text("$done/${list.size}", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            list.sortedBy { it.d }.take(8).forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (item.d) PorchIcons.SquareCheck else PorchIcons.Square, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(item.t, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (item.d) TextDecoration.LineThrough else null,
                        color = if (item.d) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
            if (list.size > 8) Text("+ ${list.size - 8} more", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (n.body.isNotBlank()) {
            Text(n.body, style = MaterialTheme.typography.bodySmall, maxLines = 10, overflow = TextOverflow.Ellipsis)
        }
        n.reminderAt?.let { com.porch.app.data.parseInstant(it) }?.let { at ->
            val past = at.isBefore(java.time.Instant.now())
            Row(Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.BellRing, "Reminder", Modifier.size(12.dp))
                Text(reminderText(at), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall, textDecoration = if (past) TextDecoration.LineThrough else null)
            }
        }
        if (n.labels.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            n.labels.take(3).forEach { l ->
                Text(l, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

private fun reminderText(at: java.time.Instant): String {
    val z = at.atZone(java.time.ZoneId.systemDefault())
    return dayLabel(z.toLocalDate()) + ", " + PrayerTimes.clock(z.toLocalTime())
}

@Composable
private fun ColorRow(now: String?, onPick: (String) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        noteColors.forEach { (name, c) ->
            Box(Modifier.size(36.dp).clip(CircleShape).background(if (name.isEmpty()) MaterialTheme.colorScheme.surface else c)
                .border(2.dp, if (now == name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable(onClickLabel = if (name.isEmpty()) "No colour" else name) { onPick(name) })
        }
    }

internal fun noteText(n: MiniNote) = buildString {
    if (n.title.isNotBlank()) appendLine(n.title)
    n.checklist?.forEach { appendLine((if (it.d) "☑ " else "☐ ") + it.t) } ?: append(n.body)
}.trim()

internal fun wordsIn(n: MiniNote) = (listOf(n.title, n.body) + n.checklist.orEmpty().map { it.t }).sumOf { t -> t.split(Regex("\\s+")).count { it.isNotBlank() } }

/** One note, saved as you type (on the phone at once, to the database when there's internet). */
@Composable
fun NoteEditor(id: String?, onBack: () -> Unit) {
    val me = AppState.me ?: return
    val noteId = rememberSaveable { id ?: MiniApps.newId() }
    val start = remember { MiniApps.notes.get(noteId) ?: MiniNote(noteId, me.id) }
    var saved by remember { mutableStateOf(start) }
    // Undo and redo: a step is a burst of typing, not every letter.
    var past by remember { mutableStateOf(listOf<MiniNote>()) }
    var future by remember { mutableStateOf(listOf<MiniNote>()) }
    val lastStep = remember { longArrayOf(0L) }
    // Every list item keeps its own number, so ticking or moving one glides instead of swapping words.
    val nextKey = remember { intArrayOf(start.checklist?.size ?: 0) }
    var keys by remember { mutableStateOf(start.checklist.orEmpty().indices.toList()) }
    var focusKey by remember { mutableStateOf<Int?>(null) }
    var foldDone by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun freshKeys(n: MiniNote) = n.checklist.orEmpty().map { nextKey[0]++ }
    fun edit(to: MiniNote, newKeys: List<Int>? = null) {
        val words = to.title != saved.title || to.body != saved.body || to.checklist != saved.checklist
        if (words) {
            val now = System.currentTimeMillis()
            if (now - lastStep[0] > 800 || past.isEmpty() || newKeys != null) past = (past + saved).takeLast(60)
            lastStep[0] = now; future = emptyList()
        }
        if (newKeys != null) keys = newKeys else if (to.checklist?.size != saved.checklist?.size) keys = freshKeys(to)
        saved = to
    }
    /** Goes to another step's words; colour, labels and the rest stay as they are. */
    fun jump(to: MiniNote) { saved = saved.copy(title = to.title, body = to.body, checklist = to.checklist); keys = freshKeys(saved); lastStep[0] = 0 }
    fun undo() { past.lastOrNull()?.let { future = future + saved; past = past.dropLast(1); jump(it) } }
    fun redo() { future.lastOrNull()?.let { past = past + saved; future = future.dropLast(1); jump(it) } }
    val note = saved
    var colors by remember { mutableStateOf(false) }
    var addingLabel by remember { mutableStateOf(false) }
    var remindStep by remember { mutableStateOf(0) }           // 1: pick a day, 2: pick a time
    var remindDay by remember { mutableStateOf<java.time.LocalDate?>(null) }
    val context = LocalContext.current

    // Compared with what's saved now, not with how it was opened: going back to the start with Undo is a change too.
    fun unsaved(): Boolean {
        val kept = MiniApps.notes.get(noteId) ?: return saved != start && !saved.isEmpty()
        val touched = saved != start || past.isNotEmpty() || future.isNotEmpty()
        return touched && saved.copy(updatedAt = null, createdAt = null) != kept.copy(updatedAt = null, createdAt = null)
    }
    // Save a moment after typing stops; an empty new note is never saved.
    LaunchedEffect(note) {
        if (!unsaved()) return@LaunchedEffect
        delay(400)
        MiniApps.notes.put(note)
    }
    fun leave() {
        if (unsaved()) MiniApps.notes.put(saved)
        onBack()
    }
    androidx.activity.compose.BackHandler { leave() }

    Scaffold(
        containerColor = noteBg(note.color).let { if (note.color.isEmpty()) MaterialTheme.colorScheme.background else it.compositeOver(MaterialTheme.colorScheme.background) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = { IconButton(onClick = { leave() }) { Icon(PorchIcons.Back, "Back") } },
                title = {},
                actions = {
                    if (past.isNotEmpty() || future.isNotEmpty()) {
                        IconButton(onClick = { undo() }, enabled = past.isNotEmpty()) { Icon(PorchIcons.Undo, "Undo") }
                        IconButton(onClick = { redo() }, enabled = future.isNotEmpty()) { Icon(PorchIcons.Undo, "Redo", Modifier.graphicsLayer { scaleX = -1f }) }
                    }
                    IconButton(onClick = { edit(note.copy(pinned = !note.pinned)) }) {
                        Icon(if (note.pinned) PorchIcons.PinFull else PorchIcons.Pin, if (note.pinned) "Unpin" else "Pin")
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(PorchIcons.More, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text(if (note.archived) "Unarchive" else "Archive") }, { menu = false; edit(note.copy(archived = !note.archived, pinned = false)); leave() },
                                leadingIcon = { Icon(if (note.archived) PorchIcons.Unarchive else PorchIcons.Archive, null) })
                            if (!com.porch.app.data.ViewAs.on) {   // the owner's view: looking, not taking a copy
                                DropdownMenuItem({ Text("Share") }, {
                                    menu = false
                                    context.startActivity(android.content.Intent.createChooser(
                                        android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, noteText(note)), "Share note"))
                                }, leadingIcon = { Icon(PorchIcons.Share, null) })
                                if (!note.isEmpty()) DropdownMenuItem({ Text("Make a copy") }, {
                                    menu = false
                                    MiniApps.notes.put(note.copy(id = MiniApps.newId(), title = if (note.title.isBlank()) "" else (note.title.take(190) + " (copy)"), pinned = false, reminderAt = null, createdAt = null, updatedAt = null))
                                    AppState.toast("Copy made. It's in your notes.")
                                }, leadingIcon = { Icon(PorchIcons.Copy, null) })
                            }
                            if (MiniApps.notes.get(noteId) != null) DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, {
                                menu = false
                                MiniApps.notes.put(note.copy(deleted = true)); onBack()
                                if (!com.porch.app.data.ViewAs.on) AppState.toast("Note deleted", "Undo") { MiniApps.notes.put(note) }
                            }, leadingIcon = { Icon(PorchIcons.Trash, null, tint = MaterialTheme.colorScheme.error) })
                            androidx.compose.material3.HorizontalDivider()
                            val edited = com.porch.app.data.parseInstant(note.updatedAt)
                            Text((if (edited != null) "Edited ${reminderText(edited)}\n" else "") + wordsIn(note).let { if (it == 1) "1 word" else "$it words" }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
            )
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().imePadding().padding(horizontal = Space.sm, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { colors = !colors }) { Icon(PorchIcons.Palette, "Colour") }
                IconButton(onClick = {
                    edit(if (note.checklist == null)
                        note.copy(checklist = note.body.lines().filter { it.isNotBlank() }.map { CheckItem(it.trim()) }.ifEmpty { listOf(CheckItem()) }, body = "")
                    else note.copy(body = note.checklist!!.joinToString("\n") { it.t }, checklist = null))
                }) { Icon(PorchIcons.Checklist, if (note.checklist == null) "Make a checklist" else "Make plain text") }
                IconButton(onClick = { addingLabel = true }) { Icon(PorchIcons.Tag, "Add a label") }
                IconButton(onClick = { remindStep = 1 }) {
                    Icon(if (note.reminderAt != null) PorchIcons.BellRing else PorchIcons.BellPlus,
                        if (note.reminderAt != null) "Change the reminder" else "Remind me", tint = if (note.reminderAt != null) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                }
                note.reminderAt?.let { r ->
                    val at = com.porch.app.data.parseInstant(r)?.atZone(java.time.ZoneId.systemDefault())
                    if (at != null) Text(at.format(java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a")), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { remindStep = 1 })
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().padding(horizontal = Space.lg)) {
            item(key = "colors") { com.porch.app.ui.components.GrowIn(colors) { ColorRow(note.color) { edit(note.copy(color = it)) } } }
            item(key = "title") {
                BasicTextField(note.title, { edit(note.copy(title = it.take(200))) },
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    decorationBox = { inner -> if (note.title.isEmpty()) Text("Title", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
            }
            if (note.labels.isNotEmpty()) item(key = "labels") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    note.labels.forEach { l ->
                        androidx.compose.material3.InputChip(true, { edit(note.copy(labels = note.labels - l)) }, { Text(l) },
                            trailingIcon = { Icon(PorchIcons.Close, "Remove label $l", Modifier.size(16.dp)) })
                    }
                }
            }
            val list = note.checklist
            if (list == null) item {
                BasicTextField(note.body, { edit(note.copy(body = it.take(20000))) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 160.dp),
                    decorationBox = { inner -> if (note.body.isEmpty()) Text("Note", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
            } else {
                fun set(to: List<CheckItem>, k: List<Int> = keys) = edit(note.copy(checklist = to), k)
                fun addAfter(i: Int) {
                    if (list.size >= 200) return
                    val k = nextKey[0]++
                    set(list.toMutableList().apply { add(i + 1, CheckItem()) }, keys.toMutableList().apply { add(i + 1, k) }); focusKey = k
                }
                fun remove(i: Int) {
                    set(list.filterIndexed { j, _ -> j != i }, keys.filterIndexed { j, _ -> j != i }); focusKey = keys.getOrNull(if (i > 0) i - 1 else 1)
                }
                // unticked first, then ticked, like Keep
                val open = list.indices.filter { !list[it].d }
                val done = list.indices.filter { list[it].d }
                @Composable fun Line(i: Int, modifier: Modifier) = CheckLine(
                    list[i], modifier, focus = focusKey == keys[i], onFocused = { focusKey = null },
                    onTick = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm); set(list.toMutableList().also { it[i] = list[i].copy(d = !list[i].d) }) },
                    onText = { v -> edit(note.copy(checklist = list.toMutableList().also { it[i] = list[i].copy(t = v.take(300)) })) },
                    onNext = { addAfter(i) }, onRemove = { remove(i) },
                    onMove = if (list[i].d) null else { by ->
                        val at = open.indexOf(i); val to = open.getOrNull(at + by)
                        if (to != null) {
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                            set(list.toMutableList().apply { add(to, removeAt(i)) }, keys.toMutableList().apply { add(to, removeAt(i)) })
                        }
                        to != null
                    },
                )
                items(open, key = { "i${keys[it]}" }) { i -> Line(i, Modifier.animateItem()) }
                if (list.size < 200) item(key = "add") {
                    TextButton(onClick = { addAfter(open.lastOrNull() ?: -1) }, Modifier.animateItem()) {
                        Icon(PorchIcons.Plus, null); Spacer(Modifier.width(6.dp)); Text("List item")
                    }
                }
                if (done.isNotEmpty()) {
                    item(key = "ticked") {
                        val turn by androidx.compose.animation.core.animateFloatAsState(if (foldDone) 0f else 90f, label = "fold")
                        Row(Modifier.animateItem().fillMaxWidth().clickable { foldDone = !foldDone }.padding(horizontal = 14.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(PorchIcons.Right, null, Modifier.size(18.dp).graphicsLayer { rotationZ = turn })
                            Text(if (done.size == 1) "1 ticked item" else "${done.size} ticked items", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (!foldDone) items(done, key = { "i${keys[it]}" }) { i -> Line(i, Modifier.animateItem()) }
                }
                item(key = "end") { Spacer(Modifier.height(160.dp)) }
            }
        }
    }

    if (addingLabel) {
        var text by remember { mutableStateOf("") }
        val existing = MiniApps.notes.rows.value.flatMap { it.labels }.distinct().filter { it !in note.labels }
        PorchDialog(
            onDismissRequest = { addingLabel = false },
            title = { Text("Add a label") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.take(30) }, singleLine = true, placeholder = { Text("Like Work or Recipes") }, modifier = Modifier.fillMaxWidth())
                    if (existing.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        existing.forEach { l -> FilterChip(false, { edit(note.copy(labels = (note.labels + l).take(10))); addingLabel = false }, { Text(l) }) }
                    }
                }
            },
            confirmButton = {
                DialogConfirm(enabled = text.isNotBlank(), onClick = {
                    edit(note.copy(labels = (note.labels + text.trim()).distinct().take(10))); addingLabel = false
                }) { Text("Add") }
            },
            dismissButton = { DialogCancel(onClick = { addingLabel = false }) { Text("Cancel") } },
        )
    }
    if (remindStep == 1) PickDate(note.reminderAt?.let { com.porch.app.data.parseInstant(it)?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate() },
        onDismiss = { remindStep = 0 }) { d ->
        if (d == null) { edit(note.copy(reminderAt = null)); remindStep = 0 } else { remindDay = d; remindStep = 2 }
    }
    if (remindStep == 2) PickTime(null, onDismiss = { remindStep = 0 }) { t ->
        val d = remindDay
        if (d != null && t != null) {
            val at = d.atTime(t).atZone(java.time.ZoneId.systemDefault()).toInstant()
            if (at.isBefore(java.time.Instant.now())) AppState.toast("Pick a time that hasn't passed yet.")
            else edit(note.copy(reminderAt = at.toString()))
        }
        remindStep = 0
    }
}

/** One line of a checklist: tick, words, a handle to drag it, and a cross. Enter makes the next line. */
@Composable
private fun CheckLine(item: CheckItem, modifier: Modifier, focus: Boolean, onFocused: () -> Unit, onTick: () -> Unit, onText: (String) -> Unit, onNext: () -> Unit, onRemove: () -> Unit, onMove: ((Int) -> Boolean)?) {
    val asked = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(focus) { if (focus) { runCatching { asked.requestFocus() }; onFocused() } }
    var tall by remember { mutableStateOf(1) }
    var pulled by remember { mutableStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    val move by androidx.compose.runtime.rememberUpdatedState(onMove)
    var words by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(item.t, androidx.compose.ui.text.TextRange(item.t.length))) }
    if (words.text != item.t) words = words.copy(text = item.t)
    Row(modifier.onSizeChanged { tall = it.height.coerceAtLeast(1) }.zIndex(if (holding) 1f else 0f).graphicsLayer { translationY = pulled; scaleX = if (holding) 1.02f else 1f }, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onTick) { Icon(if (item.d) PorchIcons.SquareCheck else PorchIcons.Square, if (item.d) "Untick" else "Tick") }
        BasicTextField(words, { v ->
            val line = v.text.indexOf('\n')
            if (line >= 0) onNext() else { words = v.copy(text = v.text.take(300)); if (v.text != item.t) onText(words.text) }
        }, Modifier.weight(1f).focusRequester(asked).onPreviewKeyEvent { k ->
            if (k.key == androidx.compose.ui.input.key.Key.Backspace && k.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && item.t.isEmpty()) { onRemove(); true } else false
        },
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = if (item.d) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (item.d) TextDecoration.LineThrough else null),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = { onNext() }),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { inner -> if (item.t.isEmpty()) Text("List item", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
        IconButton(onClick = onRemove, Modifier.size(40.dp)) { Icon(PorchIcons.Close, "Remove item", Modifier.size(18.dp)) }
        if (onMove != null) Icon(PorchIcons.Drag, "Drag to move", Modifier.size(width = 32.dp, height = 44.dp).padding(horizontal = 7.dp).pointerInput(Unit) {
            detectDragGestures(onDragStart = { holding = true }, onDragEnd = { holding = false; pulled = 0f }, onDragCancel = { holding = false; pulled = 0f }) { change, by ->
                change.consume(); pulled += by.y
                if (pulled > tall * 0.6f) { if (move?.invoke(1) == true) pulled -= tall } else if (pulled < -tall * 0.6f) { if (move?.invoke(-1) == true) pulled += tall }
            }
        }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}
