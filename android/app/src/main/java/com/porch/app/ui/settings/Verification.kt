package com.porch.app.ui.settings

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.VerificationRequest
import com.porch.app.data.VerifiedProfile
import com.porch.app.data.VerifyQueueItem
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.NameBadges
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.components.verifiedLabel
import com.porch.app.ui.components.verifiedWords
import com.porch.app.ui.profile.TwoStepCheck
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Verified badges (update 127). Blue: creators and businesses, with a link that shows it. Green: anyone who
// proves who they are with an official ID. The ID goes to a private place that only the owner can open, and is
// deleted before the request is decided.

// ------------------------------------------------------------------ asking

@Composable
internal fun VerificationSection() {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var latest by remember { mutableStateOf<VerificationRequest?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    // Your profile as the server has it now. The copy on the phone can be older than the answer, and then it said
    // "Your badge was removed" to someone who had just been approved (26 Dec 2026).
    var verified by remember(me.id, me.active.verified) { mutableStateOf(me.active.verified) }
    var checked by remember(me.id) { mutableStateOf(false) }
    suspend fun load() {
        val request = runCatching { Repo.latestVerification(me.id) }.getOrNull()
        if (request?.status == "approved" && verified == null && !com.porch.app.data.ViewAs.on) {
            runCatching { Repo.myProfiles(me.accountId).first.first { it.id == me.id } }.onSuccess { now ->
                checked = true
                if (now.verified != null) { verified = now.verified; AppState.reload() }
            }
        }
        latest = request; loaded = true
    }
    LaunchedEffect(me.id) { load() }
    if (!loaded) { Loading(Modifier.fillMaxWidth().height(120.dp)); return }
    VerificationBody(
        me.active.displayName, verified, me.active.isPage, latest, onCancel = { cancelling = true },
        onBlue = { kind, note, link -> Repo.requestVerification(kind, note, link); AppState.toast("Request sent"); load() },
        onId = { pictures -> Repo.requestIdBadge(me.id, pictures); AppState.toast("Request sent"); load() },
        username = me.active.username, avatar = me.active.avatarUrl, removedForSure = checked,
    )
    if (cancelling) ConfirmDialog("Take back your request?", if (latest?.kind == "identity") "The ID you sent is deleted now." else "You can apply again any time.", "Take back", onConfirm = {
        cancelling = false
        scope.launch {
            attempt { Repo.cancelVerification(me.id) }.onSuccess { AppState.toast("Request taken back") }.onFailure { AppState.toast(Errors.message(it)) }
            load()
        }
    }, onDismiss = { cancelling = false })
}

@Composable
internal fun VerificationBody(
    name: String, verified: String?, isPage: Boolean, latest: VerificationRequest?, onCancel: () -> Unit,
    onBlue: suspend (kind: String, note: String, link: String) -> Unit, onId: suspend (List<ByteArray>) -> Unit, startWith: String? = null,
    username: String = "", avatar: String? = null, removedForSure: Boolean = false,
) {
    val pending = latest?.status == "pending"
    var asking by remember { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(startWith) }
    if (verified != null) SettingsCard {
        ItemRow("$name is verified", if (verified == "identity") "ID verified. You proved who you are with an official ID." else verifiedLabel(verified),
            leading = { NameBadges(verified, size = 22.dp) })
        if (verified == "identity" && !pending && !asking) ItemRow("Known for what you do?", "Apply for a tick that shows it", PorchIcons.Verified, onClick = { asking = true; kind = null })
    }
    if (pending) {
        SettingsCard(footer = if (latest.kind == "identity") "Your ID is deleted before the answer is given. You get a notification with the answer." else TEAM_NOTE) {
            ItemRow("Waiting for review", "${badgeName(latest.kind)} · sent ${dateText(latest.createdAt)}", PorchIcons.Clock)
            ItemRow("Take back the request", icon = PorchIcons.Undo, onClick = onCancel)
        }
        return
    }
    if (verified != null && !asking) return
    if (verified == null) when (latest?.status) {
        "declined" -> SettingsCard {
            ItemRow("Your last request was declined", listOfNotNull("${badgeName(latest.kind)} · sent ${dateText(latest.createdAt)}",
                latest.declineReason.takeIf { it.isNotBlank() }?.let { "Reason: $it" }).joinToString("\n"), PorchIcons.Info)
        }
        "approved" -> if (removedForSure) SettingsCard { ItemRow("Your tick was removed", "You can apply again below.", PorchIcons.Info) }
    }
    val canId = !isPage && verified != "identity"
    val link = LINK_BADGES.firstOrNull { it.key == kind }
    val chosen = link != null || kind == "identity" && canId
    if (chosen) SettingsCard("Your tick") {
        // Only the picked one, so what to fill in is right below it.
        ItemRow(link?.title ?: "It's really me", link?.what ?: "Prove who you are with an official ID.", leading = { NameBadges(kind, size = 22.dp) })
        ItemRow("Pick another tick", icon = PorchIcons.Undo, onClick = { kind = null })
    }
    if (canId && !chosen) SettingsCard("For everyone") { KindRow("identity", "It's really me", "Prove who you are with an official ID.", kind) { kind = it } }
    if (!chosen) SettingsCard("Known for what you do") { LINK_BADGES.filter { it.key != "person" || !isPage }.forEach { b -> KindRow(b.key, b.title, b.what, kind) { kind = it } } }
    if (chosen) ProfilePreview(name, username, avatar, kind!!)
    if (link != null) BlueForm(link, onBlue) else if (kind == "identity" && canId) IdForm(onId)
}

/** The badges you ask for with a link. The website has the same list (`LINK_KINDS` in verification.js). */
internal class LinkBadge(val key: String, val title: String, val what: String, val question: String)
internal val LINK_BADGES = listOf(
    LinkBadge("person", "Known for your work", "A founder, teacher, developer, doctor, artist or anyone whose work we can check.", "Who are you, and what do you do?"),
    LinkBadge("creator", "Creator", "You make videos, art, music or other things people follow.", "What do you make?"),
    LinkBadge("figure", "Public figure", "Artist, athlete, writer, journalist or another well-known person.", "Who are you, and what are you known for?"),
    LinkBadge("business", "Business", "A real shop or company.", "What is your business?"),
    LinkBadge("media", "News or media", "A newspaper, TV or radio channel, or news site.", "What do you publish?"),
    LinkBadge("organization", "Organization", "A charity, school, club or community group.", "What does your organization do?"),
    LinkBadge("government", "Government", "A government office, or someone who speaks for one.", "Which office, and what is your role?"),
)
private const val TEAM_NOTE = "Someone from the Porch team may message you here on Porch to talk about it. They never ask for a password, code, money or your ID in a chat. You get a notification with the answer."

/** How the top of your profile will look with the tick. */
@Composable
internal fun ProfilePreview(name: String, username: String, avatar: String?, kind: String) = SettingsCard("How your profile will look") {
    Row(Modifier.fillMaxWidth().padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
        Avatar(avatar, name, 64.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                NameBadges(kind, size = 20.dp)
            }
            Text(listOf("@$username".takeIf { username.isNotEmpty() }, verifiedWords(kind)).filterNotNull().joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun KindRow(key: String, title: String, text: String, chosen: String?, onPick: (String) -> Unit) {
    ItemRow(title, text, leading = { NameBadges(key, size = 22.dp) }, trailing = { androidx.compose.material3.RadioButton(chosen == key, null) },
        modifier = Modifier.selectable(chosen == key, role = Role.RadioButton) { onPick(key) })
}

@Composable
private fun BlueForm(badge: LinkBadge, onSend: suspend (String, String, String) -> Unit) {
    val scope = rememberCoroutineScope()
    var note by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    SettingsCard("Tell us more", footer = TEAM_NOTE) {
        CardForm {
            OutlinedTextField(note, { note = it.take(500) }, label = { Text(badge.question) }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(link, { link = it.trim().take(300) }, label = { Text("Link to your official page") }, supportingText = { Text(if (badge.key == "government") "The office's own website or official page" else "Your page, channel or website, or your Porch profile if you're known here") }, placeholder = { Text("https://") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            BusyButton("Send request", busy, enabled = note.isNotBlank() && link.isNotBlank(), onClick = {
                busy = true; error = null
                scope.launch { attempt { onSend(badge.key, note.trim(), link) }.onFailure { error = Errors.message(it) }; busy = false }
            })
        }
    }
}

@Composable
private fun IdForm(onSend: suspend (List<ByteArray>) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var front by remember { mutableStateOf<ByteArray?>(null) }
    var back by remember { mutableStateOf<ByteArray?>(null) }
    var side by remember { mutableStateOf(0) }
    var agreed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val got = runCatching { withContext(Dispatchers.IO) { readPhoto(context, uri, 2000) } }.getOrNull()
            if (got == null || got.second) error = "That photo can't be used. Please pick another."
            else { error = null; if (side == 0) front = got.first else back = got.first }
        }
    }
    fun choose(n: Int) { side = n; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    SettingsCard("Your ID", footer = "Never send your ID in a chat or by email. Porch only asks for it here.") {
        CardForm {
            Text("Add a clear photo of your NID, passport, driving licence, birth certificate or student ID. The name should match your profile.", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                IdSide("Front", null, front, !busy, Modifier.weight(1f), { choose(0) }) { front = null }
                IdSide("Back", "if it has one", back, !busy, Modifier.weight(1f), { choose(1) }) { back = null }
            }
            Promise(PorchIcons.Lock, "Only the owner of Porch can open it, with a security code, and each time is recorded.")
            Promise(PorchIcons.Trash, "It's deleted before we answer. We keep only that you were checked.")
            Promise(PorchIcons.Info, "You can cover the ID number. We need your photo and name.")
            Row(Modifier.fillMaxWidth().toggleable(agreed, role = Role.Checkbox) { agreed = it }.padding(vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(agreed, null)
                Spacer(Modifier.width(Space.sm))
                Text("This is my own ID, and Porch may look at it to check who I am.", style = MaterialTheme.typography.bodyMedium)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            BusyButton("Send for checking", busy, enabled = front != null && agreed, onClick = {
                busy = true; error = null
                scope.launch { attempt { onSend(listOfNotNull(front, back)) }.onFailure { error = Errors.message(it) }; busy = false }
            })
        }
    }
}

@Composable
private fun Promise(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row {
        Icon(icon, null, Modifier.padding(top = 1.dp).width(18.dp).height(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(Space.sm))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun IdSide(title: String, hint: String?, picture: ByteArray?, enabled: Boolean, modifier: Modifier, onPick: () -> Unit, onRemove: () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick = onPick, enabled = enabled, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth().aspectRatio(1.5f)) {
            if (picture != null) IdPicture(picture, title, Modifier.fillMaxSize())
            else Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Icon(PorchIcons.Camera, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(title, style = MaterialTheme.typography.labelLarge)
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (picture != null) TextButton(enabled = enabled, onClick = onRemove) { Text("Remove") }
    }
}

@Composable
private fun IdPicture(bytes: ByteArray, title: String, modifier: Modifier, own: Boolean = false) {
    val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
    if (bitmap != null) Image(bitmap, title, if (own) modifier.aspectRatio(bitmap.width / bitmap.height.toFloat()) else modifier, contentScale = ContentScale.Fit)
}

// ------------------------------------------------------------------ staff: requests, and everyone with a badge

@Composable
internal fun VerificationTab(onOpenProfile: (String) -> Unit) {
    var part by rememberSaveable { mutableStateOf(0) }
    PillTabs(listOf("Requests", "Everyone verified"), part, { part = it })
    if (part == 0) VerificationQueue(onOpenProfile) else Recheck(onOpenProfile)
}

@Composable
private fun VerificationQueue(onOpenProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val owner = AppState.me?.staffRole == "owner"
    var rows by remember { mutableStateOf(StaffCache.verification) }
    var reload by remember { mutableStateOf(0) }
    var declining by remember { mutableStateOf<VerifyQueueItem?>(null) }
    var opening by remember { mutableStateOf<VerifyQueueItem?>(null) }
    var writing by remember { mutableStateOf<VerifyQueueItem?>(null) }
    val asPorch = AppState.me?.can("notice.send") == true
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        attempt { Repo.verificationQueue() }
            .onSuccess { rows = it; StaffCache.verification = it }
            .onFailure { if (rows == null) rows = emptyList(); AppState.toast(Errors.message(it)) }
    }
    LaunchedEffect(owner) { if (owner) attempt { Repo.deleteLeftoverIds() } }
    fun review(r: VerifyQueueItem, approve: Boolean, reason: String = "") {
        busy = true
        scope.launch {
            attempt { Repo.reviewVerification(r.id, approve, reason) }
                .onSuccess { AppState.toast(if (approve) "Verified ${r.displayName}" else "Declined"); declining = null; reload++ }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }
    val context = LocalContext.current
    // Talk to them before deciding: opens a chat, like Message on their profile.
    fun message(r: VerifyQueueItem) {
        val me = AppState.me ?: return
        busy = true
        scope.launch {
            attempt { com.porch.app.ui.chats.ChatCache.withPerson(me.id, com.porch.app.ui.chats.PickedPerson(r.profileId, r.displayName, r.avatarUrl, r.username)) }
                .onSuccess { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("porch://c/$it"), context, com.porch.app.MainActivity::class.java)) }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }
    val list = rows
    when {
        list == null -> Loading(Modifier.fillMaxWidth().height(160.dp))
        list.isEmpty() -> Note("No verification requests right now.")
        else -> list.forEach { r -> RequestCard(r, owner, busy, { onOpenProfile(r.username) }, { review(r, true) }, { declining = r }, { opening = r }, { message(r) }, onAsPorch = if (asPorch) ({ writing = r }) else null) }
    }
    declining?.let { r -> ReasonDialog("Decline ${r.displayName}?", "They'll be told it was declined. A short reason helps them try again.", "Decline", busy, { declining = null }) { review(r, false, it) } }
    writing?.let { r -> MessageAsPorch(r.profileId, r.displayName, r.username, badge = true) { writing = null } }
    opening?.let { r -> IdCheck(r, onClose = { opening = null }, onDone = { opening = null; reload++ }) }
}

@Composable
internal fun RequestCard(r: VerifyQueueItem, owner: Boolean, busy: Boolean, onProfile: () -> Unit, onApprove: () -> Unit, onDecline: () -> Unit, onOpenId: () -> Unit, onMessage: () -> Unit = {}, onAsPorch: (() -> Unit)? = null) {
    StaffCard {
        PersonLine(r.avatarUrl, r.displayName, null, "@${r.username} · ${wants(r.kind)} · ${timeAgo(r.createdAt)}", onProfile)
        Soft("${r.followers} followers · ${r.posts} posts · joined ${dateText(r.profileCreatedAt)}" + (if (r.previousDeclines > 0) " · declined ${r.previousDeclines}× before" else ""))
        if (r.kind == "person") Soft("Asked before the ID tick existed. Approve only if they fit the blue tick.")
        Said(r.note, r.link)
        if (r.isMine) Text(if (owner) "This is your own request." else "This is your own request. Another staff member has to review it.", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = Space.xs))
        when {
            r.isMine && !owner -> Unit
            r.kind == "government" && !owner -> Soft("Only the owner can decide about a government tick.")
            r.kind != "identity" -> Buttons {
                Button(enabled = !busy, onClick = onApprove, contentPadding = Slim) { Text("Approve") }
                if (!r.isMine && !r.isPage) OutlinedButton(enabled = !busy, onClick = onMessage, contentPadding = Slim) { Text("Message") }
                OutlinedButton(enabled = !busy, onClick = onDecline, contentPadding = Slim) { Text("Decline") }
                if (!r.isMine && onAsPorch != null) OutlinedButton(enabled = !busy, onClick = onAsPorch, contentPadding = Slim) { Text("Message as Porch") }
            }
            owner -> { Soft("Opening it needs a code from your authenticator app and is recorded."); Buttons { Button(onClick = onOpenId) { Text("Open the ID") } } }
            else -> Soft("They sent an official ID. Only the owner can open it and decide.")
        }
    }
}

/** The owner looks at an ID: a code first, then the pictures, then a decision. The pictures are deleted before the decision is saved. No screenshots here. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IdCheck(r: VerifyQueueItem, onClose: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pictures by remember { mutableStateOf<List<Pair<String, ByteArray>>?>(null) }
    var code by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var declining by remember { mutableStateOf(false) }
    suspend fun open() {
        busy = true
        attempt { Repo.openIds(r.id) }.onSuccess { pictures = it; code = false }.onFailure {
            if ("recent_verification_required" in it.message.orEmpty()) code = true else { AppState.toast(Errors.message(it)); onClose() }
        }
        busy = false
    }
    fun decide(approve: Boolean, reason: String = "") {
        busy = true
        scope.launch {
            attempt { Repo.deleteIds(pictures.orEmpty().map { it.first }); Repo.reviewVerification(r.id, approve, reason) }
                .onSuccess { AppState.toast(if (approve) "${r.displayName} has the ID tick" else "Declined"); onDone() }
                .onFailure {
                    AppState.toast(Errors.message(it)); declining = false
                    if (listOf("id_not_deleted", "id_not_opened").any { w -> w in it.message.orEmpty() }) { pictures = null; code = true } // the ten minutes are over
                }
            busy = false
        }
    }
    LaunchedEffect(Unit) { open() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        com.porch.app.ui.components.MessagesHere()
        Scaffold(topBar = {
            TopAppBar(navigationIcon = { IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Close") } }, title = { Text("Check ID", maxLines = 1) })
        }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                val shown = pictures
                when {
                    code -> TwoStepCheck("Opening someone's ID needs a code from an authenticator app (like Google Authenticator). It stays open for ten minutes.") { scope.launch { open() } }
                    shown == null -> Loading()
                    else -> IdLook(r, shown.map { it.second }, busy, { decide(true) }, { declining = true })
                }
            }
        }
        if (declining) ReasonDialog("Decline ${r.displayName}?", "The pictures are deleted now. They'll be told it was declined. A short reason helps them try again.", "Decline", busy, { declining = false }) { decide(false, it) }
    }
}

@Composable
internal fun IdLook(r: VerifyQueueItem, pictures: List<ByteArray>, busy: Boolean, onApprove: () -> Unit, onDecline: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
        PersonLine(r.avatarUrl, r.displayName, null, "@${r.username}") {}
        if (pictures.isEmpty()) Text("The pictures are gone. Decline, and ask them to send the ID again.", color = MaterialTheme.colorScheme.error)
        pictures.forEachIndexed { i, p ->
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainer) { IdPicture(p, if (i == 0) "Front" else "Back", Modifier.fillMaxWidth(), own = true) }
        }
        Text("Does the photo look like them, and does the name match \"${r.displayName}\"? The pictures are deleted when you decide.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BusyButton("Give ID tick", busy, enabled = pictures.isNotEmpty(), onClick = onApprove)
        OutlinedButton(enabled = !busy, onClick = onDecline, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Decline") }
    }
}

@Composable
private fun Recheck(onOpenProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(StaffCache.badges) }
    var all by rememberSaveable { mutableStateOf(true) }   // everyone who has one (the owner's wish)
    var removing by remember { mutableStateOf<VerifiedProfile?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    fun put(list: List<VerifiedProfile>) { rows = list; StaffCache.badges = list }
    LaunchedEffect(Unit) { attempt { Repo.verifiedList() }.onSuccess { put(it) }.onFailure { if (rows == null) rows = emptyList(); AppState.toast(Errors.message(it)) } }
    fun decide(p: VerifiedProfile, keep: Boolean, reason: String = "") {
        busy = p.id
        scope.launch {
            attempt { Repo.recheckVerified(p.id, keep, reason) }.onSuccess {
                put(if (keep) rows.orEmpty().map { x -> if (x.id == p.id) x.copy(checkedAt = java.time.Instant.now().toString(), oldName = null) else x } else rows.orEmpty().filter { x -> x.id != p.id })
                AppState.toast(if (keep) "Kept" else "Badge removed"); removing = null
            }.onFailure { AppState.toast(Errors.message(it)) }
            busy = null
        }
    }
    val list = rows ?: run { Loading(Modifier.fillMaxWidth().height(160.dp)); return }
    RecheckBody(list, all, busy, AppState.me?.staffRole == "owner", { all = !all }, onOpenProfile, { decide(it, true) }, { removing = it })
    removing?.let { p -> ReasonDialog("Remove ${p.displayName}'s tick?", "They get a notice and can apply again. You can add a reason.", "Remove tick", busy != null, { removing = null }) { decide(p, false, it) } }
}

@Composable
internal fun RecheckBody(rows: List<VerifiedProfile>, all: Boolean, busy: String?, owner: Boolean, onAll: () -> Unit, onOpenProfile: (String) -> Unit, onKeep: (VerifiedProfile) -> Unit, onRemove: (VerifiedProfile) -> Unit) {
    val left = rows.filter { it.checkedAt == null }
    Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Text("${rows.size} verified" + if (left.isEmpty()) "" else " · ${left.size} to check", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (left.isNotEmpty() || !all) TextButton(onClick = onAll) { Text(if (all) "Only to check" else "Show all") }
    }
    val list = if (all) rows else left
    if (list.isEmpty()) Note(if (all) "Nobody is verified yet." else "Everyone has been checked.")
    list.forEach { p ->
        StaffCard {
            PersonLine(p.avatarUrl, p.displayName, p.verified, "@${p.username} · ${verifiedWords(p.verified)}") { onOpenProfile(p.username) }
            Soft("${p.followers} followers · ${p.posts} posts")
            p.oldName?.let { Text("Changed their name. It was \"$it\" when checked.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = Space.xs)) }
            Said(p.note.orEmpty(), p.link)
            if (p.note.isNullOrBlank() && p.link.isNullOrBlank() && p.verified != "identity") Soft("Staff gave this tick. There was no request.")
            if (p.isMine && !owner) Soft("This is your own tick. Another staff member has to check it.")
            else Buttons {
                if (p.checkedAt == null) Button(enabled = busy != p.id, onClick = { onKeep(p) }) { Text("Keep") }
                OutlinedButton(enabled = busy != p.id, onClick = { onRemove(p) }) { Text("Remove tick", color = MaterialTheme.colorScheme.error) }
                p.checkedAt?.let { Text("Checked ${timeAgo(it)}", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

// ------------------------------------------------------------------ small parts

private fun badgeName(kind: String) = if (kind == "identity") "ID tick" else if (kind == "person") "Blue tick" else "${verifiedLabel(kind)} tick"

/** What a request asks for, in words. */
private fun wants(kind: String) = "Wants the ${badgeName(kind).replaceFirstChar { if (kind == "identity") it else it.lowercaseChar() }}"

@Composable
private fun StaffCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs)) {
        Column(Modifier.padding(Space.md), content = content)
    }
}

@Composable
private fun PersonLine(avatar: String?, name: String, verified: String?, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Avatar(avatar, name, 44.dp)
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            NameLine(name, verified)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Soft(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.xs))

@Composable
private fun Said(note: String, link: String?) {
    val context = LocalContext.current
    if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = Space.xs))
    if (!link.isNullOrBlank()) Text(link, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 2.dp).clickable { openLink(context, link) })
}

private fun openLink(context: Context, link: String) {
    if (link.startsWith("https://") || link.startsWith("http://")) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
}

@Composable
private fun Buttons(content: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit) =
    // a button that has no room goes under the others; its word is never broken in two
    androidx.compose.foundation.layout.FlowRow(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm), content = content)

/** Three buttons in one row need less room beside their words. */
private val Slim = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp)

@Composable
private fun ReasonDialog(title: String, text: String, action: String, busy: Boolean, onClose: () -> Unit, onSend: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    PorchDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text(title) },
        text = {
            Column {
                Text(text)
                Spacer(Modifier.height(Space.sm))
                OutlinedTextField(reason, { reason = it.take(300) }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { DialogConfirm(danger = true, enabled = !busy, onClick = { onSend(reason.trim()) }) { Text(action) } },
        dismissButton = { DialogCancel(enabled = !busy, onClick = onClose) { Text("Cancel") } },
    )
}
