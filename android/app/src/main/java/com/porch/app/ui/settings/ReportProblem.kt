package com.porch.app.ui.settings

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Problem
import com.porch.app.data.Problems
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val KINDS = listOf("problem" to "Something is broken", "idea" to "An idea", "other" to "Something else")
private fun kindName(k: String) = when (k) { "problem" -> "Problem"; "idea" -> "Idea"; else -> "Other" }
private fun statusName(s: String) = when (s) { "doing" -> "We're looking into it"; "done" -> "Done"; else -> "Sent" }

/** Settings → Report a problem: words, screenshots, and what you sent before with our answers. */
@Composable
internal fun ReportProblemSection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by rememberSaveable { mutableStateOf("problem") }
    var words by rememberSaveable { mutableStateOf("") }
    var pictures by remember { mutableStateOf<List<ByteArray>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf<List<Problem>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(me.id, reload) { attempt { Problems.mine() }.onSuccess { sent = it } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Problems.PHOTOS)) { uris: List<Uri> ->
        if (uris.isNotEmpty()) scope.launch {
            val got = uris.take(Problems.PHOTOS - pictures.size).mapNotNull { u -> runCatching { withContext(Dispatchers.IO) { readPhoto(context, u, 2000) } }.getOrNull()?.takeIf { !it.second }?.first }
            pictures = pictures + got
            error = if (got.isEmpty()) "Those pictures can't be used. Please pick others." else null
        }
    }
    var crash by remember { mutableStateOf(com.porch.app.CrashLog.waiting(context)) }
    crash?.let { text -> CrashCard(busy) {
        busy = true
        scope.launch {
            com.porch.app.CrashLog.send(context, text).onSuccess { crash = null; reload++; AppState.toast("Thank you! We got it.") }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    } }
    ReportProblemBody(kind, { kind = it }, words, { words = it.take(2000) }, pictures, onAdd = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onRemove = { i -> pictures = pictures.filterIndexed { x, _ -> x != i } }, busy, error, sent) {
        busy = true; error = null
        scope.launch {
            attempt { Problems.send(me.id, kind, words, pictures) }
                .onSuccess { words = ""; pictures = emptyList(); reload++; AppState.toast("Thank you! We got it.") }
                .onFailure { error = Errors.message(it) }
            busy = false
        }
    }
}

/** Porch closed by itself and the details are still on this phone. */
@Composable
internal fun CrashCard(busy: Boolean, onSend: () -> Unit) = SettingsCard {
    CardForm {
        Text("Porch closed unexpectedly", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("The technical details are still on this phone. They only say where the app failed, not your messages.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BusyButton("Send details", busy, onClick = onSend)
    }
}

@Composable
internal fun ReportProblemBody(
    kind: String, onKind: (String) -> Unit, words: String, onWords: (String) -> Unit, pictures: List<ByteArray>, onAdd: () -> Unit, onRemove: (Int) -> Unit,
    busy: Boolean, error: String?, sent: List<Problem>, onSend: () -> Unit,
) {
    PillTabs(KINDS.map { it.second }, KINDS.indexOfFirst { it.first == kind }, { onKind(KINDS[it].first) })
    SettingsCard(footer = "We also get your app version and phone model: ${Problems.device()}.") {
        CardForm {
            OutlinedTextField(words, onWords, placeholder = { Text(if (kind == "idea") "What would make Porch better?" else "What happened, and what were you doing?") },
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp), enabled = !busy)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                pictures.forEachIndexed { i, bytes -> Shot(bytes, Modifier.size(64.dp, 96.dp)) { if (!busy) onRemove(i) } }
                if (pictures.size < Problems.PHOTOS) Box(
                    Modifier.size(64.dp, 96.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(enabled = !busy, onClickLabel = "Add screenshots", onClick = onAdd),
                    contentAlignment = Alignment.Center,
                ) { Icon(PorchIcons.Photo, "Add screenshots", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (pictures.isEmpty()) Text("Screenshots help a lot. Leave out anything private.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            BusyButton("Send", busy, enabled = words.trim().length >= 5, onClick = onSend)
        }
    }
    if (sent.isNotEmpty()) SettingsCard("What you sent") {
        sent.forEach { p ->
            Column(Modifier.fillMaxWidth().padding(Space.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.body, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text("${statusName(p.status)} · ${timeAgo(p.createdAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (p.answer.isNotBlank()) Text("Porch: ${p.answer}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Shot(bytes: ByteArray, modifier: Modifier, onRemove: (() -> Unit)?) {
    val bitmap = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() } ?: return
    Box(modifier.clip(RoundedCornerShape(12.dp))) {
        Image(bitmap, "Screenshot", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (onRemove != null) Box(Modifier.align(Alignment.TopEnd).size(32.dp).clickable(onClickLabel = "Remove", onClick = onRemove).padding(4.dp).background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            Icon(PorchIcons.Close, "Remove", Modifier.size(14.dp), tint = androidx.compose.ui.graphics.Color.White)
        }
    }
}

// ------------------------------------------------------------------ Admin → Problems

@Composable
internal fun ProblemsTab(onOpenProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var part by rememberSaveable { mutableStateOf(0) }
    var rows by com.porch.app.ui.components.rememberLast<List<Problem>?>("staff-problems/$part", null)   // each tab keeps its list: no jump when you go back to it
    var error by remember(part) { mutableStateOf<String?>(null) }
    var end by remember(part) { mutableStateOf(true) }
    var reload by remember { mutableStateOf(0) }
    var deleting by remember { mutableStateOf<Problem?>(null) }
    var busy by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(part, reload) {
        attempt { Problems.forStaff(part == 1) }.onSuccess { rows = it; end = it.size < 40; error = null; if (reload > 0) com.porch.app.data.StaffWaiting.refresh() }.onFailure { error = Errors.message(it) }
    }
    fun act(p: Problem, after: String? = null, what: suspend () -> Unit) {
        if (busy != null) return
        busy = p.id
        scope.launch { attempt { what() }.onSuccess { reload++; after?.let { AppState.toast(it) } }.onFailure { AppState.toast(Errors.message(it)) }; busy = null }
    }
    PillTabs(listOf("Open", "Done"), part, { part = it })
    val list = rows
    if (list == null) { if (error == null) ListLoading() else RetryNote(error!!) { error = null; reload++ } }
    else if (list.isEmpty()) Note(if (part == 0) "Nothing is waiting." else "Nothing here yet.")
    else list.forEach { p ->
        ProblemCard(p, busy == p.id, onOpenProfile, onStatus = { s, answer -> act(p, if (answer.isBlank()) null else "Sent") { Problems.handle(p.id, s, answer) } }, onDelete = { deleting = p })
    }
    if (list != null && !end) TextButton(modifier = Modifier.fillMaxWidth(), onClick = {
        scope.launch { attempt { Problems.forStaff(part == 1, list.last().id) }.onSuccess { rows = list + it; end = it.size < 40 }.onFailure { AppState.toast(Errors.message(it)) } }
    }) { Text("Show older") }
    deleting?.let { p ->
        ConfirmDialog("Delete this report?", "Its screenshots go too. This can't be undone.", "Delete", danger = true,
            onConfirm = { deleting = null; act(p) { Problems.delete(p) } }, onDismiss = { deleting = null })
    }
}

@Composable
internal fun ProblemCard(p: Problem, busy: Boolean, onOpenProfile: (String) -> Unit, onStatus: (String, String) -> Unit, onDelete: () -> Unit) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var answering by rememberSaveable(p.id) { mutableStateOf(false) }
    var answer by rememberSaveable(p.id) { mutableStateOf("") }
    SettingsCard { CardForm {
        Row(Modifier.clickable { p.username?.let(onOpenProfile) }, verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.avatar, p.name.orEmpty(), 40.dp, id = p.profileId)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(p.name.orEmpty(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text("${kindName(p.kind)} · ${timeAgo(p.createdAt)}" + if (p.status == "doing") " · looking into it" else "", style = MaterialTheme.typography.bodySmall, color = quiet)
            }
            PassOn(p)
        }
        ProblemWords(p.body)
        if (p.files.isNotEmpty()) ProblemPictures(p.files)
        if (p.device.isNotBlank()) Text(p.device, style = MaterialTheme.typography.bodySmall, color = quiet)
        if (p.answer.isNotBlank()) Text("Answered: ${p.answer}" + (p.handledBy?.let { " (@$it)" } ?: ""), style = MaterialTheme.typography.bodySmall, color = quiet)
        if (answering) {
            OutlinedTextField(answer, { answer = it.take(1000) }, placeholder = { Text("They see it comes from Porch") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
            BusyButton("Send answer and mark done", busy, enabled = answer.isNotBlank(), onClick = { onStatus("done", answer.trim()) })
        }
        Row {
            TextButton(enabled = !busy, onClick = { answering = !answering }) { Text(if (answering) "Cancel" else "Answer") }
            if (p.status == "new") TextButton(enabled = !busy, onClick = { onStatus("doing", "") }) { Text("Looking into it") }
            if (p.status == "done") TextButton(enabled = !busy, onClick = { onStatus("new", "") }) { Text("Open again") }
            else TextButton(enabled = !busy, onClick = { onStatus("done", "") }) { Text("Done") }
            Spacer(Modifier.weight(1f))
            androidx.compose.material3.IconButton(enabled = !busy, onClick = onDelete) { Icon(PorchIcons.Trash, "Delete", tint = quiet) }
        }
    } }
}

/** Copy it, or send it on to another app: the words and the phone, never who sent it. */
@Composable
private fun PassOn(p: Problem) {
    val context = LocalContext.current
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.material3.IconButton(onClick = {
        context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Porch", com.porch.app.data.problemText(p)))
        if (android.os.Build.VERSION.SDK_INT < 33) AppState.toast("Copied")   // (newer phones say it themselves)
    }) { Icon(PorchIcons.Copy, "Copy", Modifier.size(20.dp), tint = quiet) }
    androidx.compose.material3.IconButton(onClick = {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, com.porch.app.data.problemText(p))
        runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
    }) { Icon(PorchIcons.Share, "Share", Modifier.size(20.dp), tint = quiet) }
}

/** What somebody wrote; of a crash only what went wrong, the lines of code open with a tap. */
@Composable
private fun ProblemWords(body: String) {
    val short = com.porch.app.data.crashInShort(body)
    if (short == null) { Text(body, style = MaterialTheme.typography.bodyMedium); return }
    var open by rememberSaveable(body) { mutableStateOf(false) }
    Text("Porch closed unexpectedly", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    Text(if (open) com.porch.app.data.tidyCrash(body).substringAfter("\n") else short, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { open = !open }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text(if (open) "Hide the details" else "Show the details") }
}

/** Loaded only when asked for; kept in memory only. */
@Composable
private fun ProblemPictures(files: List<String>) {
    var got by remember(files) { mutableStateOf<List<ByteArray>?>(null) }
    var on by remember(files) { mutableStateOf(false) }
    if (!on) { TextButton(onClick = { on = true }) { Text(if (files.size == 1) "See the screenshot" else "See ${files.size} screenshots") }; return }
    LaunchedEffect(files) { attempt { files.map { Problems.picture(it) } }.onSuccess { got = it }.onFailure { on = false; AppState.toast(Errors.message(it)) } }
    val all = got
    if (all == null) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
    else all.forEach { b ->
        val bitmap = remember(b) { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }
        if (bitmap != null) Image(bitmap, "Screenshot", Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth)
    }
}
