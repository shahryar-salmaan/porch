package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.gestures.detectTapGestures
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
import com.porch.app.ui.components.Text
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

internal fun MiniNote.isEmpty() = title.isBlank() && body.isBlank() && checklist.orEmpty().all { it.t.isBlank() }
/** What "All notes" shows: a note opened and left empty is hidden there, so it is not counted anywhere either. */
internal fun inNotes(n: MiniNote) = !n.archived && !n.isEmpty()

/** Where a note stands when arranged by hand: its own place, or when it was made (so new ones come first). */
internal fun placeOf(n: MiniNote): Double = n.position ?: com.porch.app.data.parseInstant(n.createdAt)?.let { it.toEpochMilli() / 1000.0 } ?: 1e12

/** The number that puts a note between its new neighbours, so moving one changes only that one. */
internal fun placeBetween(above: MiniNote?, below: MiniNote?): Double? = when {
    above != null && below != null -> (placeOf(above) + placeOf(below)) / 2
    below != null -> placeOf(below) + 1
    above != null -> placeOf(above) - 1
    else -> null
}

/** Links written in a note, to open with a tap. */
internal fun linksIn(text: String): List<String> =
    Regex("(?:https?://|www\\.)[^\\s<>\"]+", RegexOption.IGNORE_CASE).findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?', ';', ':') }.distinct().take(5).toList()

private fun notePrefs(context: android.content.Context) = context.getSharedPreferences("notes", android.content.Context.MODE_PRIVATE)
private const val KEEP_DAYS = 60L

/** All your notes: hold one to choose it or drag it to its place, tap one and it opens out of its own card. */
@Composable
fun NotesScreen(onBack: () -> Unit) {
    val me = AppState.me ?: return
    LaunchedEffect(me.id) { MiniApps.notes.open(me.id) }
    val context = LocalContext.current
    val all by MiniApps.notes.rows.collectAsState()
    val gone by MiniApps.notes.gone.collectAsState()
    val waiting by MiniApps.notes.waiting.collectAsState()
    val online by com.porch.app.data.Connectivity.online.collectAsState()
    val looking = com.porch.app.data.ViewAs.on
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var label by rememberSaveable { mutableStateOf<String?>(null) }
    var section by rememberSaveable { mutableStateOf("notes") }                        // "notes", "reminders", "archive" or "trash"
    val prefs = remember { runCatching { notePrefs(context) }.getOrNull() }
    var wide by remember { mutableStateOf(prefs?.getBoolean("wide", false) ?: false) } // one note per line
    var sort by remember { mutableStateOf(prefs?.getString("sort", null) ?: "custom") }
    var sheet by remember { mutableStateOf<String?>(null) }                            // "menu", "sort", "labels", "label"
    var emptying by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(emptySet<String>()) }
    var coloring by remember { mutableStateOf(false) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val trash = section == "trash"
    val pool = if (trash) gone else all
    val picked = remember(pool, chosen) { pool.filter { it.id in chosen } }
    fun go(to: String) { section = to; label = null; chosen = emptySet(); coloring = false }
    fun change(said: String?, how: (MiniNote) -> MiniNote) {
        val before = picked
        MiniApps.notes.putAll(before.map(how)); chosen = emptySet(); coloring = false
        if (said != null && !looking) AppState.toast(said, "Undo") { MiniApps.notes.putAll(before) }
    }
    val labels = remember(all) { all.flatMap { it.labels }.distinct().sortedBy { it.lowercase() } }
    if (label != null && label !in labels) label = null
    val now = java.time.Instant.now()
    val shown = remember(pool, section, label, query, sort) {
        val old = now.minus(KEEP_DAYS, java.time.temporal.ChronoUnit.DAYS)
        pool.filter { n ->
            !n.isEmpty() && (label == null || label in n.labels) && when (section) {
                "trash" -> com.porch.app.data.parseInstant(n.updatedAt)?.isAfter(old) != false
                "reminders" -> n.reminderAt != null
                else -> n.archived == (section == "archive")
            } && (query.isBlank() || n.title.contains(query, true) || n.body.contains(query, true) || n.checklist.orEmpty().any { it.t.contains(query, true) } || n.labels.any { it.contains(query, true) })
        }.sortedWith(when {
            trash || sort == "edited" -> compareByDescending { it.updatedAt ?: "9999" }
            section == "reminders" -> compareBy({ com.porch.app.data.parseInstant(it.reminderAt)?.isBefore(now) }, { com.porch.app.data.parseInstant(it.reminderAt) })
            sort == "title" -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.ifBlank { it.body.ifBlank { "\uFFFF" } } }
            sort == "created" -> compareByDescending { it.createdAt ?: "9999" }
            else -> compareByDescending { placeOf(it) }
        })
    }

    // Opening and closing a note: the card grows into the page and back. The list underneath stays where it is.
    val stage = rememberNoteStage()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) { if (MiniStart.take(MiniApp.Notes)) stage.open(scope, MiniApps.newId(), null, "new") }

    // Dragging a card to another place (only when arranged by hand)
    val grid = androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState()
    var dragged by remember { mutableStateOf<String?>(null) }
    var dragAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }  // the dragged card's corner, in the grid
    var order by remember { mutableStateOf<List<String>?>(null) }                        // while dragging: the group as it would become
    var lastSwap by remember { mutableStateOf<String?>(null) }
    val canArrange = section == "notes" && sort == "custom" && query.isBlank() && !looking
    fun arranged(group: List<MiniNote>): List<MiniNote> {
        val ids = order ?: return group
        return if (dragged != null && group.any { it.id == dragged }) group.sortedBy { ids.indexOf(it.id) } else group
    }
    val pinned = if (section == "notes") arranged(remember(shown) { shown.filter { it.pinned } }) else emptyList()
    val others = if (section == "notes") arranged(remember(shown) { shown.filterNot { it.pinned } }) else shown
    val groups by androidx.compose.runtime.rememberUpdatedState(pinned to others)

    fun hold(n: MiniNote) {
        if (looking || n.id in chosen) return
        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); chosen = chosen + n.id
    }
    fun tap(n: MiniNote) {
        if (chosen.isNotEmpty() || trash) { if (!looking) chosen = if (n.id in chosen) chosen - n.id else chosen + n.id }
        else { keyboard?.hide(); stage.open(scope, n.id, n) }
    }
    fun moveStart(n: MiniNote) {
        hold(n)
        if (!canArrange || chosen.any { it != n.id }) return
        val spot = grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == n.id } ?: return
        dragged = n.id; lastSwap = null; order = (if (n.pinned) groups.first else groups.second).map { it.id }
        dragAt = androidx.compose.ui.geometry.Offset(spot.offset.x.toFloat(), spot.offset.y.toFloat())
    }
    fun move(by: androidx.compose.ui.geometry.Offset) {
        val id = dragged ?: return
        if (chosen.isNotEmpty()) chosen = emptySet()   // it is being moved, not chosen
        dragAt += by
        val info = grid.layoutInfo
        val mine = info.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        val centre = dragAt + androidx.compose.ui.geometry.Offset(mine.size.width / 2f, mine.size.height / 2f)
        val ids = order ?: return
        val over = info.visibleItemsInfo.firstOrNull { it.key != id && it.key in ids && centre.x >= it.offset.x && centre.x < it.offset.x + it.size.width && centre.y >= it.offset.y && centre.y < it.offset.y + it.size.height }
        if (over == null) lastSwap = null
        else if (over.key != lastSwap) {
            lastSwap = over.key as String
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
            order = ids.toMutableList().apply { val to = indexOf(lastSwap); remove(id); add(to, id) }
        }
        // near the top or bottom the list moves along
        val edge = mine.size.height / 2f
        if (dragAt.y < info.viewportStartOffset && by.y <= 0) grid.dispatchRawDelta(-14f)
        else if (dragAt.y + edge > info.viewportEndOffset - edge / 2 && by.y >= 0) grid.dispatchRawDelta(14f)
    }
    fun moveEnd() {
        val id = dragged ?: return
        val group = if (groups.first.any { it.id == id }) groups.first else groups.second
        val at = group.indexOfFirst { it.id == id }
        val note = group.getOrNull(at)
        val was = shown.filter { it.pinned == note?.pinned }.indexOfFirst { it.id == id }
        if (note != null && at != was) placeBetween(group.getOrNull(at - 1), group.getOrNull(at + 1))?.let { MiniApps.notes.put(note.copy(position = it)) }
        dragged = null; order = null
    }

    androidx.activity.compose.BackHandler(stage.id == null && (chosen.isNotEmpty() || searching || section != "notes")) {
        if (chosen.isNotEmpty()) chosen = emptySet() else if (searching) { searching = false; query = "" } else go("notes")
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { stage.root = it }) {
        Scaffold(
            // a screen reader must not walk through the list under an open note
            modifier = if (stage.id != null) Modifier.clearAndSetSemantics { } else Modifier,
            topBar = {
                androidx.compose.animation.Crossfade(chosen.isNotEmpty(), animationSpec = androidx.compose.animation.core.tween(160), label = "bar") { choosing ->
                    if (choosing) TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        navigationIcon = { IconButton(onClick = { chosen = emptySet() }) { Icon(PorchIcons.Close, "Stop choosing") } },
                        title = { Text("${picked.size}", fontWeight = FontWeight.Bold) },
                        actions = {
                            if (trash) {
                                TextButton(onClick = { change(if (picked.size == 1) "Note restored" else "${picked.size} notes restored") { it.copy(deleted = false) } }) { Text("Restore") }
                                TextButton(onClick = { sheet = "forever" }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                            } else {
                                val allPinned = picked.all { it.pinned }
                                val archive = picked.any { !it.archived }
                                if (section != "archive") IconButton(onClick = { change(null) { it.copy(pinned = !allPinned, archived = false) } }) { Icon(if (allPinned) PorchIcons.PinFull else PorchIcons.Pin, if (allPinned) "Unpin" else "Pin") }
                                IconButton(onClick = { coloring = !coloring }) { Icon(PorchIcons.Palette, "Colour") }
                                IconButton(onClick = { sheet = "label" }) { Icon(PorchIcons.Tag, "Add a label") }
                                IconButton(onClick = { change(if (archive) "Archived" else "Back in your notes") { it.copy(archived = archive, pinned = false) } }) {
                                    Icon(if (archive) PorchIcons.Archive else PorchIcons.Unarchive, if (archive) "Archive" else "Unarchive") }
                                IconButton(onClick = { change(if (picked.size == 1) "Moved to Trash" else "${picked.size} notes moved to Trash") { trashed(it) } }) { Icon(PorchIcons.Trash, "Delete") }
                            }
                        },
                    )
                    else if (section == "notes") TopAppBar(
                        navigationIcon = { IconButton(onClick = { if (searching) { searching = false; query = ""; keyboard?.hide() } else onBack() }) { Icon(PorchIcons.Back, "Back") } },
                        title = {
                            Row(Modifier.fillMaxWidth().height(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .then(if (searching) Modifier else Modifier.clickable(onClickLabel = "Search your notes") { searching = true }).padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    if (searching) SearchField(query, "Search your notes") { query = it }
                                    else Text("Search your notes", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (searching) { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp)) } }
                                else {
                                    IconButton(onClick = { wide = !wide; prefs?.edit()?.putBoolean("wide", wide)?.apply() }, Modifier.size(42.dp)) {
                                        androidx.compose.animation.Crossfade(wide, label = "layout") { w -> Icon(if (w) PorchIcons.Apps else PorchIcons.Rows, if (w) "Show two in a row" else "Show one in a row", Modifier.size(21.dp)) } }
                                    IconButton(onClick = { sheet = "sort" }, Modifier.size(42.dp)) { Icon(PorchIcons.Sort, "Sort", Modifier.size(21.dp)) }
                                }
                            }
                        },
                        actions = {
                            if (!online && waiting > 0) Icon(PorchIcons.CloudOff, "$waiting changes will sync when you're online", Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            IconButton(onClick = { keyboard?.hide(); sheet = "menu" }) { Icon(PorchIcons.Menu, "Reminders, archive, trash and labels") }
                        },
                    )
                    else TopAppBar(
                        navigationIcon = { IconButton(onClick = { go("notes") }) { Icon(PorchIcons.Back, "Back to your notes") } },
                        title = { Text(when (section) { "archive" -> "Archive"; "trash" -> "Trash"; else -> "Reminders" }, fontWeight = FontWeight.Bold) },
                        actions = { if (trash && shown.isNotEmpty() && !looking) TextButton(onClick = { emptying = true }) { Text("Empty") } },
                    )
                }
            },
            floatingActionButton = {
                if (section == "notes" && chosen.isEmpty() && !looking) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val list = labels.firstOrNull { it == label }
                    androidx.compose.material3.SmallFloatingActionButton(onClick = { stage.open(scope, MiniApps.newId(), null, "list", list) },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface) { Icon(PorchIcons.Checklist, "New checklist", Modifier.size(20.dp)) }
                    FloatingActionButton(onClick = { stage.open(scope, MiniApps.newId(), null, "new", list) }) { Icon(PorchIcons.Plus, "New note") }
                }
            },
        ) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                com.porch.app.ui.components.GrowIn(coloring && chosen.isNotEmpty()) { ColorRow(picked.map { it.color }.distinct().singleOrNull()) { c -> change(null) { it.copy(color = c) } } }
                if (labels.isNotEmpty() && section == "notes") Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(label == null, { label = null }, { Text("All") })
                    labels.forEach { l -> FilterChip(label == l, { label = if (label == l) null else l }, { Text(l) }, leadingIcon = { Icon(PorchIcons.Tag, null, Modifier.size(16.dp)) }) }
                }
                if (trash && shown.isNotEmpty()) Text("Notes here go for good after $KEEP_DAYS days. Tap one to restore it.", Modifier.padding(horizontal = Space.lg, vertical = Space.sm),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (shown.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(Space.xl), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(when (section) { "archive" -> PorchIcons.Archive; "trash" -> PorchIcons.Trash; "reminders" -> PorchIcons.Bell; else -> PorchIcons.Note }, null, Modifier.size(64.dp), tint = NoteYellow)
                        Spacer(Modifier.height(Space.md))
                        Text(when { query.isNotBlank() -> "No notes match"; section == "archive" -> "Archived notes show here"; trash -> "Trash is empty"; section == "reminders" -> "Notes with a reminder show here"; else -> "Notes you add show here" },
                            style = MaterialTheme.typography.titleMedium)
                        if (section == "notes" && query.isBlank()) Text("Lists, ideas, anything. They work without internet too.", textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    return@Column
                }
                @Composable fun Card(n: MiniNote, modifier: Modifier) {
                    val moving = dragged == n.id
                    val lift by androidx.compose.animation.core.animateFloatAsState(if (moving) 1f else 0f, label = "lift")
                    val current by androidx.compose.runtime.rememberUpdatedState(n)
                    NoteFace(n, n.id in chosen, modifier
                        .zIndex(if (moving) 2f else 0f)
                        .graphicsLayer {
                            alpha = if (stage.id == n.id) 0f else 1f    // it is the open note now
                            if (moving) grid.layoutInfo.visibleItemsInfo.firstOrNull { it.key == n.id }?.let { translationX = dragAt.x - it.offset.x; translationY = dragAt.y - it.offset.y }
                            scaleX = 1f + 0.03f * lift; scaleY = scaleX; shadowElevation = 10.dp.toPx() * lift; shape = CardShape
                        }
                        .spotOf(stage, n.id).clip(CardShape)
                        .combinedClickable(onLongClick = { hold(current) }, onLongClickLabel = "Choose", onClick = { tap(current) })
                        .pointerInput(n.id) { detectDragGesturesAfterLongPress({ moveStart(current) }, { moveEnd() }, { moveEnd() }) { change, by -> if (dragged != null) { change.consume(); move(by) } } }
                        .semantics { selected = n.id in chosen })
                }
                LazyVerticalStaggeredGrid(
                    if (wide) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(160.dp), Modifier.fillMaxSize(), grid,
                    contentPadding = PaddingValues(start = Space.md, end = Space.md, top = Space.sm, bottom = 160.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalItemSpacing = 8.dp,
                ) {
                    if (pinned.isNotEmpty()) {
                        item(key = "pinned", span = StaggeredGridItemSpan.FullLine) { Section("Pinned", Modifier.animateItem()) }
                        items(pinned, key = { it.id }) { n -> Card(n, if (dragged == n.id) Modifier else Modifier.animateItem()) }
                        if (others.isNotEmpty()) item(key = "others", span = StaggeredGridItemSpan.FullLine) { Section("Others", Modifier.animateItem()) }
                    }
                    items(others, key = { it.id }) { n -> Card(n, if (dragged == n.id) Modifier else Modifier.animateItem()) }
                }
            }
        }
        NoteStageView(stage, all)
    }

    @Composable fun Pick(icon: androidx.compose.ui.graphics.vector.ImageVector?, text: String, on: Boolean = false, extra: String? = null, onClick: () -> Unit) =
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm).clip(RoundedCornerShape(16.dp)).background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = Space.lg).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp)) { if (icon != null) Icon(icon, null) }
            Text(text, Modifier.weight(1f).padding(start = Space.lg), style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (extra != null) Text(extra, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    fun count(n: Int) = n.takeIf { it > 0 }?.toString()
    when (sheet) {
        "menu" -> com.porch.app.ui.components.PorchSheet("Notes", onDismiss = { sheet = null }) { close ->
            Pick(PorchIcons.Note, "All notes", section == "notes" && label == null, count(all.count(::inNotes))) { close { go("notes") } }
            Pick(PorchIcons.Bell, "Reminders", section == "reminders", count(all.count { it.reminderAt != null })) { close { go("reminders") } }
            Pick(PorchIcons.Archive, "Archive", section == "archive", count(all.count { it.archived && !it.isEmpty() })) { close { go("archive") } }
            if (!looking) Pick(PorchIcons.Trash, "Trash", trash) { close { go("trash") } }
            if (labels.isNotEmpty()) {
                Row(Modifier.padding(start = Space.xl, end = Space.md, top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    Text("Labels", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!looking) TextButton(onClick = { close { sheet = "labels" } }) { Text("Edit") }
                }
                labels.forEach { l -> Pick(PorchIcons.Tag, l, section == "notes" && label == l, count(all.count { l in it.labels && inNotes(it) })) { close { go("notes"); label = l } } }
            }
        }
        "sort" -> com.porch.app.ui.components.PorchSheet("Sort by", onDismiss = { sheet = null }) { close ->
            listOf("custom" to "My order (hold and drag a note)", "edited" to "Last edited", "created" to "Newest", "title" to "A to Z").forEach { (k, l) ->
                Pick(if (sort == k) PorchIcons.Check else null, l, sort == k) { sort = k; prefs?.edit()?.putString("sort", k)?.apply(); close {} }
            }
        }
        "labels" -> LabelsSheet(labels, all) { sheet = null }
        "label" -> LabelDialog(labels, { sheet = null }) { l -> change(null) { it.copy(labels = (it.labels + l).distinct().take(10)) }; sheet = null }
    }
    val forever = if (emptying) shown else if (sheet == "forever") picked else null
    if (forever != null) PorchDialog(
        onDismissRequest = { emptying = false; sheet = null },
        title = { Text(if (emptying) "Empty Trash?" else if (forever.size == 1) "Delete this note for good?" else "Delete ${forever.size} notes for good?") },
        text = { Text("What was written in ${if (forever.size == 1) "it" else "them"} can't be brought back.") },
        confirmButton = { DialogConfirm(danger = true, onClick = {
            MiniApps.notes.putAll(forever.map { wiped(it) }); chosen = emptySet(); emptying = false; sheet = null
        }) { Text("Delete") } },
        dismissButton = { DialogCancel(onClick = { emptying = false; sheet = null }) { Text("Cancel") } },
    )
}

private val NoteYellow = Color(0xFFF5B700)
private val CardShape = RoundedCornerShape(14.dp)

/** Into the Trash, with the time, so it shows on top there. */
internal fun trashed(n: MiniNote) = n.copy(deleted = true, updatedAt = java.time.Instant.now().toString())
/** Gone for good: the words go from every device and the server at once; the empty row follows within 60 days. */
internal fun wiped(n: MiniNote) = MiniNote(n.id, n.profileId, deleted = true)

// Opening a note out of its card -----------------------------------------------------------------

/** Which note is open, how far it has opened (0: a card, 1: the page), and where every card is. */
internal class NoteStage(id: String?) {
    var id by mutableStateOf(id)
    var root: androidx.compose.ui.layout.LayoutCoordinates? = null
    val spots = HashMap<String, androidx.compose.ui.layout.LayoutCoordinates>()
    val part = androidx.compose.animation.core.Animatable(if (id == null) 0f else 1f)
    var from by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var face by mutableStateOf<MiniNote?>(null)
    var kind = "note"; var label: String? = null
    private var closing = false
    /** Opened with +: it is simply there, and simply gone again (the owner's wish). A card still grows into its note. */
    private var plain = false

    private fun spot(key: String): androidx.compose.ui.geometry.Rect? {
        val base = root?.takeIf { it.isAttached } ?: return null
        val rect = spots[key]?.takeIf { it.isAttached }?.let { base.localBoundingBoxOf(it, clipBounds = false) } ?: return null
        return rect.takeIf { it.bottom > 0 && it.top < base.size.height && it.width > 0 }
    }
    fun open(scope: kotlinx.coroutines.CoroutineScope, note: String, card: MiniNote?, kind: String = "note", label: String? = null) {
        if (id != null) return
        this.kind = kind; this.label = label
        plain = card == null
        if (plain) {
            from = null; face = null
            scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { part.snapTo(1f) }   // before it is drawn
            id = note
            return
        }
        from = spot(note); face = card; id = note
        scope.launch {
            withFrameNanos { }   // the page is built before it starts to move
            part.animateTo(1f, androidx.compose.animation.core.tween(340, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)))
        }
    }
    fun close(scope: kotlinx.coroutines.CoroutineScope) {
        val note = id ?: return
        if (closing) return
        closing = true
        if (plain) { scope.launch { id = null; part.snapTo(0f); closing = false }; return }
        scope.launch {
            withFrameNanos { }; withFrameNanos { }   // a new or changed card finds its place first
            face = MiniApps.notes.get(note); from = if (face == null) null else spot(note)
            part.animateTo(0f, androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)))
            id = null; closing = false
        }
    }
    /** Swiping back pulls the page a little towards its card. */
    suspend fun pull(by: Float) { if (!closing && !plain && part.targetValue == 1f) part.snapTo(1f - 0.12f * by) }
}

@Composable
internal fun rememberNoteStage(): NoteStage =
    rememberSaveable(saver = androidx.compose.runtime.saveable.Saver<NoteStage, String>({ it.id }, { NoteStage(it) })) { NoteStage(null) }

@Composable
private fun Modifier.spotOf(stage: NoteStage, key: String): Modifier {
    androidx.compose.runtime.DisposableEffect(key) { onDispose { stage.spots.remove(key) } }
    return onGloballyPositioned { stage.spots[key] = it }
}

private fun ramp(v: Float, a: Float, b: Float) = ((v - a) / (b - a)).coerceIn(0f, 1f)

/** Only moves layers while it runs (no measuring), so it stays smooth on slow phones. */
@Composable
private fun NoteStageView(stage: NoteStage, all: List<MiniNote>) {
    val id = stage.id ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val part = stage.part
    val still by remember { androidx.compose.runtime.derivedStateOf { part.value == 1f } }
    val showFace by remember { androidx.compose.runtime.derivedStateOf { part.value < 0.4f } }
    val color = all.firstOrNull { it.id == id }?.color ?: stage.face?.color.orEmpty()
    androidx.compose.runtime.key(id) {
        fun box(w: Float, h: Float): androidx.compose.ui.geometry.Rect =
            stage.from?.let { androidx.compose.ui.geometry.lerp(it, androidx.compose.ui.geometry.Rect(0f, 0f, w, h), part.value) } ?: androidx.compose.ui.geometry.Rect(0f, 0f, w, h)
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.4f * part.value) }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
        Box(Modifier.fillMaxSize().graphicsLayer {
            if (part.value == 1f) return@graphicsLayer
            val c = box(size.width, size.height); val k = c.width / size.width
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
            scaleX = k; scaleY = k; translationX = c.left; translationY = c.top
            if (stage.from == null) { alpha = ramp(part.value, 0f, 0.7f); translationY = (1f - part.value) * 60.dp.toPx() }
            clip = true
            shape = PageShape(c.height / k, (14.dp.toPx() + (28.dp.toPx() - 14.dp.toPx()) * ramp(part.value, 0f, 0.3f)) * (1f - ramp(part.value, 0.92f, 1f)) / k)
        }.background(notePage(color))) {
            Box(Modifier.graphicsLayer { alpha = if (stage.from == null) 1f else ramp(part.value, 0.05f, 0.35f) }) {
                NoteEditor(id, kind = stage.kind, label = stage.label, still = still, onPull = { stage.pull(it) }) { stage.close(scope) }
            }
        }
        val from = stage.from; val face = stage.face
        if (showFace && from != null && face != null) with(androidx.compose.ui.platform.LocalDensity.current) {
            NoteFace(face, false, Modifier.size(from.width.toDp(), from.height.toDp()).graphicsLayer {
                val root = stage.root?.size ?: return@graphicsLayer
                val c = box(root.width.toFloat(), root.height.toFloat()); val k = c.width / from.width
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = k; scaleY = k; translationX = c.left; translationY = c.top; alpha = 1f - ramp(part.value, 0.02f, 0.3f)
            })
        }
    }
}

/** The page cut to the height of the card it came from, with round corners. */
private class PageShape(private val height: Float, private val round: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) =
        androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, height.coerceAtMost(size.height), androidx.compose.ui.geometry.CornerRadius(round)))
}

/** The colour behind an open note. */
@Composable
private fun notePage(color: String) = if (color.isEmpty()) MaterialTheme.colorScheme.background else noteBg(color).compositeOver(MaterialTheme.colorScheme.background)

@Composable
private fun LabelDialog(existing: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    PorchDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a label") },
        text = {
            Column {
                OutlinedTextField(text, { text = it.take(30) }, singleLine = true, placeholder = { Text("Like Work or Recipes") }, modifier = Modifier.fillMaxWidth())
                if (existing.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    existing.forEach { l -> FilterChip(false, { onPick(l) }, { Text(l) }) }
                }
            }
        },
        confirmButton = { DialogConfirm(enabled = text.isNotBlank(), onClick = { onPick(text.trim()) }) { Text("Add") } },
        dismissButton = { DialogCancel(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Rename a label everywhere, or take it off every note (the notes stay). */
internal fun relabel(notes: List<MiniNote>, old: String, new: String?): List<MiniNote> =
    notes.filter { old in it.labels }.map { n -> n.copy(labels = n.labels.mapNotNull { if (it == old) new else it }.distinct()) }

@Composable
private fun LabelsSheet(labels: List<String>, all: List<MiniNote>, onDismiss: () -> Unit) {
    com.porch.app.ui.components.PorchSheet("Edit labels", "Deleting a label keeps its notes.", onDismiss = onDismiss) { _ ->
        labels.forEach { l ->
            androidx.compose.runtime.key(l) {
                var text by remember { mutableStateOf(l) }
                Row(Modifier.padding(horizontal = Space.lg, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(text, { text = it.take(30) }, Modifier.weight(1f), singleLine = true, leadingIcon = { Icon(PorchIcons.Tag, null, Modifier.size(18.dp)) })
                    val to = text.trim()
                    if (to != l && to.isNotEmpty()) IconButton(onClick = { MiniApps.notes.putAll(relabel(all, l, to)) }) { Icon(PorchIcons.Check, "Save the new name") }
                    else IconButton(onClick = {
                        val before = all.filter { l in it.labels }
                        MiniApps.notes.putAll(relabel(all, l, null)); AppState.toast("Label deleted", "Undo") { MiniApps.notes.putAll(before) }
                    }) { Icon(PorchIcons.Trash, "Delete label $l") }
                }
            }
        }
        if (labels.isEmpty()) Text("No labels left.", Modifier.padding(Space.xl), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Section(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp))

/** A note as a card. */
@Composable
private fun NoteFace(n: MiniNote, chosen: Boolean, modifier: Modifier) {
    val back by androidx.compose.animation.animateColorAsState(noteBg(n.color), label = "note")
    val edge by androidx.compose.animation.animateColorAsState(
        if (chosen) MaterialTheme.colorScheme.primary else if (n.color.isEmpty()) MaterialTheme.colorScheme.outlineVariant else Color.Transparent, label = "edge")
    Column(modifier.fillMaxWidth().clip(CardShape).background(back).border(BorderStroke(if (chosen) 2.5.dp else 1.dp, edge), CardShape).padding(14.dp)) {
        if (n.title.isNotBlank()) Text(n.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (n.title.isNotBlank() && (n.body.isNotBlank() || !n.checklist.isNullOrEmpty())) Spacer(Modifier.height(6.dp))
        val list = n.checklist
        if (list != null) {
            val done = list.count { it.d }
            if (done > 0) Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.LinearProgressIndicator({ done / list.size.toFloat() }, Modifier.weight(1f).height(4.dp).clip(CircleShape), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), gapSize = 0.dp, drawStopIndicator = {})
                Text("$done/${list.size}", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            remember(list) { list.sortedBy { it.d }.take(8) }.forEach { item ->
                Row(Modifier.padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (item.d) PorchIcons.SquareCheck else PorchIcons.Square, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(item.t, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (item.d) TextDecoration.LineThrough else null,
                        color = if (item.d) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                }
            }
            if (list.size > 8) Text("+ ${list.size - 8} more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (n.body.isNotBlank()) {
            Text(remember(n.body) { n.body.take(700) }, style = MaterialTheme.typography.bodyMedium, maxLines = 10, overflow = TextOverflow.Ellipsis)   // a long note isn't laid out whole for its card
        }
        n.reminderAt?.let { com.porch.app.data.parseInstant(it) }?.let { at ->
            val past = at.isBefore(java.time.Instant.now())
            Row(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.BellRing, "Reminder", Modifier.size(13.dp))
                Text(reminderText(at), Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelMedium, textDecoration = if (past) TextDecoration.LineThrough else null)
            }
        }
        if (n.labels.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            n.labels.take(3).forEach { l ->
                Text(l, style = MaterialTheme.typography.labelMedium, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(horizontal = 8.dp, vertical = 3.dp))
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
fun NoteEditor(id: String?, kind: String = "note", label: String? = null, still: Boolean = true, onPull: (suspend (Float) -> Unit)? = null, onBack: () -> Unit) {
    val me = AppState.me ?: return
    val noteId = rememberSaveable { id ?: MiniApps.newId() }
    val start = remember { MiniApps.notes.get(noteId) ?: MiniNote(noteId, me.id, checklist = if (kind == "list") listOf(CheckItem()) else null, labels = listOfNotNull(label)) }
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
    // Taken together with the note: a line that is just going away must still find its own number, not look in the
    // shorter list (removing the last line closed Porch, 1 Jan 2027).
    val note = saved; val ids = keys
    var colors by remember { mutableStateOf(false) }
    var addingLabel by remember { mutableStateOf(false) }
    var remindStep by remember { mutableStateOf(0) }           // 1: pick a day, 2: pick a time
    var remindDay by remember { mutableStateOf<java.time.LocalDate?>(null) }
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Compared with what's saved now, not with how it was opened: going back to the start with Undo is a change too.
    fun unsaved(): Boolean {
        val kept = MiniApps.notes.get(noteId) ?: return saved != start && !saved.isEmpty()
        val touched = saved != start || past.isNotEmpty() || future.isNotEmpty()
        return touched && saved.copy(updatedAt = null, createdAt = null) != kept.copy(updatedAt = null, createdAt = null)
    }
    fun keep(n: MiniNote) { val at = java.time.Instant.now().toString(); MiniApps.notes.put(n.copy(updatedAt = at, createdAt = n.createdAt ?: MiniApps.notes.get(noteId)?.createdAt ?: at)) }
    // Save a moment after typing stops; an empty new note is never saved.
    LaunchedEffect(note) {
        if (!unsaved()) return@LaunchedEffect
        delay(400)
        keep(note)
    }
    fun leave() {
        if (unsaved()) keep(saved)
        onBack()
    }
    if (onPull == null) androidx.activity.compose.BackHandler { leave() }
    else androidx.activity.compose.PredictiveBackHandler { swipe ->
        try { swipe.collect { onPull(it.progress) }; leave() } catch (stopped: kotlinx.coroutines.CancellationException) { scope.launch { onPull(0f) }; throw stopped }
    }
    // a new note is ready to type in as soon as it has opened
    val bodyFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // The words with the place of the cursor. The field is only as tall as its words: when it filled the page, the
    // keyboard pushed the title out of sight to make room for the empty part (26 Dec 2026).
    var bodyField by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(note.body, androidx.compose.ui.text.TextRange(note.body.length))) }
    val bodyNow = if (bodyField.text == note.body) bodyField else androidx.compose.ui.text.input.TextFieldValue(note.body, androidx.compose.ui.text.TextRange(note.body.length))
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(still) {
        if (still && start.isEmpty() && saved == start && !com.porch.app.data.ViewAs.on) { if (start.checklist != null) focusKey = keys.firstOrNull() else runCatching { bodyFocus.requestFocus() } }
    }

    Scaffold(
        containerColor = androidx.compose.animation.animateColorAsState(notePage(note.color), label = "page").value,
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
                                taskFrom(note, "")?.let {
                                    DropdownMenuItem({ Text("Make a task") }, {
                                        menu = false
                                        MiniApps.tasks.put(taskFrom(note, MiniApps.newId())!!)
                                        AppState.toast("Added to your tasks", "Open") { com.porch.app.ui.PendingLink.uri.value = android.net.Uri.parse("porch://apps/tasks") }
                                    }, leadingIcon = { Icon(PorchIcons.Done, null) })
                                }
                                if (!note.isEmpty()) DropdownMenuItem({ Text("Make a copy") }, {
                                    menu = false
                                    MiniApps.notes.put(note.copy(id = MiniApps.newId(), title = if (note.title.isBlank()) "" else (note.title.take(190) + " (copy)"), pinned = false, reminderAt = null, position = null, createdAt = java.time.Instant.now().toString(), updatedAt = null))
                                    AppState.toast("Copy made. It's in your notes.")
                                }, leadingIcon = { Icon(PorchIcons.Copy, null) })
                            }
                            if (MiniApps.notes.get(noteId) != null) DropdownMenuItem({ Text("Delete", color = MaterialTheme.colorScheme.error) }, {
                                menu = false
                                MiniApps.notes.put(trashed(note)); onBack()
                                if (!com.porch.app.data.ViewAs.on) AppState.toast("Moved to Trash", "Undo") { MiniApps.notes.put(note) }
                            }, leadingIcon = { Icon(PorchIcons.Trash, null, tint = MaterialTheme.colorScheme.error) })
                            androidx.compose.material3.HorizontalDivider()
                            val edited = com.porch.app.data.parseInstant(MiniApps.notes.get(noteId)?.updatedAt)
                            Text((if (edited != null) "Edited ${reminderText(edited)}\n" else "") + wordsIn(note).let { if (it == 1) "1 word" else "$it words" }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
            )
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(start = Space.lg, end = Space.lg, top = 6.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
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
        // tapping the empty page writes too, at the end
        val tapToWrite = if (note.checklist != null) Modifier else Modifier.pointerInput(Unit) {
            detectTapGestures {
                bodyField = androidx.compose.ui.text.input.TextFieldValue(saved.body, androidx.compose.ui.text.TextRange(saved.body.length))
                if (runCatching { bodyFocus.requestFocus() }.isSuccess) keyboard?.show()
            }
        }
        LazyColumn(Modifier.padding(pad).fillMaxSize().then(tapToWrite).padding(horizontal = Space.lg)) {
            item(key = "colors") { com.porch.app.ui.components.GrowIn(colors) { ColorRow(note.color) { edit(note.copy(color = it)) } } }
            item(key = "title") {
                BasicTextField(note.title, { edit(note.copy(title = it.take(200))) },
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = androidx.compose.ui.text.input.ImeAction.Next),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = { if (note.checklist == null) runCatching { bodyFocus.requestFocus() } else focusKey = keys.firstOrNull() }),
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
            val links = linksIn(note.body + "\n" + note.checklist.orEmpty().joinToString("\n") { it.t })
            if (links.isNotEmpty()) item(key = "links") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    links.forEach { l -> androidx.compose.material3.AssistChip({
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(if (l.startsWith("http", true)) l else "https://$l"))) }
                    }, { Text(l.removePrefix("https://").removePrefix("http://").removePrefix("www."), Modifier.widthIn(max = 220.dp), maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(PorchIcons.Link, "Open link", Modifier.size(16.dp)) }) }
                }
            }
            val list = note.checklist
            if (list == null) item(key = "body") {
                BasicTextField(bodyNow, { to -> bodyField = to.copy(text = to.text.take(20000)); if (bodyField.text != note.body) edit(note.copy(body = bodyField.text)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp).focusRequester(bodyFocus),
                    decorationBox = { inner -> if (note.body.isEmpty()) Text("Note", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() })
            } else {
                fun set(to: List<CheckItem>, k: List<Int> = ids) = edit(note.copy(checklist = to), k)
                fun addAfter(i: Int) {
                    if (list.size >= 200) return
                    val k = nextKey[0]++
                    set(list.toMutableList().apply { add(i + 1, CheckItem()) }, ids.toMutableList().apply { add(i + 1, k) }); focusKey = k
                }
                fun remove(i: Int) {
                    set(list.filterIndexed { j, _ -> j != i }, ids.filterIndexed { j, _ -> j != i }); focusKey = ids.getOrNull(if (i > 0) i - 1 else 1)
                }
                // unticked first, then ticked, like Keep
                val open = list.indices.filter { !list[it].d }
                val done = list.indices.filter { list[it].d }
                @Composable fun Line(i: Int, modifier: Modifier) = CheckLine(
                    list[i], modifier, focus = focusKey == ids[i], onFocused = { focusKey = null },
                    onTick = { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.Confirm); set(list.toMutableList().also { it[i] = list[i].copy(d = !list[i].d) }) },
                    onText = { v -> edit(note.copy(checklist = list.toMutableList().also { it[i] = list[i].copy(t = v.take(300)) })) },
                    onNext = { addAfter(i) }, onRemove = { remove(i) },
                    onMove = if (list[i].d) null else { by ->
                        val at = open.indexOf(i); val to = open.getOrNull(at + by)
                        if (to != null) {
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                            set(list.toMutableList().apply { add(to, removeAt(i)) }, ids.toMutableList().apply { add(to, removeAt(i)) })
                        }
                        to != null
                    },
                )
                items(open, key = { "i${ids[it]}" }) { i -> Line(i, Modifier.animateItem()) }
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
                    if (!foldDone) items(done, key = { "i${ids[it]}" }) { i -> Line(i, Modifier.animateItem()) }
                }
                item(key = "end") { Spacer(Modifier.height(160.dp)) }
            }
        }
    }

    if (addingLabel) LabelDialog(MiniApps.notes.rows.value.flatMap { it.labels }.distinct().filter { it !in note.labels }, { addingLabel = false }) { l ->
        edit(note.copy(labels = (note.labels + l).distinct().take(10))); addingLabel = false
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
