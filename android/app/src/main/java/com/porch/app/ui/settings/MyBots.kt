package com.porch.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.BotKey
import com.porch.app.data.Errors
import com.porch.app.data.OwnBot
import com.porch.app.data.OwnBots
import com.porch.app.data.attempt
import com.porch.app.ui.components.*
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → Developer: make a bot, its key, its profile and what it may do. */
@Composable
internal fun MyBots() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    var bots by remember { mutableStateOf<List<OwnBot>?>(null) }
    var room by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf<BotKey?>(null) }
    var open by remember { mutableStateOf<OwnBot?>(null) }
    var editing by remember { mutableStateOf<OwnBot?>(null) }
    LaunchedEffect(tick) {
        val (mine, left) = com.porch.app.data.together({ attempt { OwnBots.mine(me.accountId) } }, { OwnBots.room() })
        mine.onSuccess { bots = it; room = left; problem = null }.onFailure { problem = Errors.message(it) }
    }

    SettingsCard("Your bots") {
        fun page(name: String) { runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("${BuildConfig.SITE_URL}/bots/$name"))) } }
        ItemRow("Guide and bot kit", "Step by step, on a phone or a computer", PorchIcons.Bot) { page("index.html") }
        ItemRow("Porch Bot API", "Everything a bot can ask Porch to do", PorchIcons.Code) { page("api.html") }
        bots?.forEach { b -> BotLine(b) { open = b } }
        if (bots != null && room != 0) ItemRow("Make a new bot", icon = PorchIcons.Plus, onClick = { creating = true })
    }
    problem?.let { RetryNote(it) { tick++ } }
    if (creating) NewBot(onDismiss = { creating = false }) { creating = false; key = it; tick++ }
    open?.let { b -> BotSheet(b, onDismiss = { open = null }, onEdit = { editing = b }, onNewKey = {
        // finished even when this page is closed meanwhile: the old key is dead by then
        AppState.finish { attempt { OwnBots.newKey(b) }.onSuccess { key = it }.onFailure { AppState.toast(OwnBots.problem(it)) } }
    }, onChanged = { tick++ }) }
    editing?.let { b -> EditBot(b, onDismiss = { editing = null }) { editing = null; tick++ } }
    key?.let { k -> KeyDialog(k) { key = null } }
}

@Composable
internal fun BotLine(b: OwnBot, onClick: () -> Unit) = ItemRow(
    b.profile?.name ?: "Bot", if (b.paused()) "Paused by Porch: ${b.pauseReason}" else "@${b.profile?.username}",
    leading = { Avatar(b.profile?.avatar, b.profile?.name ?: "Bot", 40.dp) }, onClick = onClick,
)

@Composable
private fun NewBot(onDismiss: () -> Unit, onMade: (BotKey) -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    PorchDialog(
        onDismissRequest = { if (!busy) onDismiss() }, title = { Text("Make a new bot") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(username, { username = cleanUsername(it); error = null }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true,
                    supportingText = { Text("It ends in \"bot\", like weather_bot") }, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            DialogConfirm(enabled = !busy && name.isNotBlank() && OwnBots.goodName(username), onClick = {
                busy = true
                scope.launch { attempt { OwnBots.create(username, name.trim()) }.onSuccess(onMade).onFailure { error = OwnBots.problem(it) }; busy = false }
            }) { Text("Create") }
        },
        dismissButton = { DialogCancel(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

/** The key is shown this once, so a tap beside the dialog doesn't close it. */
@Composable
internal fun KeyDialog(k: BotKey, onDone: () -> Unit) {
    val context = LocalContext.current
    PorchDialog(
        onDismissRequest = {}, title = { Text("Secret key for @${k.username}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
                SelectionContainer {
                    Text(k.key, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)).padding(Space.md))
                }
                Text("Copy it now: it is shown only once. Anyone with this key can control your bot.")
            }
        },
        confirmButton = { DialogConfirm(onClick = { copySecret(context, k.key); AppState.toast("Copied") }) { Text("Copy") } },
        dismissButton = { DialogCancel(onClick = onDone) { Text("Done") } },
    )
}

/** Marked as secret, so the phone doesn't show it in the little picture of what was copied. */
private fun copySecret(context: android.content.Context, words: String) {
    val clip = android.content.ClipData.newPlainText("Porch bot key", words)
    clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    runCatching { (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(clip) }
}

private fun access(state: String) = when (state) { "yes" -> "Allowed"; "requested" -> "Waiting for an answer"; "declined" -> "Declined"; else -> "Not asked yet" }

@Composable
private fun BotSheet(b: OwnBot, onDismiss: () -> Unit, onEdit: () -> Unit, onNewKey: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var renew by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    PorchSheet(b.profile?.name ?: "Bot", note = "@${b.profile?.username}", onDismiss = onDismiss) { close ->
        BotChoices(b, busy, onEdit = { close(onEdit) }, onNewKey = { renew = true }, onAsk = { asking = it }, onDelete = { deleting = true }) { BotApps(b) }
        fun act(work: suspend () -> Unit) { busy = true; scope.launch { attempt { work() }.onSuccess { onChanged(); close {} }.onFailure { AppState.toast(OwnBots.problem(it)) }; busy = false } }
        if (renew) ConfirmDialog("Make a new key?", "The old key stops working at once. Put the new one in your bot, or it can't go on.", "New key",
            onConfirm = { renew = false; close(onNewKey) }, onDismiss = { renew = false })
        if (deleting) TypeToConfirm("Delete @${b.profile?.username}?", "The bot, its chats and its posts are deleted for good. Type the username to confirm.", b.profile?.username.orEmpty(),
            onConfirm = { act { OwnBots.delete(b.id); AppState.toast("Deleted @${b.profile?.username}") } }, onDismiss = { deleting = false })
        asking?.let { what ->
            var why by remember { mutableStateOf("") }
            PorchDialog(onDismissRequest = { asking = null }, title = { Text(if (what == "post") "Ask to post on its profile" else "Ask to read the public feed") },
                text = { OutlinedTextField(why, { why = it.take(300) }, label = { Text("What will your bot do with it?") }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
                confirmButton = { DialogConfirm(enabled = why.isNotBlank(), onClick = { asking = null; act { OwnBots.askFor(b.id, what, why.trim()) } }) { Text("Send") } },
                dismissButton = { DialogCancel(onClick = { asking = null }) { Text("Cancel") } })
        }
    }
}

@Composable
internal fun BotChoices(b: OwnBot, busy: Boolean, onEdit: () -> Unit, onNewKey: () -> Unit, onAsk: (String) -> Unit, onDelete: () -> Unit, apps: @Composable () -> Unit = {}) {
    if (b.paused()) Text("Paused by Porch: ${b.pauseReason}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))
    ItemRow("Edit profile", "Name, bio and photos", PorchIcons.Edit, enabled = !busy, onClick = onEdit)
    ItemRow("New key", "When you lost it, or somebody saw it", PorchIcons.Key, enabled = !busy, onClick = onNewKey)
    for ((what, state) in listOf("post" to b.canPost, "read" to b.canRead)) {
        val can = state == "no" || state == "declined"
        ItemRow(if (what == "post") "Post on its profile" else "Read the public feed", if (can) "${access(state)}. Tap to ask" else access(state),
            if (what == "post") PorchIcons.Plus else PorchIcons.Globe, enabled = !busy, arrow = can, onClick = { if (can) onAsk(what) })
    }
    apps()
    ItemRow("Delete this bot", icon = PorchIcons.Trash, danger = true, enabled = !busy, arrow = false, onClick = onDelete)
}

/** Your own apps a bot can use, each only when you say so. */
@Composable
private fun BotApps(b: OwnBot) {
    var on by remember(b.id) { mutableStateOf<Set<String>?>(null) }
    var ask by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(b.id) { on = OwnBots.apps(b.id) }
    fun set(app: String, yes: Boolean) {
        val before = on ?: return
        on = if (yes) before + app else before - app
        AppState.finish { attempt { OwnBots.letUse(b.id, app, yes) }.onFailure { on = (on ?: before).let { now -> if (yes) now - app else now + app }; AppState.toast(Errors.message(it)) } }
    }
    on?.let { BotAppSwitches(it) { app, yes -> if (yes) ask = app else set(app, false) } }
    ask?.let { app ->
        val name = BOT_APPS.first { it.first == app }.second
        val who = b.profile?.name ?: "your bot"; val care = "goes to where the bot runs, and to its AI if it uses one. So do this only with a bot you trust, and keep its key secret."
        ConfirmDialog(if (app == "voice") "Let $who hear your voice messages?" else "Let $who use your $name?",
            if (app == "voice") "Only the ones you send in your own chat with it, or in a group as an answer to one of its messages. Never anybody else's. The sound $care" else "It can read your $name and add to it, but never delete anything. What it reads $care",
            "Allow", danger = false, onConfirm = { ask = null; set(app, true) }, onDismiss = { ask = null })
    }
}

internal val BOT_APPS = listOf(Triple("notes", "Notes", PorchIcons.Note), Triple("tasks", "Tasks", PorchIcons.Done), Triple("calendar", "Calendar", PorchIcons.Calendar), Triple("wallet", "Wallet", PorchIcons.Wallet), Triple("voice", "Voice messages", PorchIcons.Mic))

@Composable
internal fun BotAppSwitches(on: Set<String>, onSet: (String, Boolean) -> Unit) {
    Text("May use your own", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg).padding(top = Space.md, bottom = Space.xs))
    for ((key, name, icon) in BOT_APPS) ToggleRow(name, key in on, icon = icon) { onSet(key, it) }
}

@Composable
private fun EditBot(b: OwnBot, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(b.profile?.name.orEmpty()) }
    var bio by remember { mutableStateOf(b.profile?.bio.orEmpty()) }
    var avatar by remember { mutableStateOf<Uri?>(null) }
    var cover by remember { mutableStateOf<Uri?>(null) }
    var cropping by remember { mutableStateOf<Pair<Uri, Boolean>?>(null) }   // the picture, and whether it is the cover
    var busy by remember { mutableStateOf(false) }
    val sent = remember { java.util.concurrent.ConcurrentHashMap<Uri, String>() }   // uploaded already: trying again doesn't send a picture twice
    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> cropping = u to false } }
    val pickCover = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let { u -> cropping = u to true } }
    val image = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    PorchSheet("Edit profile", note = "@${b.profile?.username}", onDismiss = onDismiss) { close ->
        Column(Modifier.padding(horizontal = Space.lg).padding(bottom = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.md)) {
            (cover ?: b.profile?.cover?.let(com.porch.app.data.CoverPlace::plain))?.let {
                AsyncImage(it, "Cover", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(COVER_RATIO).clip(RoundedCornerShape(14.dp)))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Avatar(avatar?.toString() ?: b.profile?.avatar, name.ifEmpty { "Bot" }, 56.dp)
                OutlinedButton(onClick = { pickAvatar.launch(image) }, enabled = !busy) { Text("Photo") }
                OutlinedButton(onClick = { pickCover.launch(image) }, enabled = !busy) { Text("Cover") }
            }
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(bio, { bio = it.take(160) }, label = { Text("Bio") }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Say what it does and who made it") })
            BusyButton("Save", busy, enabled = name.isNotBlank(), onClick = {
                busy = true
                AppState.finish {   // goes on when the sheet is pulled away
                    attempt {
                        suspend fun up(u: Uri?, size: Int): String? = u?.let { sent[it] ?: OwnBots.upload(b.id, withContext(Dispatchers.IO) { readPhoto(context, it, size).first }).also { at -> sent[it] = at } }
                        OwnBots.save(b.id, name.trim(), bio.trim(), up(avatar, 512), up(cover, 1200))
                    }.onSuccess { AppState.toast("Saved"); close(onSaved) }.onFailure { AppState.toast(OwnBots.problem(it)) }
                    busy = false
                }
            })
        }
    }
    cropping?.let { (u, isCover) ->
        PhotoCropDialog(u, cover = isCover, onDone = { if (isCover) cover = it else avatar = it; cropping = null }, onCancel = { cropping = null })
    }
}
