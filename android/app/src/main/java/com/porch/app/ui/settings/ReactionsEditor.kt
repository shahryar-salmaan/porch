package com.porch.app.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.MyReactions
import com.porch.app.ui.components.Emoji
import com.porch.app.ui.components.EmojiBoard
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// "Your reactions", like Messenger: your set stays at the top, every emoji is under it. Tap a place, then the emoji for
// it; hold one and drag to move it. It saves by itself. (Before, the set scrolled out of sight, small crosses sat on the
// emojis, only the first place could be chosen and Save was far down: 26 Dec 2026.)

/**
 * What picking [emoji] does with place [at] chosen (null: none): the new set and the place chosen after it.
 * Null when there is no room and no place was chosen.
 */
internal fun putReaction(list: List<String>, at: Int?, emoji: String, max: Int = MyReactions.MAX): Pair<List<String>, Int?>? {
    val there = list.indexOf(emoji)
    if (at != null && at in list.indices) return list.toMutableList().apply {
        if (there >= 0) this[there] = list[at]   // it is in your set already: the two change places
        this[at] = emoji
    } to at
    if (there >= 0) return list to there
    if (list.size >= max) return null
    return (list + emoji) to if (at != null && list.size + 1 < max) list.size + 1 else null
}

internal fun moveReaction(list: List<String>, from: Int, to: Int) = list.toMutableList().apply { add(to, removeAt(from)) }.toList()

private val saving = Mutex()   // one after the other, so the last change is the one that stays

@Composable
internal fun ReactionsEditor(modifier: Modifier) {
    val me = AppState.me ?: return
    var changed by remember(me.id) { mutableStateOf<List<String>?>(null) }
    var waiting by remember(me.id) { mutableStateOf<List<String>?>(null) }
    fun store(list: List<String>?) {
        waiting = null
        AppState.finish {
            saving.withLock {
                runCatching { MyReactions.save(me.id, list) }.onFailure { changed = null; AppState.toast(Errors.message(it)) }
            }
        }
    }
    LaunchedEffect(waiting) { waiting?.let { delay(700); store(it) } }
    DisposableEffect(me.id) { onDispose { waiting?.let(::store) } }   // leaving straight after a change
    ReactionsEditorBody(
        changed ?: MyReactions.messageSet.map { it.second }, usual = changed == null && MyReactions.usual,
        onChange = { changed = it; waiting = it }, onUsual = { changed = null; store(null); AppState.toast("The usual reactions are back") }, modifier,
    )
}

@Composable
internal fun ReactionsEditorBody(shown: List<String>, usual: Boolean, onChange: (List<String>) -> Unit, onUsual: () -> Unit, modifier: Modifier = Modifier) {
    var at by remember { mutableStateOf<Int?>(null) }
    var query by remember { mutableStateOf("") }
    Column(modifier) {
        Column(
            Modifier.padding(horizontal = Space.lg, vertical = Space.sm).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = Space.sm, vertical = Space.md),
        ) {
            Places(shown, at, onPick = { at = if (at == it) null else it }, onMove = { from, to -> at = null; onChange(moveReaction(shown, from, to)) })
            val chosen = at?.takeIf { it in shown.indices }
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (at != null) "Now pick an emoji below" else "Tap to change, hold to move",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                    color = if (at != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (chosen != null && chosen > 0) TextButton(onClick = { onChange(moveReaction(shown, chosen, 0)); at = 0 }) { Text("Make first", maxLines = 1) }
                if (chosen != null && shown.size > 1) TextButton(onClick = { onChange(shown - shown[chosen]); at = null }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error, maxLines = 1)
                }
                if (at == null && !usual) TextButton(onClick = onUsual) { Text("Usual ones", maxLines = 1) }
            }
        }
        Text("The first one is for double-tapping a message. Posts and comments always start with a heart.", Modifier.padding(horizontal = Space.xl),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            Modifier.padding(horizontal = Space.lg, vertical = Space.sm).fillMaxWidth().clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = Space.md, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PorchIcons.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(Space.sm))
            BasicTextField(query, { query = it.take(40) }, Modifier.weight(1f).semantics { contentDescription = "Search emoji" }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner -> if (query.isEmpty()) Text("Search emoji", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge); inner() })
            if (query.isNotEmpty()) Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp).clip(CircleShape).clickable { query = "" }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        EmojiBoard(query, { e ->
            val next = putReaction(shown, at, e)
            if (next == null) AppState.toast("Your set is full. Tap the one you want to change first.")
            else { at = next.second; if (next.first != shown) onChange(next.first) }
        }, Modifier.weight(1f))
    }
}

/** Your set in one row, with a + where there is room. */
@Composable
private fun Places(shown: List<String>, at: Int?, onPick: (Int) -> Unit, onMove: (Int, Int) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val haptics = LocalHapticFeedback.current
    val cell = maxWidth / MyReactions.MAX
    val cellPx = with(LocalDensity.current) { cell.toPx() }
    var order by remember(shown) { mutableStateOf(shown) }   // while dragging
    var held by remember(shown) { mutableStateOf<String?>(null) }
    var finger by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth().height(cell + 16.dp).pointerInput(shown, cellPx) {
        detectDragGesturesAfterLongPress(
            onDragStart = { p ->
                order.getOrNull((p.x / cellPx).toInt())?.let { held = it; finger = p.x; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
            },
            onDrag = { change, by ->
                val e = held ?: return@detectDragGesturesAfterLongPress
                change.consume(); finger = (finger + by.x).coerceIn(0f, cellPx * order.size)
                val from = order.indexOf(e); val to = (finger / cellPx).toInt().coerceIn(order.indices)
                if (from != to) order = moveReaction(order, from, to)
            },
            onDragEnd = {
                val e = held; held = null
                if (e != null && order != shown) onMove(shown.indexOf(e), order.indexOf(e))
            },
            onDragCancel = { held = null; order = shown },
        )
    }) {
        order.forEachIndexed { i, e ->
            key(e) {
                val x by animateFloatAsState(i * cellPx, label = "place")
                val lifted = held == e
                Column(
                    Modifier.zIndex(if (lifted) 1f else 0f).width(cell).graphicsLayer {
                        translationX = if (lifted) finger - cellPx / 2 else x
                        val big = if (lifted) 1.2f else 1f; scaleX = big; scaleY = big
                    }, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(cell).padding(3.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (at == i || lifted) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                            .then(if (at == i) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp)) else Modifier)
                            .clickable(role = Role.Button, onClickLabel = "Change it") { if (held == null) onPick(i) }
                            .semantics { contentDescription = "Reaction ${i + 1}: $e"; selected = at == i },
                        contentAlignment = Alignment.Center,
                    ) { Emoji(e, cell * 0.66f) }
                    if (i == 0) Text("First", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        if (order.size < MyReactions.MAX) Box(
            Modifier.graphicsLayer { translationX = order.size * cellPx }.size(cell).padding(5.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .then(if (at == order.size) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                .clickable(role = Role.Button) { onPick(order.size) },
            contentAlignment = Alignment.Center,
        ) { Icon(PorchIcons.Plus, "Add a reaction", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
