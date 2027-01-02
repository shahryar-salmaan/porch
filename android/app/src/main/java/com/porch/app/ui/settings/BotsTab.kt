package com.porch.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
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
import com.porch.app.ui.components.SearchField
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
    var hiring by remember { mutableStateOf<StaffBot?>(null) }
    var taking by remember { mutableStateOf<Pair<StaffBot, String>?>(null) }
    LaunchedEffect(reload) { attempt { StaffBots.load() }.onSuccess { now = it; error = null }.onFailure { error = Errors.message(it) } }
    fun act(b: StaffBot, after: String, what: suspend () -> Unit) {
        if (busy != null) return
        busy = b.id
        scope.launch { attempt { what() }.onSuccess { reload++; AppState.toast(after) }.onFailure { AppState.toast(Errors.message(it)) }; busy = null }
    }
    val n = now
    if (n == null) { if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ }; return }
    BotsNumbers(n, onRules)
    if (n.bots.isEmpty()) Note("Nobody has made a bot yet.")
    var words by remember { mutableStateOf("") }
    if (n.bots.size > 3) SearchField(words, { words = it }, "Search by bot or maker")
    val shown = findBots(n.bots, words)
    if (n.bots.isNotEmpty() && shown.isEmpty()) Note("No bot found.")
    shown.forEach { b -> androidx.compose.runtime.key(b.id) {
        BotCard(b, busy == b.id, onOpenProfile, onPause = { pausing = b }, onResume = { act(b, "It can go on") { StaffBots.resume(b.id) } },
            onAllow = { what, yes -> if (yes || b.asks(what)) act(b, if (yes) "Allowed" else "Declined") { StaffBots.allow(b.id, what, yes) } else taking = b to what },
            onStaff = { on -> if (on) hiring = b else act(b, "It no longer helps the staff") { StaffBots.staff(b.id, false) } })
    } }
    pausing?.let { b -> PauseSheet(b, onDismiss = { pausing = null }) { hours, reason -> act(b, "Paused") { StaffBots.pause(b.id, hours, reason) } } }
    hiring?.let { b ->
        ConfirmDialog("Let ${b.name} help the staff?", HELPS, "Let it help", onConfirm = { hiring = null; act(b, "It helps the staff now") { StaffBots.staff(b.id, true) } }, onDismiss = { hiring = null })
    }
    taking?.let { (b, what) ->
        ConfirmDialog(if (what == "post") "Stop ${b.name} from posting?" else "Stop ${b.name} from reading the feed?", "Its maker can ask again.", "Stop", danger = true,
            onConfirm = { taking = null; act(b, "Done") { StaffBots.allow(b.id, what, false) } }, onDismiss = { taking = null })
    }
}

/** Those whose name, username or maker holds every word looked for. findBots.js does the same. */
internal fun findBots(bots: List<StaffBot>, words: String): List<StaffBot> {
    val parts = words.lowercase().split(Regex("\\s+")).map { it.removePrefix("@") }.filter { it.isNotEmpty() }
    return bots.filter { b -> "${b.name} ${b.username} ${b.maker.orEmpty()}".lowercase().let { all -> parts.all { p -> p in all } } }
}

private const val HELPS = "It sees reported posts and comments that everyone can see, and can leave them, remove them, or stop that person from posting and commenting for a day. Never private messages, never bans. Everything is in the audit log, where you can undo it."

private fun StaffBot.asks(what: String) = (if (what == "post") canPost else canRead) == "requested"

@Composable
internal fun BotsNumbers(n: BotsNow, onRules: (() -> Unit)?) = SettingsCard(lineStart = Space.lg, footer = "You see how much a bot does, never what it reads or writes in chats.") {
    if (!n.on) ItemRow("Bots are switched off", "No bot can do anything until you turn them on in Rules")
    ItemRow("Running now", value = "${n.running} of ${n.bots.size}", arrow = false)
    ItemRow("Messages today", value = "%,d".format(n.messagesToday), arrow = false)
    if (n.paused > 0) ItemRow("Paused", value = "${n.paused}", arrow = false)
    if (onRules != null) ItemRow("Limits for bots", "How much they may do, and a switch for all of them", onClick = onRules)
}

private val WHAT = listOf("messages" to "Messages", "comments" to "Comments", "posts" to "Posts", "reactions" to "Reactions", "photos" to "Photos", "group changes" to "Changes in groups")

/** What it did, one line for each kind: the words, today, the last 7 days. Things it didn't do are left out. */
internal fun botDid(b: StaffBot): List<Triple<String, Int, Int>> =
    WHAT.map { (k, words) -> Triple(words, b.today[k] ?: 0, b.week[k] ?: 0) }.filter { it.second > 0 || it.third > 0 }

@Composable
internal fun BotCard(b: StaffBot, busy: Boolean, onOpenProfile: (String) -> Unit, onPause: () -> Unit, onResume: () -> Unit, onAllow: (String, Boolean) -> Unit, onStaff: (Boolean) -> Unit = {}) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    val red = MaterialTheme.colorScheme.error
    val asks = listOf(Triple("post", b.canPost, "Post on its profile"), Triple("read", b.canRead, "Read the public feed"))
    SettingsCard(lineStart = Space.lg) {
        ItemRow(b.name, listOfNotNull("@${b.username}", b.maker?.let { "By @$it" }).joinToString("\n"), leading = { Avatar(b.avatar, b.name, 44.dp, id = b.id) }, arrow = false,
            trailing = { BotState(b) }, onClick = { onOpenProfile(b.username) })
        if (b.paused || b.reports > 0 || b.fullMinutes >= 5) Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md)) {
            if (b.paused) Text((if (b.pausedByItself) "Paused by itself: " else "Paused: ") + b.pauseReason + (b.pausedUntil?.let { " · until ${dateText(it)}" } ?: ""), style = small, color = red)
            if (b.reports > 0) Text("${b.reports} open ${if (b.reports == 1) "report" else "reports"}, see Reports", style = small, color = red)
            if (!b.paused && b.fullMinutes >= 5) Text("At its limit in ${b.fullMinutes} minutes today", style = small, color = red)
        }
        BotNumbers(b)
        asks.filter { it.second == "requested" }.forEach { (what, _, words) ->
            Column(Modifier.fillMaxWidth().padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text("Asks to ${words.replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.bodyLarge)
                if (b.note.isNotBlank()) Text("“${b.note}”", style = small, color = quiet)
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    CardButton("Decline", Modifier.weight(1f), !busy) { onAllow(what, false) }
                    CardButton("Allow", Modifier.weight(1f), !busy) { onAllow(what, true) }
                }
            }
        }
        asks.filter { it.second == "yes" }.forEach { (what, _, words) -> ToggleRow(words, true, enabled = !busy) { onAllow(what, false) } }
        if (b.mayBeStaff) ToggleRow("Helps the staff", b.staff, "Answers reports about public posts and comments", enabled = !busy, onChange = onStaff)
        Box(Modifier.padding(Space.md)) {
            if (b.paused) CardButton("Resume", Modifier.fillMaxWidth(), !busy, onClick = onResume) else CardButton("Pause this bot", Modifier.fillMaxWidth(), !busy, danger = true, onClick = onPause)
        }
    }
}

@Composable
private fun BotState(b: StaffBot) {
    val color = if (b.paused) MaterialTheme.colorScheme.error else if (b.running) com.porch.app.ui.theme.RepostGreen else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Text(if (b.paused) "Paused" else if (b.running) "Running" else "Asleep", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun BotNumbers(b: StaffBot) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall
    val did = botDid(b)
    @Composable fun line(words: String, today: String, week: String, head: Boolean = false) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val style = if (head) small else MaterialTheme.typography.bodyMedium
        Text(words, Modifier.weight(1f), style = style, color = quiet)
        listOf(today, week).forEach { Text(it, Modifier.width(72.dp), style = style, textAlign = TextAlign.End, color = if (head) quiet else MaterialTheme.colorScheme.onSurface) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.md), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val where = "In ${b.chats} ${if (b.chats == 1) "chat" else "chats"}" + if (b.blocks > 0) " · blocked by ${b.blocks}" else ""
        if (did.isEmpty()) Text("$where · did nothing in the last 7 days", style = small, color = quiet)
        else {
            line(where, "Today", "7 days", head = true)
            did.forEach { (words, today, week) -> line(words, "%,d".format(today), "%,d".format(week)) }
        }
    }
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
