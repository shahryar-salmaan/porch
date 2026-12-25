package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.EmojiData
import com.porch.app.data.MyReactions
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * Every emoji, like Messenger's "+" in the reaction bar: search, your reactions (with a
 * link to change them), the ones you used lately, then all of them by group.
 * [selected] is the emoji you reacted with already (tapping it again takes it off).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmojiPickerSheet(
    selected: String?,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
    onCustomize: (() -> Unit)? = null,
    inlineAboveKeyboard: Boolean = false,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        if (inlineAboveKeyboard) {
            onDismiss()
            then()
        } else {
            scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); then() }
        }
    }
    fun pick(e: String) { MyReactions.used(e); close { onPick(e) } }

    var query by remember { mutableStateOf("") }
    val results by remember { derivedStateOf { EmojiData.search(query) } }
    val grid = rememberLazyGridState()
    val mine = MyReactions.emojis
    val recent = MyReactions.recent.filter { it !in mine }.take(16)

    // Where each group's heading is in the grid, to jump there from the tabs.
    val headerAt = remember(mine, recent) {
        var i = 1 + mine.size + (if (recent.isNotEmpty()) 1 + recent.size else 0)
        EmojiData.groups.map { g -> i.also { i += 1 + g.emojis.size } }
    }
    val current by remember(headerAt) {
        derivedStateOf { headerAt.indexOfLast { it <= grid.firstVisibleItemIndex }.coerceAtLeast(0) }
    }

    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxHeight(0.88f)) {
            // Search
            Row(
                Modifier.padding(horizontal = Space.lg).fillMaxWidth().clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = Space.md, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(PorchIcons.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.sm))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search emoji", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) Icon(PorchIcons.Close, "Clear", Modifier.size(20.dp).clip(CircleShape).clickable { query = "" },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Jump to a group (hidden while searching)
            if (query.isBlank()) LazyRow(Modifier.padding(top = Space.sm), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Space.md)) {
                itemsIndexed(EmojiData.groups) { i, g ->
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (i == current) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                            .clickable { scope.launch { grid.scrollToItem(headerAt[i]) } }
                            .semantics { contentDescription = g.label },
                        contentAlignment = Alignment.Center,
                    ) { Text(g.emojis.first().first, fontSize = 20.sp) }
                }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(46.dp), state = grid, modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Space.md, end = Space.md, bottom = Space.xl),
            ) {
                if (query.isNotBlank()) {
                    if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("No emoji found", color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(Space.xl), style = MaterialTheme.typography.bodyMedium)
                    }
                    emojis(results, selected, ::pick)
                } else {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Heading("Your reactions", Modifier.weight(1f))
                            if (onCustomize != null) TextButton(onClick = { close(onCustomize) }) { Text("Customize") }
                        }
                    }
                    emojis(mine, selected, ::pick)
                    if (recent.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) { Heading("Recently used") }
                        emojis(recent, selected, ::pick)
                    }
                    EmojiData.groups.forEach { g ->
                        item(span = { GridItemSpan(maxLineSpan) }, key = "h-${g.key}") { Heading(g.label) }
                        emojis(g.emojis.map { it.first }, selected, ::pick)
                    }
                }
            }
        }
    }
    if (inlineAboveKeyboard) KeyboardSafeChatPanel(onDismiss, content)
    else ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        content()
    }
}

/** Every emoji, to write with: the ones you used lately, then all of them by group. [query]: only the ones with these words. */
@Composable
internal fun EmojiBoard(query: String, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    // As it was when it opened, so nothing moves under your finger while you pick.
    val recent = remember { (MyReactions.recent + MyReactions.emojis).distinct().take(24) }
    val results = remember(query) { EmojiData.search(query) }
    val headerAt = remember(recent) { var i = 1 + recent.size; EmojiData.groups.map { g -> i.also { i += 1 + g.emojis.size } } }
    val current by remember(headerAt) { derivedStateOf { headerAt.indexOfLast { it <= grid.firstVisibleItemIndex } } }
    fun pick(e: String) { MyReactions.used(e); onPick(e) }
    Column(modifier) {
        if (query.isBlank()) Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm)) {
            @Composable fun tab(on: Boolean, label: String, to: Int, content: @Composable () -> Unit) = Box(
                Modifier.weight(1f).height(40.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                    .clickable { scope.launch { grid.scrollToItem(to) } }.semantics { contentDescription = label }, contentAlignment = Alignment.Center) { content() }
            tab(current < 0, "Recently used", 0) { Icon(PorchIcons.Clock, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            EmojiData.groups.forEachIndexed { i, g -> tab(i == current, g.label, headerAt[i]) { Emoji(g.emojis.first().first, 22.dp) } }
        }
        LazyVerticalGrid(GridCells.Adaptive(44.dp), state = grid, modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = Space.md, end = Space.md, bottom = Space.md)) {
            if (query.isNotBlank()) {
                if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("No emoji found", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Space.lg), style = MaterialTheme.typography.bodyMedium)
                }
                emojis(results, null, ::pick)
            } else {
                item(span = { GridItemSpan(maxLineSpan) }) { Heading("Recently used") }
                emojis(recent, null, ::pick)
                EmojiData.groups.forEach { g ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h-${g.key}") { Heading(g.label) }
                    emojis(g.emojis.map { it.first }, null, ::pick)
                }
            }
        }
    }
}

/** Same-window overlay: a dialog window would take focus from the active input method. */
@Composable
internal fun KeyboardSafeChatPanel(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.32f))
            .clickable(onClickLabel = "Dismiss", onClick = onDismiss))
        androidx.compose.material3.Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            tonalElevation = 4.dp,
        ) { content() }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = Space.xs, top = Space.md, bottom = Space.xs).height(24.dp))
}

private fun LazyGridScope.emojis(list: List<String>, selected: String?, onPick: (String) -> Unit) {
    items(list) { e ->
        Box(
            Modifier.aspectRatio(1f).padding(2.dp).clip(CircleShape)
                .background(if (e == selected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                .clickable { onPick(e) },
            contentAlignment = Alignment.Center,
        ) { Emoji(e, 34.dp) }
    }
}
