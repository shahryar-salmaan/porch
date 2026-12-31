package com.porch.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Limits
import com.porch.app.data.Restriction
import com.porch.app.data.StaffAppeal
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** Staff → Appeals: people who ask to look again at a limit, a suspension or a ban. The database decides who may answer which. */
@Composable
internal fun AppealsTab(onOpenProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var part by rememberSaveable { mutableStateOf(0) }
    var rows by com.porch.app.ui.components.rememberLast<List<StaffAppeal>?>("staff-appeals/$part", null)
    var error by remember(part) { mutableStateOf<String?>(null) }
    var end by remember(part) { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(part, reload) {
        attempt { Limits.forStaff(part == 1) }.onSuccess { rows = it; end = it.size < 40; error = null; if (reload > 0) com.porch.app.data.StaffWaiting.refresh() }.onFailure { error = Errors.message(it) }
    }
    PillTabs(listOf("Open", "Done"), part, { part = it })
    val list = rows
    if (list == null) { if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ } }
    else if (list.isEmpty()) Note(if (part == 0) "Nothing is waiting." else "Nothing here yet.")
    else list.forEach { a ->
        AppealCard(a, busy, onOpenProfile) { accept, words ->
            busy = true
            scope.launch {
                attempt { Limits.answer(a.id, accept, words) }.onSuccess { AppState.toast(if (accept) "Lifted" else "Kept"); reload++ }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
    if (list != null && !end) TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
        scope.launch { attempt { Limits.forStaff(part == 1, list.last().id) }.onSuccess { rows = list + it; end = it.size < 40 }.onFailure { AppState.toast(Errors.message(it)) } }
    }) { Text("Show older") }
}

@Composable
internal fun AppealCard(a: StaffAppeal, busy: Boolean, onOpenProfile: (String) -> Unit, onDecide: (Boolean, String) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var words by rememberSaveable(a.id) { mutableStateOf("") }
    SettingsCard { CardForm {
        Row(Modifier.clickable { onOpenProfile(a.username) }, verticalAlignment = Alignment.CenterVertically) {
            Avatar(a.avatar, a.name, 40.dp, id = a.profileId)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(listOfNotNull(a.what, a.about.until?.let { "until ${dateText(it)}" }, timeAgo(a.createdAt)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = quiet)
            }
        }
        Text("Why it was done: " + a.about.why.ifBlank { "no reason was written down" }, style = MaterialTheme.typography.bodySmall, color = quiet)
        Text(a.body, style = MaterialTheme.typography.bodyMedium)
        when {
            a.status != "open" -> Text((if (a.status == "accepted") "Lifted" else "Kept") + (if (a.answer.isBlank()) "" else " · ${a.answer}") + (a.answeredBy?.let { " (@$it)" } ?: ""), style = MaterialTheme.typography.bodySmall, color = quiet)
            !a.canAnswer -> Text("You decided this one, so someone else has to look again.", style = MaterialTheme.typography.bodySmall, color = quiet)
            else -> {
                OutlinedTextField(words, { words = it.take(1000) }, placeholder = { Text("Your answer. They see it comes from Porch") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    DialogConfirm(onClick = { onDecide(true, words.trim()) }, modifier = Modifier.weight(1f), enabled = !busy) { Text("Lift it") }
                    com.porch.app.ui.components.DialogCancel(onClick = { onDecide(false, words.trim()) }, enabled = !busy && words.isNotBlank()) { Text("Keep it") }
                }
            }
        }
    } }
}

/** Staff tools on a profile → Limit: which things, for how long, and why. */
@Composable
internal fun LimitPerson(profile: String, name: String, now: Restriction?, owner: Boolean, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    PorchSheet("Limit $name", "Only what you choose stops. They are told, with your reason, and can appeal.", onDismiss = onDismiss) { close ->
        LimitForm(now, owner, busy) { r, days ->
            busy = true
            scope.launch {
                attempt { Limits.set(profile, r, days) }.onSuccess { AppState.toast(if (r.messages || r.comments || r.posts) "Limited" else "Lifted"); close { onSaved() } }.onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LimitForm(now: Restriction?, owner: Boolean, busy: Boolean, onSave: (Restriction, Int?) -> Unit) = Column {
    var messages by rememberSaveable { mutableStateOf(now?.messages ?: false) }
    var comments by rememberSaveable { mutableStateOf(now?.comments ?: false) }
    var posts by rememberSaveable { mutableStateOf(now?.posts ?: false) }
    var days by rememberSaveable { mutableStateOf(7) }   // 0: until lifted
    var why by rememberSaveable { mutableStateOf(now?.told.orEmpty()) }
    val any = messages || comments || posts
    SettingsCard {
        ToggleRow("No messages", messages, "Calls too", PorchIcons.Mail) { messages = it }
        ToggleRow("No comments", comments, null, PorchIcons.Comment) { comments = it }
        ToggleRow("No posts", posts, "Stories and reposts too", PorchIcons.Edit) { posts = it }
    }
    Column(Modifier.padding(horizontal = Space.xl, vertical = Space.sm), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        if (now != null) Text(now.until?.let { "Now until ${dateText(it)}." } ?: "Now until someone lifts it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (any) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                listOf(1 to "1 day", 3 to "3 days", 7 to "7 days", 30 to "30 days", 0 to "Until lifted").forEach { (d, label) -> FilterChip(days == d, { days = d }, { Text(label) }) }
            }
            OutlinedTextField(why, { why = it.take(300) }, label = { Text(if (owner) "Why (optional, they see it)" else "Why (they see it)") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
        }
        DialogConfirm(onClick = { onSave(Restriction(messages, comments, posts, null, why.trim()), days.takeIf { it > 0 }) }, modifier = Modifier.fillMaxWidth(),
            enabled = !busy && (if (any) why.isNotBlank() || owner else now != null)) { Text(if (any) "Limit" else if (now != null) "Lift all limits" else "Choose what to stop") }
    }
}
