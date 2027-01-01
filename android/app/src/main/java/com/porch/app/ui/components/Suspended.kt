package com.porch.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.BanInfo
import com.porch.app.data.Errors
import com.porch.app.data.Limit
import com.porch.app.data.Limits
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** "Suspended" is for a while, "banned" is for good. */
internal fun BanInfo.title() = if (until != null) "Your account is suspended" else "Your account is banned"
internal fun BanInfo.whenOver() = until?.let { "Until ${dateText(it)}, ${clockText(it)}" }
private fun BanInfo.asLimit() = Limit(if (until != null) "suspension" else "ban", until = until, why = reason)

/** At the top of Home: one calm line for a ban, a suspension or a limit. Why, what still works and the appeal open with a tap. */
@Composable
fun SuspendedNotice() {
    val me = AppState.me ?: return
    val known by Limits.now.collectAsState()
    androidx.compose.runtime.LaunchedEffect(me.accountId) { AppState.recheckBan(soon = known?.first == me.accountId) }
    if (com.porch.app.data.ViewAs.on) return
    val all = known?.takeIf { it.first == me.accountId }?.second ?: listOfNotNull(me.ban?.asLimit())
    all.forEach { SuspendedLine(it) }
}

@Composable
internal fun SuspendedLine(l: Limit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClickLabel = "See why") { open = true }.padding(horizontal = Space.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Icon(PorchIcons.Alert, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f)) {
            Text(l.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(l.until?.let { "Until ${dateText(it)}, ${clockText(it)}" } ?: "Tap to see why", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (open) PorchSheet(l.title, onDismiss = { open = false }) { SuspendedDetails(l) }
}

@Composable
internal fun SuspendedDetails(l: Limit) = Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(Space.lg)) {
    @Composable fun part(name: String, words: String) = Column {
        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(words, style = MaterialTheme.typography.bodyLarge)
    }
    l.until?.let { part("Until", "${dateText(it)}, ${clockText(it)}. It ends by itself.") }
    part("Why", l.why.trim().ifBlank { "No reason was written down." })
    part("What still works", if (l.kind == "limit") "Everything else works as usual."
        else "You can look around, read your chats and change your settings. You can't post, comment, react or send messages.")
    AppealBox(l)
    Spacer(Modifier.height(Space.sm))
}

/** One appeal for each decision: write it, wait, and read the answer here. */
@Composable
private fun AppealBox(l: Limit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm),
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun head(s: String) = Text(s, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    val a = l.appeal
    if (a != null) {
        head(if (a.status == "open") "We are looking at it again" else "We looked again, and it stays")
        Text(if (a.status == "open") "The answer comes here and in your notifications." else a.answer, style = MaterialTheme.typography.bodyMedium)
        Text("You wrote: \"${a.body}\"", style = MaterialTheme.typography.bodySmall, color = quiet)
        return@Column
    }
    val scope = rememberCoroutineScope()
    var writing by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    if (!writing) {
        head("Think this is a mistake?")
        Text("Tell us, and someone from the team looks at it again. You can do this once.", style = MaterialTheme.typography.bodyMedium)
        DialogConfirm(onClick = { writing = true }, modifier = Modifier.fillMaxWidth()) { Text("Appeal") }
    } else {
        head("Why should we look again?")
        OutlinedTextField(words, { words = it.take(1000) }, placeholder = { Text("Say what happened, in your own words") }, minLines = 3, enabled = !busy, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        DialogConfirm(enabled = !busy && words.trim().length >= 10, modifier = Modifier.fillMaxWidth(), onClick = {
            busy = true; error = null
            scope.launch {
                attempt { Limits.appeal(l, words.trim()) }.onSuccess { AppState.toast("Sent. We answer in your notifications."); AppState.recheckBan() }.onFailure { error = Errors.message(it) }
                busy = false
            }
        }) { Text("Send appeal") }
    }
}
