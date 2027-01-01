package com.porch.app.ui.chats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Message
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

// Several messages at once: "Select" in a message's menu, then tap the others; copy, forward or unsend them together.
// The rules are the same on the website (src/lib/pickMessages.js, same examples in both tests).

/** More than this at once and the server would think a script is sending. */
internal const val MOST_PICKED = 30

/** Only what is really there and stays: not one on its way, a line about the group, or one that was unsent. */
internal fun canBePicked(m: Message): Boolean = m.id > 0 && m.deletedAt == null && m.kind != "system" && !m.isExpired()

/** The words of the picked messages, oldest first. With more than one writer each line says whose it is. */
internal fun pickedWords(picked: List<Message>, name: (String?) -> String): String {
    val withWords = picked.filter { it.body.isNotBlank() }
    val names = withWords.map { it.senderId }.distinct().size > 1
    return withWords.joinToString("\n") { if (names) "${name(it.senderId)}: ${it.body}" else it.body }
}

/** Which messages are picked. Off until somebody chooses "Select". */
@Stable
internal class MessagePicker {
    var ids by mutableStateOf(emptySet<Long>()); private set
    var on by mutableStateOf(false); private set
    fun start(id: Long) { ids = setOf(id); on = true }
    fun stop() { on = false; ids = emptySet() }
    /** False when no more fit. Taking the last one off ends it. */
    fun tap(id: Long): Boolean {
        if (id in ids) { ids = ids - id; if (ids.isEmpty()) on = false; return true }
        if (ids.size >= MOST_PICKED) return false
        ids = ids + id
        return true
    }
}

/**
 * Lies over a message while picking: a tap picks it instead of opening its photo or link, and the list still scrolls.
 * The tick stands on the message's free side, so nothing moves.
 */
@Composable
internal fun BoxScope.PickOver(pick: MessagePicker, m: Message, mine: Boolean) {
    if (!pick.on) return
    if (!canBePicked(m)) { Box(Modifier.matchParentSize().clickable(remember0(), null) {}); return }
    val yes = m.id in pick.ids
    val main = MaterialTheme.colorScheme.primary
    Box(
        Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)).background(if (yes) main.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(role = Role.Checkbox) { if (!pick.tap(m.id)) AppState.toast("$MOST_PICKED messages at a time") }
            .semantics { contentDescription = "Select message"; stateDescription = if (yes) "Selected" else "Not selected" },
    ) {
        Box(
            Modifier.align(if (mine) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = Space.sm).size(24.dp).clip(CircleShape)
                .background(if (yes) main else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                .border(1.5.dp, if (yes) main else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (yes) Icon(PorchIcons.Check, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    }
}

@Composable
private fun remember0() = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

/** Stands in the message box's place while picking. What can't be done with these messages is pale, and says why. */
@Composable
internal fun PickBar(
    pick: MessagePicker, messages: List<Message>, meId: String, color: Color,
    onCopy: (List<Message>) -> Unit, onForward: (List<Message>) -> Unit, onUnsend: (List<Message>) -> Unit,
) {
    BackHandler { pick.stop() }
    val picked = messages.filter { it.id in pick.ids && canBePicked(it) }
    fun use(ok: Boolean, why: String, act: (List<Message>) -> Unit) { if (picked.isEmpty()) pick.stop() else if (ok) act(picked) else AppState.toast(why) }
    val words = picked.any { it.body.isNotBlank() }
    val forward = picked.isNotEmpty() && picked.all { it.canBeForwarded() }
    val own = picked.isNotEmpty() && picked.all { it.senderId == meId }
    Column(Modifier.fillMaxWidth().background(color)) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { pick.stop() }) { Icon(PorchIcons.Close, "Stop selecting") }
            Text("${picked.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            PickAction(PorchIcons.Copy, "Copy", words) { use(words, "There are no words to copy.") { pick.stop(); onCopy(it) } }
            PickAction(PorchIcons.Forward, "Forward", forward) { use(forward, "Some of these can't be forwarded.") { onForward(it) } }
            PickAction(PorchIcons.Trash, "Unsend", own, danger = true) { use(own, "You can only unsend your own messages.") { onUnsend(it) } }
        }
    }
}

@Composable
private fun PickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, can: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val ink = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp).alpha(if (can) 1f else 0.35f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = ink)
        Text(label, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
    }
}

/** Asks first, then takes them all back with one request. [onGone] gets them as they are now. */
@Composable
internal fun UnsendPicked(picked: List<Message>, onDismiss: () -> Unit, onGone: (List<Message>) -> Unit) {
    val many = picked.size > 1
    com.porch.app.ui.components.ConfirmDialog(
        if (many) "Unsend ${picked.size} messages?" else "Unsend message?",
        "This will remove ${if (many) "them" else "the message"} from the conversation for everyone.", "Unsend", danger = true,
        onConfirm = {
            AppState.finish {
                com.porch.app.data.attempt {
                    com.porch.app.data.Repo.deleteMessages(picked.map { it.id })
                    picked.mapNotNull { it.video?.name }.takeIf { it.isNotEmpty() }?.let { com.porch.app.data.FileHost.videosEnded(it) }
                }.onSuccess { val now = java.time.Instant.now().toString(); onGone(picked.map { it.copy(deletedAt = now) }) }
                    .onFailure { AppState.toast(com.porch.app.data.Errors.message(it)) }
            }
        },
        onDismiss = onDismiss,
    )
}
