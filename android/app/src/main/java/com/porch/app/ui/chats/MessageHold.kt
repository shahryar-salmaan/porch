package com.porch.app.ui.chats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.porch.app.data.Message
import com.porch.app.ui.components.PorchIcons

/** Where the row of reactions goes: just above the message, but always whole and clear of the bar at the bottom. */
internal fun reactionsTop(messageTop: Int, height: Int, screen: Int, bar: Int, gap: Int): Int =
    (messageTop - height - gap).coerceIn(gap, (screen - bar - height - gap).coerceAtLeast(gap))

/** The owner can take any message in their own chats away for everyone, and any message in the read-only view (migration 131). */
internal fun ownerMayRemove(m: Message, me: com.porch.app.data.Me): Boolean =
    m.id > 0 && m.deletedAt == null && (com.porch.app.data.ViewAs.on || (me.staffRole == "owner" && m.senderId != me.id))

/** Your own words, and nothing the database keeps as it was sent (the website asks the same: `canEdit`). */
internal fun mayEdit(m: Message, meId: String): Boolean =
    m.senderId == meId && m.id > 0 && m.deletedAt == null && m.body.isNotBlank() && !m.forwarded && m.poll == null && m.coins == null && m.call == null &&
        !com.porch.app.data.ViewAs.on

/** What was in the box, and whether the chat stood at its end, before an edit took the box. */
internal class UnsentWhileEditing {
    var words = androidx.compose.ui.text.input.TextFieldValue(""); private set
    var atEnd = false; private set
    fun take(now: androidx.compose.ui.text.input.TextFieldValue, end: Boolean) { words = now; atEnd = end }
}

/** An edit that changes nothing isn't saved: the message would say "Edited" for nothing. */
internal fun isRealEdit(m: Message, body: String): Boolean = body != m.body.trim()

/** The message you are changing stays in sight: when it is cut off or away, it comes to stand just above the box. */
internal suspend fun androidx.compose.foundation.lazy.LazyListState.keepInSight(index: Int) {
    val at = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    if (at == null || at.offset < layoutInfo.viewportStartOffset || at.offset + at.size > layoutInfo.viewportEndOffset) animateScrollToItem(index)
}

/**
 * Holding a message, like Messenger: the reactions pop up on the message itself and the usual
 * actions take the message box's place. The chat stays in view, and the keyboard stays up if it was.
 * [messageTop] is the message's top edge, in pixels from the top of this screen.
 */
@Composable
internal fun MessageHold(
    m: Message, mine: Boolean, myEmoji: String?, messageTop: Int,
    onDismiss: () -> Unit, onReact: (String) -> Unit, onAllEmojis: () -> Unit,
    onReply: () -> Unit, onCopy: () -> Unit, onForward: (() -> Unit)?, onDelete: () -> Unit, onMore: () -> Unit,
    /** No opening animation (the picture tests). */
    still: Boolean = false,
    /** The owner takes it away for everyone (migration 131). */
    onRemove: (() -> Unit)? = null,
    /** Your own words: changed from here with one tap. */
    onEdit: (() -> Unit)? = null,
) {
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    fun then(act: () -> Unit) { onDismiss(); act() }
    val shown = remember(m.id) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(m.id) { shown.animateTo(1f, tween(120)) }
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(Color.Black.copy(alpha = 0.14f))
                .pointerInput(m.id) { detectTapGestures { onDismiss() } }
                .semantics { contentDescription = "Close" })
            Reactions(m.id, myEmoji, mine, still, { key -> then { onReact(key) } }, { then(onAllEmojis) })
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()
                .graphicsLayer { translationY = (1f - shown.value) * size.height * 0.5f; alpha = shown.value }) {
                Column {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        BarAction(PorchIcons.Reply, "Reply", Modifier.weight(1f)) { then(onReply) }
                        if (onEdit != null) BarAction(PorchIcons.Edit, "Edit", Modifier.weight(1f)) { then(onEdit) }
                        if (m.body.isNotBlank()) BarAction(PorchIcons.Copy, "Copy", Modifier.weight(1f)) { then(onCopy) }
                        if (onForward != null && m.canBeForwarded()) BarAction(PorchIcons.Forward, "Forward", Modifier.weight(1f)) { then(onForward) }
                        // Only your own messages can be taken back (it asks first).
                        if (onRemove != null) BarAction(PorchIcons.Trash, "Remove", Modifier.weight(1f), danger = true) { then(onRemove) }
                        else if (mine) BarAction(PorchIcons.Trash, "Delete", Modifier.weight(1f), danger = true) { then(onDelete) }
                        BarAction(PorchIcons.More, "More", Modifier.weight(1f)) { then(onMore) }
                    }
                }
            }
        },
    ) { parts, limits ->
        val loose = limits.copy(minWidth = 0, minHeight = 0)
        val side = 12.dp.roundToPx()
        val scrim = parts[0].measure(limits)
        val bar = parts[2].measure(loose)
        val row = parts[1].measure(loose.copy(maxWidth = (limits.maxWidth - 2 * side).coerceAtLeast(0)))
        layout(limits.maxWidth, limits.maxHeight) {
            scrim.place(0, 0)
            bar.place(0, limits.maxHeight - bar.height)
            row.place(if (mine) limits.maxWidth - side - row.width else side,
                reactionsTop(messageTop, row.height, limits.maxHeight, bar.height, 6.dp.roundToPx()))
        }
    }
}

@Composable
private fun Reactions(id: Long, myEmoji: String?, mine: Boolean, still: Boolean, onReact: (String) -> Unit, onAll: () -> Unit) {
    // Your reactions, the one you used if it isn't among them, then + for every emoji.
    val set = com.porch.app.data.MyReactions.messageSet
    val row = if (myEmoji == null || set.any { it.first == myEmoji }) set else set + (myEmoji to com.porch.app.data.reactionEmoji(myEmoji))
    val grow = remember(id) { Animatable(if (still) 1f else 0.7f) }
    LaunchedEffect(id) { grow.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)) }
    Surface(
        shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp,
        modifier = Modifier.graphicsLayer {
            scaleX = grow.value; scaleY = grow.value; transformOrigin = TransformOrigin(if (mine) 1f else 0f, 1f)
        },
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints {
            val cell = minOf(46.dp, (maxWidth - 12.dp) / (row.size + 1))
            Row(Modifier.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                row.forEachIndexed { i, (key, emoji) ->
                    val pop = remember(id) { Animatable(if (still) 1f else 0.3f) }
                    LaunchedEffect(id) {
                        kotlinx.coroutines.delay(18L * i)
                        pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium))
                    }
                    Box(
                        Modifier.size(cell).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.clip(CircleShape)
                            .background(if (myEmoji == key) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                            .clickable(role = Role.Button) { onReact(key) }
                            .semantics { contentDescription = com.porch.app.data.reactionName(key); selected = myEmoji == key },
                        contentAlignment = Alignment.Center,
                    ) { com.porch.app.ui.components.Emoji(emoji, cell * 0.7f) }
                }
                Box(
                    Modifier.size(cell).padding(cell * 0.1f).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(role = Role.Button, onClick = onAll),
                    contentAlignment = Alignment.Center,
                ) { Icon(PorchIcons.Plus, "More emojis", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun BarAction(icon: ImageVector, label: String, modifier: Modifier, danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = ink)
        Text(label, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
    }
}
