package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/*
 * Every question and list that opens over a screen looks one of two ways:
 *  - PorchDialog: a question, or something short to type. Its buttons are DialogConfirm and DialogCancel.
 *  - PorchSheet: a list to choose from or read. It slides up from the bottom, near your thumb.
 */

/** The dialog's own colour: white in light mode, a lighter grey than the page in dark mode. */
@Composable
private fun dialogColor(): Color = MaterialTheme.colorScheme.run { if (surface.luminance() > 0.5f) surfaceContainerLowest else surfaceContainerHigh }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PorchDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable () -> Unit = {},
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    /** A third, quieter choice under the two buttons ("Clear", "Delete"). */
    extraButton: @Composable () -> Unit = {},
) {
    BasicAlertDialog(onDismissRequest, modifier.widthIn(max = 400.dp)) {
        DialogCard(confirmButton, dismissButton, icon, title, text, extraButton)
    }
}

@Composable
internal fun DialogCard(
    confirmButton: @Composable () -> Unit, dismissButton: @Composable () -> Unit = {}, icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null, extraButton: @Composable () -> Unit = {},
) {
    Surface(shape = RoundedCornerShape(28.dp), color = dialogColor(), contentColor = MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp)) {
            if (icon != null) Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = Space.md)) { icon() }
            if (title != null) ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) {
                Box(Modifier.padding(horizontal = 2.dp).semantics { heading() }) { title() }
            }
            if (text != null) CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                ProvideTextStyle(MaterialTheme.typography.bodyLarge) {
                    // long text gives way to the buttons, so they never leave the screen
                    Box(Modifier.weight(1f, fill = false).padding(horizontal = 2.dp).padding(top = if (title != null) Space.sm else 0.dp)) { text() }
                }
            }
            Spacer(Modifier.size(20.dp))
            ButtonsSideBySide { dismissButton(); confirmButton() }
            Box(Modifier.fillMaxWidth()) { extraButton() }
        }
    }
}

/** Buttons of the same width next to each other; under each other (the main one first) when their words don't fit. */
@Composable
private fun ButtonsSideBySide(content: @Composable () -> Unit) {
    Layout(content, Modifier.fillMaxWidth()) { items, limits ->
        val gap = 10.dp.roundToPx()
        val w = limits.maxWidth
        if (items.isEmpty()) return@Layout layout(w, 0) {}
        val each = (w - gap * (items.size - 1)) / items.size
        if (items.all { it.maxIntrinsicWidth(limits.maxHeight) <= each }) {
            val p = items.map { it.measure(limits.copy(minWidth = each, maxWidth = each, minHeight = 0)) }
            val h = p.maxOf { it.height }
            layout(w, h) { p.forEachIndexed { i, b -> b.placeRelative(i * (each + gap), (h - b.height) / 2) } }
        } else {
            val p = items.reversed().map { it.measure(limits.copy(minWidth = w, maxWidth = w, minHeight = 0)) }
            layout(w, p.sumOf { it.height } + gap * (p.size - 1)) { var y = 0; p.forEach { it.placeRelative(0, y); y += it.height + gap } }
        }
    }
}

private val ButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)

/** The button that does it. Red when it takes something away. */
@Composable
fun DialogConfirm(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, content: @Composable RowScope.() -> Unit) = Button(
    onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = ButtonPadding,
    colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
    content = content,
)

/** Cancel, Close, Not now. */
@Composable
fun DialogCancel(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = Button(
    onClick, modifier.heightIn(min = 48.dp), enabled, contentPadding = ButtonPadding,
    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), contentColor = MaterialTheme.colorScheme.onSurface),
    content = content,
)

/**
 * A list that slides up from the bottom. [content] gets `close`: it slides the sheet away first and
 * then does what you give it, so nothing disappears with a jump. [scroll] is off for a sheet that
 * holds its own long list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PorchSheet(
    title: String, note: String? = null, scroll: Boolean = true, onDismiss: () -> Unit,
    content: @Composable ColumnScope.(close: (after: () -> Unit) -> Unit) -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: (() -> Unit) -> Unit = { after -> scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); after() } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow, sheetState = state) {
        SheetBody(title, note, scroll) { content(close) }
    }
}

@Composable
internal fun SheetBody(title: String, note: String?, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).navigationBarsPadding().padding(bottom = Space.lg)) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = Space.xl).semantics { heading() })
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.xl).padding(top = 4.dp))
        Spacer(Modifier.size(Space.sm))
        content()
    }
}

/** Chosen: a filled circle with a tick. Not chosen: an empty ring. */
@Composable
fun PickMark(on: Boolean) {
    if (on) Box(Modifier.size(24.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
        Icon(PorchIcons.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
    } else Box(Modifier.size(24.dp).border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape))
}

/** A person in a sheet: picture, name with the verified mark, @username. */
@Composable
fun PersonRow(avatar: String?, name: String, username: String, verified: String?, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, id: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().then(modifier).clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(avatar, name, 44.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            NameLine(name, verified, style = MaterialTheme.typography.bodyLarge, of = id)
            Text("@$username", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(Space.sm)); trailing() }
    }
}

/** The search box at the top of a sheet. */
@Composable
fun SheetSearch(value: String, onChange: (String) -> Unit, hint: String) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(bottom = Space.sm), placeholder = { Text(hint) },
    leadingIcon = { Icon(PorchIcons.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp),
)

@Composable
fun SheetHeading(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))

/** A line of grey text in a sheet, when there is nothing to list. */
@Composable
fun SheetNote(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.md))
