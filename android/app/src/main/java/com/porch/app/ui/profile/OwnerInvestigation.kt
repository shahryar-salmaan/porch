package com.porch.app.ui.profile

import com.porch.app.ui.components.PorchIcons
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.ContentScale
import com.porch.app.data.InvestigatedMedia
import com.porch.app.data.InvestigatedReaction
import com.porch.app.data.RemovedMessage
import com.porch.app.data.attempt
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.data.reactionEmoji
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.SettingsCard
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.InvestigatedChat
import com.porch.app.data.InvestigatedMessage
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * The owner's investigation tool on the phone, the same as the website's (migrations 013, 032, 067, 096).
 * Owner only. Each time: a fresh code from an authenticator app, then a written reason. The
 * database checks both and writes every look, with its reason, to the audit log. The Terms tell
 * people this can happen. After about 9 minutes it locks again.
 */
@Composable
fun OwnerInvestigation(p: Profile, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        com.porch.app.ui.components.MessagesHere()
        var verified by remember { mutableStateOf(false) }
        var reason by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(verified) {
            if (verified) { delay(570_000); verified = false; reason = null; AppState.toast("Locked again: enter a new code to keep looking") }
        }
        Scaffold(topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close") } },
                title = { Text("Investigate @${p.username}", fontWeight = FontWeight.Bold) },
            )
        }) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                when {
                    !verified -> TwoStepCheck(onVerified = { verified = true })
                    reason == null -> ReasonStep(p, onReason = { reason = it })
                    else -> Findings(p, reason!!)
                }
            }
        }
    }
}

@Composable
internal fun TwoStepCheck(
    why: String = "Reading someone's chats needs a code from an authenticator app (like Google Authenticator) each time. " +
        "If someone ever gets into your account, they still can't read anyone's chats without your phone.",
    onVerified: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var factor by remember { mutableStateOf<String?>(null) }
    var setup by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var needsSetup by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        runCatching { Repo.verifiedTotpFactor() }.onSuccess { factor = it; needsSetup = it == null }.onFailure { AppState.toast(Errors.message(it)) }
        busy = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Icon(PorchIcons.Lock, null, tint = MaterialTheme.colorScheme.primary)
        Text("Confirm it's you", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(why, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (needsSetup && setup == null) {
            Text("First, set up an authenticator app. This is a one-time step.", fontWeight = FontWeight.SemiBold)
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch { runCatching { Repo.enrollTotp() }.onSuccess { setup = it }.onFailure { AppState.toast(Errors.message(it)) }; busy = false }
            }) { Text("Set up") }
        }
        setup?.let { (_, secret, uri) ->
            Text("1. Add Porch to your authenticator app:", fontWeight = FontWeight.SemiBold)
            OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }.onFailure { AppState.toast("No authenticator app found. Type the key below into it instead.") } }) {
                Text("Open my authenticator app")
            }
            Text("Or type this key into it:", style = MaterialTheme.typography.bodySmall)
            Text(secret.chunked(4).joinToString(" "), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { clipboard.setText(AnnotatedString(secret)); AppState.toast("Key copied") }.padding(10.dp))
            Text("2. Enter the 6-digit code it shows:", fontWeight = FontWeight.SemiBold)
        }
        val id = factor ?: setup?.first
        if (id != null) {
            OutlinedTextField(code, { code = it.filter(Char::isDigit).take(6) }, label = { Text("6-digit code") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
            Button(enabled = !busy && code.length == 6, onClick = {
                busy = true
                scope.launch {
                    runCatching { Repo.verifyTotp(id, code) }.onSuccess { onVerified() }.onFailure { AppState.toast(Errors.message(it)); code = "" }
                    busy = false
                }
            }) { Text("Confirm") }
        }
    }
}

private val REASONS = listOf(
    "Reports of a scam or fraud", "Reports of threats or harassment", "A child may be at risk", "Hacked or fake account", "Spam or abuse of the app", "A request from police or a court",
)

/** One tap on a usual reason, or your own words. It stays for this whole look, so it's asked only once. */
@Composable
internal fun ReasonStep(p: Profile, onReason: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Why are you looking?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Tap one to start. It's saved in the audit log, so you can show later why ${p.displayName}'s chats were opened.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SettingsCard { REASONS.forEach { r -> ItemRow(r, onClick = { onReason(r) }) } }
        Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
            OutlinedTextField(text, { text = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("Something else") }, shape = RoundedCornerShape(14.dp),
                supportingText = { Text("At least 10 letters") })
            DialogConfirm({ onReason(text.trim()) }, Modifier.fillMaxWidth(), enabled = text.trim().length >= 10) { Text("Continue") }
        }
    }
}

@Composable
private fun Findings(p: Profile, reason: String) {
    var activity by remember { mutableStateOf<JsonObject?>(null) }
    var chats by remember { mutableStateOf<List<InvestigatedChat>?>(null) }
    var open by remember { mutableStateOf<InvestigatedChat?>(null) }
    var removed by remember { mutableStateOf<List<RemovedMessage>>(emptyList()) }
    var looks by remember { mutableStateOf(0) }
    LaunchedEffect(looks) { attempt { Repo.removedMessages(p.id, reason) }.onSuccess { removed = it } }   // (nothing before update 096)
    LaunchedEffect(Unit) {
        runCatching { Repo.ownerActivity(p.id, reason) }.onSuccess { activity = it }.onFailure { AppState.toast(Errors.message(it)) }
        runCatching { Repo.investigateChats(p.id, reason) }.onSuccess { chats = it }.onFailure { chats = emptyList(); AppState.toast(Errors.message(it)) }
    }
    open?.let { c -> ChatReader(c, reason, onBack = { open = null; looks++ }); return }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        activity?.let { a -> ActivitySummary(a) }
        Text("Chats", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.md))
        val list = chats
        when {
            list == null -> Text("Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            list.isEmpty() -> Text("No chats.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> list.forEach { c ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { open = c }.padding(12.dp)) {
                    Text(if (c.kind == "group") (c.name ?: "Group") + " · group" else c.members.orEmpty(), fontWeight = FontWeight.SemiBold, maxLines = 2)
                    if (c.kind == "group") Text(c.members.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    Text("${c.messageCount} messages · last ${timeAgo(c.lastMessageAt)}", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (removed.isNotEmpty()) {
            Text("Removed messages", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.md))
            Text("Messages you removed from this person's chats.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            removed.forEach { m ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)) {
                    Text(m.body.ifBlank { if (m.hadMedia) "Photo or voice message" else "Empty message" })
                    Text("${timeAgo(m.removedAt)} · ${m.reason}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ActivitySummary(a: JsonObject) {
    fun n(k: String) = a[k]?.jsonPrimitive?.longOrNull ?: 0
    fun s(k: String) = a[k]?.jsonPrimitive?.contentOrNull
    Text("Activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(listOfNotNull(s("email"), "account made ${timeAgo(s("account_created_at"))}", s("last_sign_in_at")?.let { "last sign-in ${timeAgo(it)}" }).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val profiles = (a["profiles"] as? JsonArray).orEmpty().map { it.jsonObject }
    if (profiles.size > 1) Text("Profiles on this account: " + profiles.joinToString(", ") { "@" + it["username"]?.jsonPrimitive?.content }, style = MaterialTheme.typography.bodySmall)
    val rows = listOf(
        "Messages today" to n("messages_1d"), "Messages this week" to n("messages_7d"), "Messages this month" to n("messages_30d"),
        "Posts this month" to n("posts_30d"), "Comments this month" to n("comments_30d"), "Friend requests this week" to n("friend_requests_7d"),
        "Friends" to n("friends"), "Chats" to n("chats"), "Reports about them" to n("reports_about"), "Reports they made" to n("reports_made"),
    )
    rows.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { (label, v) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (label.startsWith("Reports about") && v > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(10.dp)) {
                    Text(v.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    val days = (a["messages_by_day"] as? JsonArray).orEmpty().map { it.jsonObject["n"]?.jsonPrimitive?.longOrNull ?: 0 }
    if (days.isNotEmpty()) {
        Text("Messages a day, last 14 days", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Space.sm))
        val color = MaterialTheme.colorScheme.primary
        val max = (days.maxOrNull() ?: 0).coerceAtLeast(1)
        Canvas(Modifier.fillMaxWidth().height(56.dp)) {
            val gap = 3.dp.toPx(); val w = (size.width - gap * (days.size - 1)) / days.size
            days.forEachIndexed { i, v ->
                val h = if (v == 0L) 0f else (v.toFloat() / max * size.height).coerceAtLeast(3f)
                if (h > 0) drawRoundRect(color, Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3f, 3f))
            }
        }
    }
    val top = (a["top_contacts"] as? JsonArray).orEmpty().map { it.jsonObject }
    val groups = (a["top_groups"] as? JsonArray).orEmpty().map { it.jsonObject }
    if (top.isNotEmpty()) TopChats("Who they chat with most", top.map { t ->
        TopChat(t["display_name"]?.jsonPrimitive?.contentOrNull.orEmpty(), "@" + t["username"]?.jsonPrimitive?.contentOrNull.orEmpty(), t["avatar_url"]?.jsonPrimitive?.contentOrNull,
            t["sent"]?.jsonPrimitive?.longOrNull ?: 0, t["got"]?.jsonPrimitive?.longOrNull)   // (what came back: since update 131)
    })
    val calls = (a["top_calls"] as? JsonArray).orEmpty().map { it.jsonObject }   // (since update 143)
    if (calls.isNotEmpty()) TopChats("Who they call with most", calls.map { t ->
        fun n(k: String) = t[k]?.jsonPrimitive?.longOrNull ?: 0
        TopChat(t["display_name"]?.jsonPrimitive?.contentOrNull.orEmpty(), "@" + t["username"]?.jsonPrimitive?.contentOrNull.orEmpty(), t["avatar_url"]?.jsonPrimitive?.contentOrNull,
            n("seconds"), null, com.porch.app.ui.settings.spent(n("seconds").toInt()), "${n("calls")} calls, ${n("missed")} missed")
    })
    if (groups.isNotEmpty()) TopChats("Groups they write in most", groups.map { t ->
        TopChat(t["name"]?.jsonPrimitive?.contentOrNull.orEmpty(), "${t["members"]?.jsonPrimitive?.contentOrNull} members", null, t["sent"]?.jsonPrimitive?.longOrNull ?: 0, null)
    })
}

internal class TopChat(val name: String, val under: String, val avatar: String?, val sent: Long, val got: Long?, val shown: String? = null, val note: String? = null)

/** The people or groups of the last 30 days, each with a bar against the first one. */
@Composable
internal fun TopChats(title: String, rows: List<TopChat>) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = Space.md))
    Text("Last 30 days", style = MaterialTheme.typography.bodySmall, color = soft)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 6.dp)) {
        val most = rows.maxOf { it.sent }.coerceAtLeast(1)
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                com.porch.app.ui.components.Avatar(r.avatar, r.name, 38.dp)
                Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
                    Text(r.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(r.under, style = MaterialTheme.typography.labelMedium, color = soft, maxLines = 1)
                    Box(Modifier.padding(top = 5.dp).fillMaxWidth((r.sent.toFloat() / most).coerceIn(0.03f, 1f)).height(4.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(r.shown ?: "${r.sent} sent", fontWeight = FontWeight.Bold)
                    (r.note ?: r.got?.let { "$it back" })?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = soft) }
                }
            }
        }
    }
}

@Composable
private fun ChatReader(c: InvestigatedChat, reason: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var messages by remember { mutableStateOf<List<InvestigatedMessage>?>(null) }
    var done by remember { mutableStateOf(false) }
    var reactions by remember { mutableStateOf<List<InvestigatedReaction>>(emptyList()) }
    var media by remember { mutableStateOf<List<InvestigatedMedia>?>(null) }
    var mediaDone by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<InvestigatedMessage?>(null) }
    var unreacting by remember { mutableStateOf<InvestigatedReaction?>(null) }
    var photo by remember { mutableStateOf<String?>(null) }
    androidx.activity.compose.BackHandler(onBack = onBack)
    LaunchedEffect(c.chatId) {
        launch { attempt { Repo.investigateReactions(c.chatId, reason) }.onSuccess { reactions = it } }   // (nothing before update 096)
        attempt { Repo.investigateMessages(c.chatId, reason) }.onSuccess { messages = it; done = it.size < 100 }
            .onFailure { messages = emptyList(); AppState.toast(Errors.message(it)) }
    }
    LaunchedEffect(tab) {
        if (tab == 1 && media == null) attempt { Repo.investigateMedia(c.chatId, reason) }.onSuccess { media = it; mediaDone = it.size < 60 }
            .onFailure { media = emptyList(); AppState.toast(Errors.message(it)) }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = Space.sm)) {
            IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back to chats") }
            Text(if (c.kind == "group") c.name ?: "Group" else c.members.orEmpty(), fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        com.porch.app.ui.components.PillTabs(listOf("Messages", "Photos, videos, voice"), tab, { tab = it }, badges = listOf(0, 0))
        if (tab == 1) MediaFound(media, mediaDone, onPhoto = { photo = it }, onMore = {
            scope.launch {
                attempt { Repo.investigateMedia(c.chatId, reason, before = media?.lastOrNull()?.id) }
                    .onSuccess { older -> media = media.orEmpty() + older; mediaDone = older.size < 60 }.onFailure { AppState.toast(Errors.message(it)) }
            }
        })
        else MessagesFound(messages, done, reactions, onPhoto = { photo = it }, onRemove = { removing = it }, onReaction = { unreacting = it }, onMore = {
            scope.launch {
                attempt { Repo.investigateMessages(c.chatId, reason, before = messages?.lastOrNull()?.id) }
                    .onSuccess { older -> messages = messages.orEmpty() + older; done = older.size < 100 }.onFailure { AppState.toast(Errors.message(it)) }
            }
        })
    }
    photo?.let { com.porch.app.ui.components.PhotoViewer(it, onDismiss = { photo = null }) }
    removing?.let { m ->
        ConfirmDialog("Remove this message?", "It goes away for everyone in the chat. @${m.senderUsername.orEmpty()} gets a notice, and it's logged.", "Remove", danger = true, onConfirm = {
            scope.launch {
                attempt { Repo.ownerRemoveMessage(m.id, reason) }.onSuccess {
                    messages = messages?.map { if (it.id == m.id) it.copy(body = "", imageUrl = null, audioUrl = null, deletedAt = "porch") else it }
                    media = media?.filterNot { it.id == m.id }; reactions = reactions.filterNot { it.messageId == m.id }
                    AppState.toast("Message removed")
                }.onFailure { AppState.toast(Errors.message(it)) }
            }
        }, onDismiss = { removing = null })
    }
    unreacting?.let { x ->
        ConfirmDialog("Remove this reaction?", "${reactionEmoji(x.emoji) ?: x.emoji} from @${x.username.orEmpty()}. They get a notice, and it's logged.", "Remove", danger = true, onConfirm = {
            scope.launch {
                attempt { Repo.ownerRemoveReaction(x.messageId, x.profileId, reason) }
                    .onSuccess { reactions = reactions - x; AppState.toast("Reaction removed") }.onFailure { AppState.toast(Errors.message(it)) }
            }
        }, onDismiss = { unreacting = null })
    }
}

/** The messages of a chat under investigation, oldest at the top, opened at the newest. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun MessagesFound(
    messages: List<InvestigatedMessage>?, done: Boolean, reactions: List<InvestigatedReaction>,
    onPhoto: (String) -> Unit, onRemove: (InvestigatedMessage) -> Unit, onReaction: (InvestigatedReaction) -> Unit, onMore: () -> Unit,
) {
    if (messages == null) { Text("Loading…", Modifier.padding(Space.lg)); return }
    if (messages.isEmpty()) { Text("No messages.", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val byMessage = remember(reactions) { reactions.groupBy { it.messageId } }
    LazyColumn(Modifier.fillMaxSize(), reverseLayout = true, contentPadding = androidx.compose.foundation.layout.PaddingValues(Space.lg), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(messages, key = { it.id }) { m ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${m.senderName ?: "Deleted account"} · ${m.createdAt.take(16).replace('T', ' ')}", Modifier.weight(1f), maxLines = 1,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (m.deletedAt == null) IconButton(onClick = { onRemove(m) }) { Icon(PorchIcons.Trash, "Remove message", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    else Spacer(Modifier.height(36.dp))
                }
                if (m.deletedAt != null) Text("Deleted message", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!m.body.isNullOrBlank()) Text(m.body, Modifier.padding(end = 8.dp))
                m.imageUrl?.let { ref ->
                    val url = com.porch.app.ui.chats.attachmentUrl(ref)
                    coil3.compose.AsyncImage(url, "Photo", contentScale = ContentScale.Crop, modifier = Modifier.padding(top = 6.dp).size(160.dp).clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled = url != null) { url?.let(onPhoto) })
                }
                if (m.audioUrl != null) com.porch.app.ui.chats.VoicePlayer(m.audioUrl, 0, MaterialTheme.colorScheme.onSurface, keep = false)
                byMessage[m.id]?.let { list ->
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        list.forEach { x ->
                            Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClickLabel = "Remove reaction") { onReaction(x) }
                                .padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("${reactionEmoji(x.emoji) ?: x.emoji} @${x.username.orEmpty()}", style = MaterialTheme.typography.labelMedium)
                                Spacer(Modifier.width(6.dp))
                                Icon(PorchIcons.Close, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        if (!done) item { TextButton(onClick = onMore, modifier = Modifier.fillMaxWidth()) { Text("Show older messages") } }
    }
}

/** Photos in a grid, then voice messages, newest first. */
@Composable
private fun MediaFound(media: List<InvestigatedMedia>?, done: Boolean, onPhoto: (String) -> Unit, onMore: () -> Unit) {
    if (media == null) { Text("Loading…", Modifier.padding(Space.lg)); return }
    if (media.isEmpty()) { Text("No photos, videos or voice messages.", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant); return }
    val photos = media.flatMap { m -> m.photos.map { m to it } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(Space.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(photos.chunked(3)) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { (m, ref) ->
                    val url = com.porch.app.ui.chats.attachmentUrl(ref)
                    @Composable fun Shown(size: Modifier, onOpen: () -> Unit) = coil3.compose.AsyncImage(url, "Photo from ${m.senderName.orEmpty()}", contentScale = ContentScale.Crop, modifier = size.aspectRatio(1f).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled = url != null, onClick = onOpen))
                    val film = m.video
                    if (film == null) Shown(Modifier.weight(1f)) { url?.let(onPhoto) }
                    else Box(Modifier.weight(1f)) { com.porch.app.ui.components.VideoCard(film, url) { open -> Shown(Modifier.fillMaxWidth(), open) } }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        items(media.filter { it.audioUrl != null }, key = { it.id }) { m ->
            Column(Modifier.padding(top = Space.sm).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(12.dp)) {
                Text("${m.senderName ?: "Deleted account"} · ${timeAgo(m.createdAt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                com.porch.app.ui.chats.VoicePlayer(m.audioUrl.orEmpty(), m.audioMs ?: 0, MaterialTheme.colorScheme.onSurface, keep = false)
            }
        }
        if (!done) item { TextButton(onClick = onMore, modifier = Modifier.fillMaxWidth()) { Text("Show older") } }
    }
}

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
