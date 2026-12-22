package com.porch.app.ui.apps

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.outlined.AddAlert
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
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
    val labels = remember(all) { all.flatMap { it.labels }.distinct().sorted() }
    val shown = all.filter { n ->
        n.archived == archive && !n.isEmpty() && (label == null || label in n.labels) &&
            (query.isBlank() || n.title.contains(query, true) || n.body.contains(query, true) ||
                n.checklist.orEmpty().any { it.t.contains(query, true) })
    }.sortedByDescending { it.updatedAt ?: "9999" }
    val pinned = shown.filter { it.pinned }
    val others = shown.filterNot { it.pinned }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { if (searching) { searching = false; query = "" } else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    if (searching) BasicTextField(query, { query = it }, singleLine = true, textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth(),
                        decorationBox = { inner -> if (query.isEmpty()) Text("Search your notes", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
                    else Text(if (archive) "Archive" else "Notes", fontWeight = FontWeight.Bold)
                },
                actions = {
                    if (!online && waiting > 0) Icon(Icons.Outlined.CloudOff, "$waiting changes will sync when you're online", Modifier.padding(end = 8.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!searching) IconButton(onClick = { searching = true }) { Icon(Icons.Outlined.Search, "Search notes") }
                    IconButton(onClick = { archive = !archive }) { Icon(if (archive) Icons.Outlined.StickyNote2 else Icons.Outlined.Archive, if (archive) "Notes" else "Archive") }
                },
            )
        },
        floatingActionButton = { if (!archive) FloatingActionButton(onClick = { onOpen(null) }) { Icon(Icons.Filled.Add, "New note") } },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (labels.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(label == null, { label = null }, { Text("All") })
                labels.forEach { l -> FilterChip(label == l, { label = if (label == l) null else l }, { Text(l) }, leadingIcon = { Icon(Icons.Outlined.Label, null, Modifier.size(16.dp)) }) }
            }
            if (shown.isEmpty()) {
                Column(Modifier.fillMaxSize().padding(Space.xl), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (archive) Icons.Outlined.Archive else Icons.Outlined.StickyNote2, null, Modifier.size(64.dp), tint = Color(0xFFF5B700))
                    Spacer(Modifier.height(Space.md))
                    Text(when { query.isNotBlank() -> "No notes match"; archive -> "Archived notes show here"; else -> "Notes you add show here" },
                        style = MaterialTheme.typography.titleMedium)
                    if (!archive && query.isBlank()) Text("Lists, ideas, anything. They work without internet too.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                return@Column
            }
            LazyVerticalStaggeredGrid(
                StaggeredGridCells.Adaptive(160.dp), Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = Space.md, end = Space.md, top = Space.sm, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalItemSpacing = 8.dp,
            ) {
                if (pinned.isNotEmpty()) {
                    item(span = StaggeredGridItemSpan.FullLine) { Section("Pinned") }
                    items(pinned, key = { it.id }) { NoteCard(it) { onOpen(it.id) } }
                    if (others.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine) { Section("Others") }
                }
                items(others, key = { it.id }) { NoteCard(it) { onOpen(it.id) } }
            }
        }
    }
}

@Composable
private fun Section(text: String) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))

@Composable
private fun NoteCard(n: MiniNote, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(noteBg(n.color))
            .border(BorderStroke(1.dp, if (n.color.isEmpty()) MaterialTheme.colorScheme.outlineVariant else Color.Transparent), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(12.dp),
    ) {
        if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (n.title.isNotBlank() && (n.body.isNotBlank() || !n.checklist.isNullOrEmpty())) Spacer(Modifier.height(4.dp))
        val list = n.checklist
        if (list != null) {
            list.take(8).forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (item.d) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
        if (n.labels.isNotEmpty()) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            n.labels.take(3).forEach { l ->
                Text(l, style = MaterialTheme.typography.labelSmall, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

/** One note, saved as you type (on the phone at once, to the database when there's internet). */
@Composable
fun NoteEditor(id: String?, onBack: () -> Unit) {
    val me = AppState.me ?: return
    val noteId = rememberSaveable { id ?: MiniApps.newId() }
    val start = remember { MiniApps.notes.get(noteId) ?: MiniNote(noteId, me.id) }
    var note by remember { mutableStateOf(start) }
    var colors by remember { mutableStateOf(false) }
    var addingLabel by remember { mutableStateOf(false) }
    var remindStep by remember { mutableStateOf(0) }           // 1: pick a day, 2: pick a time
    var remindDay by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // Save a moment after typing stops; an empty new note is never saved.
    LaunchedEffect(note) {
        if (note == start) return@LaunchedEffect
        delay(400)
        if (!(note.isEmpty() && MiniApps.notes.get(noteId) == null)) MiniApps.notes.put(note)
    }
    fun leave() {
        if (note != start && !(note.isEmpty() && MiniApps.notes.get(noteId) == null)) MiniApps.notes.put(note)
        onBack()
    }
    androidx.activity.compose.BackHandler { leave() }

    Scaffold(
        containerColor = noteBg(note.color).let { if (note.color.isEmpty()) MaterialTheme.colorScheme.background else it.compositeOver(MaterialTheme.colorScheme.background) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = { IconButton(onClick = { leave() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {},
                actions = {
                    IconButton(onClick = { note = note.copy(pinned = !note.pinned) }) {
                        Icon(if (note.pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (note.pinned) "Unpin" else "Pin")
                    }
                    IconButton(onClick = { note = note.copy(archived = !note.archived, pinned = false); leave() }) {
                        Icon(if (note.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive, if (note.archived) "Unarchive" else "Archive")
                    }
                    IconButton(onClick = {
                        val text = buildString {
                            if (note.title.isNotBlank()) appendLine(note.title)
                            note.checklist?.forEach { appendLine((if (it.d) "☑ " else "☐ ") + it.t) } ?: append(note.body)
                        }.trim()
                        context.startActivity(android.content.Intent.createChooser(
                            android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), "Share note"))
                    }) { Icon(Icons.Outlined.Share, "Share") }
                },
            )
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().imePadding().padding(horizontal = Space.sm, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { colors = !colors }) { Icon(Icons.Outlined.Palette, "Colour") }
                IconButton(onClick = {
                    note = if (note.checklist == null)
                        note.copy(checklist = note.body.lines().filter { it.isNotBlank() }.map { CheckItem(it.trim()) }.ifEmpty { listOf(CheckItem()) }, body = "")
                    else note.copy(body = note.checklist!!.joinToString("\n") { it.t }, checklist = null)
                }) { Icon(Icons.Outlined.Checklist, if (note.checklist == null) "Make a checklist" else "Make plain text") }
                IconButton(onClick = { addingLabel = true }) { Icon(Icons.Outlined.Label, "Add a label") }
                IconButton(onClick = { remindStep = 1 }) {
                    Icon(if (note.reminderAt != null) Icons.Outlined.NotificationsActive else Icons.Outlined.AddAlert,
                        if (note.reminderAt != null) "Change the reminder" else "Remind me", tint = if (note.reminderAt != null) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                }
                note.reminderAt?.let { r ->
                    val at = runCatching { java.time.Instant.parse(r).atZone(java.time.ZoneId.systemDefault()) }.getOrNull()
                    if (at != null) Text(at.format(java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a")), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { remindStep = 1 })
                }
                Spacer(Modifier.weight(1f))
                if (MiniApps.notes.get(noteId) != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete note") }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize().padding(horizontal = Space.lg)) {
            if (colors) item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    noteColors.forEach { (name, c) ->
                        Box(Modifier.size(36.dp).clip(CircleShape).background(if (name.isEmpty()) MaterialTheme.colorScheme.surface else c)
                            .border(2.dp, if (note.color == name) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                            .clickable(onClickLabel = if (name.isEmpty()) "No colour" else name) { note = note.copy(color = name) })
                    }
                }
            }
            item {
                BasicTextField(note.title, { note = note.copy(title = it.take(200)) },
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    decorationBox = { inner -> if (note.title.isEmpty()) Text("Title", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
            }
            val list = note.checklist
            if (list == null) item {
                BasicTextField(note.body, { note = note.copy(body = it.take(20000)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 160.dp),
                    decorationBox = { inner -> if (note.body.isEmpty()) Text("Note", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
            } else {
                // unticked first, then ticked, like Keep
                val order = list.indices.sortedBy { list[it].d }
                itemsIndexed(order, key = { _, i -> i }) { _, i ->
                    val item = list[i]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { note = note.copy(checklist = list.toMutableList().also { it[i] = item.copy(d = !item.d) }) }) {
                            Icon(if (item.d) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, if (item.d) "Untick" else "Tick")
                        }
                        BasicTextField(item.t, { v -> note = note.copy(checklist = list.toMutableList().also { it[i] = item.copy(t = v.take(300)) }) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = if (item.d) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                textDecoration = if (item.d) TextDecoration.LineThrough else null),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.weight(1f),
                            decorationBox = { inner -> if (item.t.isEmpty()) Text("List item", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
                        IconButton(onClick = { note = note.copy(checklist = list.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Filled.Close, "Remove item", Modifier.size(18.dp)) }
                    }
                }
                item {
                    if (list.size < 200) TextButton(onClick = { note = note.copy(checklist = list + CheckItem()) }) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("List item")
                    }
                    Spacer(Modifier.height(160.dp))
                }
            }
            if (note.labels.isNotEmpty()) item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    note.labels.forEach { l ->
                        androidx.compose.material3.InputChip(true, { note = note.copy(labels = note.labels - l) }, { Text(l) },
                            trailingIcon = { Icon(Icons.Filled.Close, "Remove label $l", Modifier.size(16.dp)) })
                    }
                }
            }
        }
    }

    if (addingLabel) {
        var text by remember { mutableStateOf("") }
        val existing = MiniApps.notes.rows.value.flatMap { it.labels }.distinct().filter { it !in note.labels }
        AlertDialog(
            onDismissRequest = { addingLabel = false },
            title = { Text("Add a label") },
            text = {
                Column {
                    OutlinedTextField(text, { text = it.take(30) }, singleLine = true, placeholder = { Text("Like Work or Recipes") })
                    if (existing.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        existing.forEach { l -> FilterChip(false, { note = note.copy(labels = (note.labels + l).take(10)); addingLabel = false }, { Text(l) }) }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = text.isNotBlank(), onClick = {
                    note = note.copy(labels = (note.labels + text.trim()).distinct().take(10)); addingLabel = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { addingLabel = false }) { Text("Cancel") } },
        )
    }
    if (remindStep == 1) PickDate(note.reminderAt?.let { runCatching { java.time.Instant.parse(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.getOrNull() },
        onDismiss = { remindStep = 0 }) { d ->
        if (d == null) { note = note.copy(reminderAt = null); remindStep = 0 } else { remindDay = d; remindStep = 2 }
    }
    if (remindStep == 2) PickTime(null, onDismiss = { remindStep = 0 }) { t ->
        val d = remindDay
        if (d != null && t != null) {
            val at = d.atTime(t).atZone(java.time.ZoneId.systemDefault()).toInstant()
            if (at.isBefore(java.time.Instant.now())) AppState.toast("Pick a time that hasn't passed yet.")
            else note = note.copy(reminderAt = at.toString())
        }
        remindStep = 0
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        text = { Text("Delete this note?") },
        confirmButton = {
            TextButton(onClick = { MiniApps.notes.put(note.copy(deleted = true)); confirmDelete = false; onBack() }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}
