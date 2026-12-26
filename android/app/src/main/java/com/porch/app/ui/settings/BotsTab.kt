package com.porch.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.BotsNow
import com.porch.app.data.Errors
import com.porch.app.data.StaffBot
import com.porch.app.data.StaffBots
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private val PAUSES = listOf("1 hour" to 1, "1 day" to 24, "7 days" to 168, "Until I resume it" to null)

/** Admin → Bots: what every bot does, in numbers; pause one, or decide what it may do. */
@Composable
internal fun BotsTab(onOpenProfile: (String) -> Unit, onRules: (() -> Unit)?) {
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf<BotsNow?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    var pausing by remember { mutableStateOf<StaffBot?>(null) }
    var taking by remember { mutableStateOf<Pair<StaffBot, String>?>(null) }
    LaunchedEffect(reload) { attempt { StaffBots.load() }.onSuccess { now = it; error = null }.onFailure { error = Errors.message(it) } }
    fun act(b: StaffBot, after: String, what: suspend () -> Unit) {
        if (busy != null) return
        busy = b.id
        scope.launch { attempt { what() }.onSuccess { reload++; AppState.toast(after) }.onFailure { AppState.toast(Errors.message(it)) }; busy = null }
    }
    val n = now
    if (n == null) { if (error == null) Note("Loading…") else RetryNote(error!!) { error = null; reload++ }; return }
    BotsNumbers(n, onRules)
    if (n.bots.isEmpty()) Note("Nobody has made a bot yet.")
    n.bots.forEach { b ->
        BotCard(b, busy == b.id, onOpenProfile, onPause = { pausing = b }, onResume = { act(b, "It can go on") { StaffBots.resume(b.id) } },
            onAllow = { what, yes -> if (yes || b.asks(what)) act(b, if (yes) "Allowed" else "Declined") { StaffBots.allow(b.id, what, yes) } else taking = b to what })
    }
    pausing?.let { b -> PauseSheet(b, onDismiss = { pausing = null }) { hours, reason -> act(b, "Paused") { StaffBots.pause(b.id, hours, reason) } } }
    taking?.let { (b, what) ->
        ConfirmDialog(if (what == "post") "Stop ${b.name} from posting?" else "Stop ${b.name} from reading the feed?", "Its maker can ask again.", "Stop", danger = true,
            onConfirm = { taking = null; act(b, "Done") { StaffBots.allow(b.id, what, false) } }, onDismiss = { taking = null })
    }
}

private fun StaffBot.asks(what: String) = (if (what == "post") canPost else canRead) == "requested"

@Composable
internal fun BotsNumbers(n: BotsNow, onRules: (() -> Unit)?) = SettingsCard(footer = "You see how much a bot does, never what it reads or writes in chats.") {
    if (!n.on) ItemRow("Bots are switched off", "No bot can do anything until you turn them on in Rules")
    ItemRow("Running now", value = "${n.running} of ${n.bots.size}", arrow = false)
    ItemRow("Messages today", value = "%,d".format(n.messagesToday), arrow = false)
    if (n.paused > 0) ItemRow("Paused", value = "${n.paused}", arrow = false)
    if (onRules != null) ItemRow("Limits for bots", "How much they may do, and a switch for all of them", onClick = onRules)
}

private val WHAT = listOf("messages" to "messages", "comments" to "comments", "posts" to "posts", "reactions" to "reactions", "photos" to "photos", "group changes" to "changes in groups")

/** "120 messages, 4 comments"; empty when it did nothing. */
internal fun botDid(m: Map<String, Int>): String = WHAT.mapNotNull { (k, words) -> m[k]?.takeIf { it > 0 }?.let { "%,d ".format(it) + if (it == 1) words.replace("changes", "change").removeSuffix("s").replace("change in group", "change in a group") else words } }.joinToString(", ")

@Composable
internal fun BotCard(b: StaffBot, busy: Boolean, onOpenProfile: (String) -> Unit, onPause: () -> Unit, onResume: () -> Unit, onAllow: (String, Boolean) -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    SettingsCard { CardForm {
        Row(Modifier.clickable { onOpenProfile(b.username) }, verticalAlignment = Alignment.CenterVertically) {
            Avatar(b.avatar, b.name, 40.dp, id = b.id)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(b.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text("@${b.username}" + (b.maker?.let { " · made by @$it" } ?: ""), style = small, color = quiet)
            }
            Text(if (b.paused) "Paused" else if (b.running) "Running" else "Asleep", style = small, fontWeight = FontWeight.SemiBold,
                color = if (b.paused) MaterialTheme.colorScheme.error else if (b.running) MaterialTheme.colorScheme.primary else quiet)
        }
        Column {
            Text("Today: ${botDid(b.today).ifEmpty { "nothing" }}", style = MaterialTheme.typography.bodyMedium)
            Text("Last 7 days: ${botDid(b.week).ifEmpty { "nothing" }}", style = MaterialTheme.typography.bodyMedium)
            Text("In ${b.chats} ${if (b.chats == 1) "chat" else "chats"}" + (if (b.blocks > 0) " · blocked by ${b.blocks}" else ""), style = small, color = quiet)
        }
        if (b.paused) Text((if (b.pausedByItself) "Paused by itself: " else "Paused: ") + b.pauseReason + (b.pausedUntil?.let { " · until ${dateText(it)}" } ?: ""), style = small, color = MaterialTheme.colorScheme.error)
        if (b.reports > 0) Text("${b.reports} open ${if (b.reports == 1) "report" else "reports"}, see Reports", style = small, color = MaterialTheme.colorScheme.error)
        if (!b.paused && b.fullMinutes >= 5) Text("At its limit in ${b.fullMinutes} minutes today", style = small, color = MaterialTheme.colorScheme.error)
        for ((what, state, words) in listOf(Triple("post", b.canPost, "post on its profile"), Triple("read", b.canRead, "read the public feed"))) {
            if (state == "requested") {
                Text("Wants to $words" + if (b.note.isNotBlank()) ": “${b.note}”" else "", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Row { TextButton(enabled = !busy, onClick = { onAllow(what, true) }) { Text("Allow") }; TextButton(enabled = !busy, onClick = { onAllow(what, false) }) { Text("Decline") } }
            } else if (state == "yes") Row(verticalAlignment = Alignment.CenterVertically) {
                Text("May $words", Modifier.weight(1f), style = small, color = quiet)
                TextButton(enabled = !busy, onClick = { onAllow(what, false) }) { Text("Take back") }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            if (b.paused) TextButton(enabled = !busy, onClick = onResume) { Text("Resume") }
            else TextButton(enabled = !busy, onClick = onPause) { Text("Pause", color = MaterialTheme.colorScheme.error) }
        }
    } }
}

@Composable
private fun PauseSheet(b: StaffBot, onDismiss: () -> Unit, onPause: (Int?, String) -> Unit) {
    var pick by remember { mutableStateOf(1) }
    var reason by remember { mutableStateOf("") }
    PorchSheet("Pause ${b.name}", "It stops at once. Its maker sees the reason.", onDismiss = onDismiss) { close ->
        CardForm {
            PillTabs(PAUSES.map { it.first }, pick, { pick = it })
            OutlinedTextField(reason, { reason = it.take(200) }, placeholder = { Text("Why?") }, modifier = Modifier.fillMaxWidth())
            BusyButton("Pause", false, enabled = reason.isNotBlank(), onClick = { close { onPause(PAUSES[pick].second, reason.trim()) } })
        }
    }
}
