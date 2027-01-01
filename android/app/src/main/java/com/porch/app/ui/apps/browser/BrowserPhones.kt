package com.porch.app.ui.apps.browser

import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.ui.apps.MiniApp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.porch.app.data.AppState
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PasswordField
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.SettingsCard
import kotlinx.coroutines.launch

/** The same Browser on all your phones: starting it, bringing it here, turning it off. */
@Composable
internal fun PhonesPage(sync: BrowserSync, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf<String?>(null) }
    fun work(what: suspend () -> Unit) { if (working) return; working = true; wrong = null; scope.launch { try { what() } catch (e: Exception) { wrong = com.porch.app.data.Errors.message(e) } finally { working = false } } }
    LaunchedEffect(Unit) { sync.fetch() }
    val context = LocalContext.current
    var changing by remember { mutableStateOf(false) }
    val check = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) changing = true }
    PhonesBody(sync.stage, working, wrong, onBack,
        onStart = { c -> work { if (sync.begin(c)) AppState.toast("Your Browser is ready for your other phones") else wrong = "Another phone of yours was first. Use the code you chose there." } },
        onJoin = { c -> work { val t = sync.join(c); if (t.ok) { AppState.toast("Your Browser is here"); onBack() } else wrong = triedWords(t, sync.byCode) } },
        onStop = { work { sync.stop() } }, byCode = sync.byCode, changing = changing,
        // a new code opens everything on a new phone, so first the phone's own lock, like for the saved passwords
        onChange = { lockOf(context, "Browser code")?.let { runCatching { check.launch(it) } } ?: AppState.toast("Set a screen lock on this phone first, then you can change the code.") },
        onChanged = { c -> work { if (sync.change(c)) { changing = false; AppState.toast("Your Browser opens with the new code now") } else wrong = "It was turned off on another phone." } })
}

/** Asks for the phone's own lock; null when it has none. */
private fun lockOf(c: Context, title: String) = c.getSystemService(KeyguardManager::class.java)?.takeIf { it.isDeviceSecure }
    ?.let { @Suppress("DEPRECATION") it.createConfirmDeviceCredentialIntent(title, "Show that it's you") }

internal fun triedWords(t: Tried, code: Boolean): String = when {
    t.wait != null -> "Too many wrong codes. Try again in " + (if (t.wait == 1) "a minute." else "${t.wait} minutes.")
    t.left != null -> "That isn't the code. " + (if (t.left == 1) "One more try, then you have to wait an hour." else "${t.left} tries left.")
    else -> if (code) "That isn't the code." else "That isn't the Browser password."
}

@Composable
internal fun PhonesBody(stage: SyncStage, working: Boolean, wrong: String?, onBack: () -> Unit, onStart: (String) -> Unit, onJoin: (String) -> Unit, onStop: () -> Unit,
    byCode: Boolean = true, changing: Boolean = false, onChange: () -> Unit = {}, onChanged: (String) -> Unit = {}) {
    var stopping by remember { mutableStateOf(false) }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    SecretHere()
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
        TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { Text("All your phones", fontWeight = FontWeight.Bold) })
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = Space.xl).padding(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(when (stage) { SyncStage.On -> "This is on"; SyncStage.Elsewhere -> "Bring your Browser here"; else -> "Sign in once, on every phone" }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(when (stage) {
                SyncStage.Elsewhere -> if (byCode) "Type the six digits you chose on your other phone. You need them only this once." else "Type the Browser password you chose on your other phone. You need it only this once."
                SyncStage.On -> "Open the Browser on another phone with this Porch profile and type your " + (if (byCode) "six digits" else "Browser password") + " there once. Then both are the same."
                else -> "Sign in to a site on one phone, and you're signed in on your other phones too. Saved passwords, bookmarks, history, tabs and settings come along."
            }, color = soft)
            when {
                stage == SyncStage.Elsewhere && byCode -> OneCode(working, wrong, "Your Browser code", onJoin)
                stage == SyncStage.Elsewhere -> OldPassword(working, wrong, onJoin)
                stage != SyncStage.On -> NewCode(working, wrong, onStart)
                changing -> NewCode(working, wrong, onChanged)
                else -> {
                    DialogConfirm(onChange, Modifier.fillMaxWidth(), enabled = !working) { Text(if (byCode) "Change the code" else "Use six digits instead") }
                    wrong?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(Space.lg), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Point(PorchIcons.Lock, "Everything is locked on your phone first. Porch never gets your code.")
                if (byCode) Point(PorchIcons.Shield, "After five wrong codes you have to wait an hour.")
                Point(PorchIcons.Alert, "Forgot it? Choose a new one on a phone where your Browser is on. Porch can't tell you what it was.")
                Point(PorchIcons.Globe, "A few sites, like banks, ask again on every new phone. That is their own rule.")
            }
            if (stage == SyncStage.On || stage == SyncStage.Elsewhere) DialogCancel({ stopping = true }, Modifier.fillMaxWidth()) { Text(if (stage == SyncStage.On) "Turn off on all phones" else "I forgot it: start again") }
        }
    }
    if (stopping) PorchSheet(if (stage == SyncStage.On) "Turn it off?" else "Start again?", "What is kept for your phones at Porch is deleted. What is on each phone stays there.", onDismiss = { stopping = false }) { close ->
        Row(Modifier.padding(horizontal = Space.xl), horizontalArrangement = Arrangement.spacedBy(10.dp)) { DialogCancel({ close {} }, Modifier.weight(1f)) { Text("Not now") }; DialogConfirm({ close(onStop) }, Modifier.weight(1f)) { Text(if (stage == SyncStage.On) "Turn off" else "Start again") } }
    }
}

/** A long password from before the six digits. */
@Composable
private fun OldPassword(working: Boolean, wrong: String?, onDone: (String) -> Unit) {
    var words by remember { mutableStateOf("") }
    PasswordField(words, { words = it }, "Browser password", isNew = false)
    wrong?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    DialogConfirm({ onDone(words) }, Modifier.fillMaxWidth(), enabled = !working && words.isNotEmpty()) { Text(if (working) "One moment…" else "Bring it here") }
}

@Composable
private fun SmallLine(words: String, bad: Boolean) = Text(words, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
    color = if (bad) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)

/** The sixth digit sends it: no button to press. */
@Composable
private fun OneCode(working: Boolean, wrong: String?, name: String, onDone: (String) -> Unit) {
    var now by remember { mutableStateOf("") }
    LaunchedEffect(wrong) { if (wrong != null) now = "" }
    CodeBoxes(now, name, wrong != null && now.isEmpty(), !working) { now = it; if (it.length == Locks.DIGITS) onDone(it) }
    SmallLine(if (working) "One moment…" else wrong ?: name, wrong != null && !working)
}

/** Choosing one: six digits, then the same six again. */
@Composable
private fun NewCode(working: Boolean, wrong: String?, onDone: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf("") }
    var why by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(wrong) { if (wrong != null) { first = null; now = ""; why = wrong } }
    CodeBoxes(now, if (first == null) "Choose six digits" else "The same six digits again", why != null && now.isEmpty(), !working) {
        now = it; if (it.isNotEmpty()) why = null
        if (it.length == Locks.DIGITS) when {
            first == null -> { why = weakCode(it); if (why == null) first = it; now = "" }
            first == it -> onDone(it)
            else -> { why = "That wasn't the same. Choose again."; first = null; now = "" }
        }
    }
    SmallLine(if (working) "One moment…" else why ?: if (first == null) "Choose six digits" else "Once more, the same six", why != null && !working)
}

/** Six boxes for the digits, shown as dots. One text field lies under them, so pasting and deleting work as always. */
@Composable
internal fun CodeBoxes(code: String, name: String, bad: Boolean, enabled: Boolean, onCode: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.foundation.text.BasicTextField(code, { t -> onCode(t.filter { it in '0'..'9' }.take(Locks.DIGITS)) }, Modifier.fillMaxWidth().padding(top = 6.dp).semantics { contentDescription = name }, enabled = enabled, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number, imeAction = androidx.compose.ui.text.input.ImeAction.Done),
        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
        decorationBox = { field ->
            Box {
                Box(Modifier.size(1.dp).alpha(0f)) { field() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    repeat(Locks.DIGITS) { i ->
                        val edge = when { bad -> scheme.error; enabled && i == code.length -> scheme.primary; else -> Color.Transparent }
                        Box(Modifier.weight(1f).widthIn(max = 54.dp).height(60.dp).clip(RoundedCornerShape(18.dp)).background(scheme.surfaceContainerHigh).border(2.dp, edge, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                            if (i < code.length) Box(Modifier.size(13.dp).background(scheme.onSurface, CircleShape))
                        }
                    }
                }
            }
        })
}

@Composable
private fun Point(icon: ImageVector, text: String) = Row { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary); Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium) }

/** No pictures of this page: not by the person's thumb, and not in the list of recent apps. */
@Composable
private fun SecretHere() {
    val c = LocalContext.current
    DisposableEffect(c) {
        var at: Context? = c; while (at is android.content.ContextWrapper && at !is Activity) at = at.baseContext
        val w = (at as? Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE); onDispose { w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

/** Offered above the bottom bar while someone stands in a sign-in box. Nothing is filled in before a tap. */
@Composable
internal fun FillBar(logins: List<Login>, onPick: (Login) -> Unit, onClose: () -> Unit) = Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = Space.md), verticalAlignment = Alignment.CenterVertically) {
    Icon(PorchIcons.Lock, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        logins.forEach { l -> Text(l.name.ifEmpty { "Saved password" }, Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable(onClickLabel = "Fill in", role = Role.Button) { onPick(l) }.padding(horizontal = 16.dp, vertical = 11.dp), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
    }
    IconButton(onClick = onClose) { Icon(PorchIcons.Close, "Not now", Modifier.size(20.dp)) }
}

@Composable
internal fun SaveSheet(login: Login, known: Boolean, onDismiss: () -> Unit, onNever: () -> Unit, onSave: (Login) -> Unit) = PorchSheet(if (known) "Change the saved password?" else "Save this password?", login.site, onDismiss = onDismiss) { close ->
    var name by remember { mutableStateOf(login.name) }
    Column(Modifier.padding(horizontal = Space.xl), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(name, { name = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Email or username") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { DialogCancel({ close {} }, Modifier.weight(1f)) { Text("Not now") }; DialogConfirm({ close { onSave(login.copy(name = name.trim())) } }, Modifier.weight(1f)) { Text(if (known) "Change" else "Save") } }
    }
    if (!known) ItemRow("Never for this site", icon = PorchIcons.Hide, arrow = false) { close(onNever) }
}

/** The saved passwords. Seeing or copying one needs the phone's own lock. */
@Composable
internal fun PasswordsPage(vault: BrowserVault, onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    var opened by remember { mutableStateOf<Login?>(null) }
    var asking by remember { mutableStateOf<Login?>(null) }
    var until by remember { mutableStateOf(0L) }
    val check = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) { until = android.os.SystemClock.elapsedRealtime() + 60_000; opened = asking }; asking = null }
    SecretHere()
    PasswordsBody(vault.kept, onBack, onOpen = { l ->
        if (android.os.SystemClock.elapsedRealtime() < until) opened = l
        else {
            val i = lockOf(context, "Saved passwords")
            if (i == null) AppState.toast("Set a screen lock on this phone first, then you can see your passwords.") else { asking = l; runCatching { check.launch(i) } }
        }
    }, onAsk = { site -> vault.change { it.copy(never = it.never - site) }; onChanged() })
    opened?.let { l -> PorchSheet(l.site, l.name.ifEmpty { null }, onDismiss = { opened = null }) { close ->
        Text(l.password, Modifier.padding(horizontal = Space.xl, vertical = Space.sm), style = MaterialTheme.typography.titleLarge, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        ItemRow("Copy password", icon = PorchIcons.Copy, arrow = false) { close {
            context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Password", l.password).apply {
                description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } }) } }
        ItemRow("Delete", icon = PorchIcons.Trash, danger = true) { close { vault.change { it.copy(logins = it.logins - l) }; onChanged(); AppState.toast("Deleted", "Undo") { vault.change { it.copy(logins = it.logins + l) }; onChanged() } } }
    } }
}

@Composable
internal fun PasswordsBody(kept: VaultKept, onBack: () -> Unit, onOpen: (Login) -> Unit, onAsk: (String) -> Unit) = Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).navigationBarsPadding()) {
    TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { Text("Saved passwords", fontWeight = FontWeight.Bold) })
    LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
        if (kept.logins.isEmpty()) item { Text("When you sign in to a site, Porch asks whether to save the password. Saved ones stand here.", Modifier.padding(Space.xl), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(kept.logins.sortedBy { it.site }) { l -> PageRow(l.site, l.name.ifEmpty { "Password only" }, null, letter = Mark("https://${l.site}/", l.site)) { onOpen(l) } }
        if (kept.never.isNotEmpty()) item { com.porch.app.ui.components.SheetHeading("Never asked for") }
        items(kept.never) { s -> PageRow(s, "Tap to be asked again", PorchIcons.Hide) { onAsk(s) } }
    }
}
