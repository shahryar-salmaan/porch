package com.porch.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import com.porch.app.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.theme.Space

/**
 * The building blocks of every settings page: a small heading, a rounded card with rows (thin lines
 * between them appear by themselves), and a short explanation under the card.
 */
@Composable
internal fun SettingsCard(title: String? = null, footer: String? = null, lineStart: androidx.compose.ui.unit.Dp = ROW_TEXT_START, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(top = if (title == null) Space.md else Space.lg)) {
        if (title != null) Text(
            title, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Space.md, bottom = Space.sm).semantics { heading() },
        )
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            LinedColumn(lineStart, content)
        }
        if (footer != null) Text(
            footer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Space.md, end = Space.md, top = Space.sm),
        )
    }
}

/** Rows under each other with a hairline between them. Rows that show nothing get no line. */
@Composable
private fun LinedColumn(lineStart: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    var lines by remember { mutableStateOf(emptyList<Int>()) }
    val color = MaterialTheme.colorScheme.outlineVariant
    Layout(content, Modifier.fillMaxWidth().drawBehind {
        val w = 0.5.dp.toPx().coerceAtLeast(1f)
        lines.forEach { y -> drawLine(color, Offset(lineStart.toPx(), y.toFloat()), Offset(size.width, y.toFloat()), w) }
    }) { items, limits ->
        val placed = items.map { it.measure(limits.copy(minHeight = 0)) }
        var y = 0
        val tops = placed.map { p -> y.also { y += p.height } }
        val at = tops.filterIndexed { i, top -> top > 0 && placed[i].height > 0 }
        if (at != lines) lines = at
        layout(limits.maxWidth, y) { placed.forEachIndexed { i, p -> p.place(0, tops[i]) } }
    }
}

private val ROW_TEXT_START = 54.dp

/** A row: a line icon, a title with an optional line under it, then a value, an arrow or your own thing. */
@Composable
internal fun ItemRow(
    title: String,
    text: String? = null,
    icon: ImageVector? = null,
    value: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true,
    arrow: Boolean = true,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().then(modifier)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f).heightIn(min = 56.dp).padding(start = Space.lg, end = Space.md, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(Space.md)) }
        else if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint = if (danger) ink else soft); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = ink)
            if (!text.isNullOrBlank()) Text(text, style = MaterialTheme.typography.bodySmall, color = soft)
        }
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Space.sm).widthIn(max = 150.dp))
        when {
            trailing != null -> { Spacer(Modifier.width(Space.sm)); trailing() }
            onClick != null && arrow && !danger -> Icon(PorchIcons.Right, null, Modifier.padding(start = 4.dp).size(20.dp), tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** A row with a switch. The whole row can be tapped. */
@Composable
internal fun ToggleRow(title: String, checked: Boolean, text: String? = null, icon: ImageVector? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ItemRow(title, text, icon, enabled = enabled, trailing = { Switch(checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange))
}

/** One thing you can pick: how it's saved, its name, and a few words about it. */
internal data class Pick(val key: String, val label: String, val text: String? = null, val icon: ImageVector? = null)

/** A row that shows the current choice; tapping it opens the choices from the bottom. */
@Composable
internal fun PickRow(title: String, icon: ImageVector, options: List<Pick>, value: String, note: String? = null, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ItemRow(title, icon = icon, value = options.firstOrNull { it.key == value }?.label.orEmpty(), onClick = { open = true })
    if (open) com.porch.app.ui.components.PorchSheet(title, note, onDismiss = { open = false }) { close ->
        PickList(options, value) { close {}; if (it != value) onChange(it) }
    }
}

@Composable
internal fun PickList(options: List<Pick>, value: String, onPick: (String) -> Unit) {
    Column {
        options.forEach { o ->
            val on = o.key == value
            Row(
                Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = { onPick(o.key) }).heightIn(min = 56.dp)
                    .padding(horizontal = Space.xl, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (o.icon != null) { Icon(o.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(16.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(o.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal))
                    if (o.text != null) Text(o.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(Modifier.size(24.dp)) { if (on) Icon(PorchIcons.Check, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

/** A page that slides up from the bottom, with a title and an optional explanation. */
@Composable
internal fun SettingsSheet(title: String, note: String? = null, onDismiss: () -> Unit, content: @Composable () -> Unit) =
    com.porch.app.ui.components.PorchSheet(title, note, onDismiss = onDismiss) { content() }

/** Text boxes and buttons inside a card, with room around them. */
@Composable
internal fun CardForm(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) { content() }
}

/** A list that is on its way: grey lines the size of its rows, instead of the word "Loading". */
@Composable
internal fun ListLoading(rows: Int = 6) = Column(Modifier.padding(top = Space.sm).semantics { contentDescription = "Loading" }) { repeat(rows) { com.porch.app.ui.components.PersonSkeleton() } }

/** A calm, filled button on a card. */
@Composable
internal fun CardButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) = Text(
    text, modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .alpha(if (enabled) 1f else 0.45f).padding(horizontal = Space.lg, vertical = 12.dp),
    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
