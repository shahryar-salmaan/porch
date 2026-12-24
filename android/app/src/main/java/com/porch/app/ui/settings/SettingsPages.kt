package com.porch.app.ui.settings

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import androidx.compose.ui.graphics.drawscope.clipRect
import com.porch.app.ui.components.PorchIcons
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.porch.app.BuildConfig
import com.porch.app.PorchApp
import com.porch.app.data.AppState
import com.porch.app.data.BlockedRow
import com.porch.app.data.BotRow
import com.porch.app.data.DeviceSession
import com.porch.app.data.DeviceSettings
import com.porch.app.data.Errors
import com.porch.app.data.MyPage
import com.porch.app.data.NotificationPrefs
import com.porch.app.data.Repo
import com.porch.app.data.VerificationRequest
import com.porch.app.data.attempt
import com.porch.app.notify.Notifier
import com.porch.app.notify.PushTokens
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.PasswordField
import com.porch.app.ui.components.cleanUsername
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.passwordProblem
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.components.validUsername
import com.porch.app.ui.components.verifiedLabel
import com.porch.app.ui.theme.Space
import com.porch.app.update.UpdateChecker
import com.porch.app.update.UpdateInfo
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import androidx.compose.foundation.selection.selectable

@Composable
internal fun AccountSection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    val saveFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            attempt {
                if (com.porch.app.data.ViewAs.on) error("read_only_view")   // looking, not taking a copy home
                val text = Repo.exportMyData(me.accountId, Repo.currentEmail(), me.profiles.map { it.id })
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("no file")
                }
            }.onSuccess { AppState.toast("Your data is saved") }.onFailure {
                // don't leave an empty or half-written file behind
                runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                AppState.toast(if (com.porch.app.data.ViewAs.on) "This is a read-only view: their data can't be saved." else "Couldn't save your data. Please try again.")
            }
            exporting = false
        }
    }
    var changing by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    SettingsCard("Email", footer = if (changing) "We send a link to both addresses. Open both to finish." else null) {
        ItemRow("Your email", Repo.currentEmail(), PorchIcons.Mail, trailing = {
            TextButton(onClick = { changing = !changing; note = null }) { Text(if (changing) "Cancel" else "Change") }
        })
        if (changing) CardForm {
            OutlinedTextField(email, { email = it.trim() }, label = { Text("New email") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email))
            BusyButton("Change email", busy, enabled = email.contains('@') && email.contains('.'), onClick = {
                busy = true; note = null
                scope.launch {
                    attempt { Repo.changeEmail(email) }
                        .onSuccess { note = "Check both your old and new email to confirm the change."; email = "" }
                        .onFailure { note = Errors.message(it) }
                    busy = false
                }
            })
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
    me.ban?.let {
        SettingsCard("Account status") {
            ItemRow("Your account is restricted" + (it.until?.let { u -> " until ${dateText(u)}" } ?: ""), it.reason.ifBlank { null }, PorchIcons.Alert)
        }
    }
    SettingsCard("Your data", footer = "One file with everything your profiles posted, sent, saved and reacted to, and your follows, stories and settings.") {
        ItemRow("Download my data", icon = PorchIcons.Download, enabled = !exporting, value = if (exporting) "Preparing…" else null,
            onClick = { saveFile.launch("porch-data-${java.time.LocalDate.now()}.json") })
    }
    SettingsCard("Leave") {
        ItemRow("Sign out of this phone", icon = PorchIcons.Leave, arrow = false, onClick = { leaving = true })
        ItemRow("Delete my account", "All your profiles, pages, posts, photos and messages, for good", PorchIcons.Trash, danger = true, onClick = { deleting = true })
    }
    if (leaving) ConfirmDialog("Sign out?", "You'll stop getting notifications on this phone.", "Sign out",
        onConfirm = { leaving = false; AppState.signOut { PushTokens.unregister(context) } }, onDismiss = { leaving = false })
    if (deleting) PorchDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete your account?") },
        text = {
            Column {
                Text("Type DELETE to confirm. Everything will be removed for good.")
                OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = Space.sm))
            }
        },
        confirmButton = {
            DialogConfirm(danger = true, enabled = typed == "DELETE", onClick = {
                deleting = false
                scope.launch {
                    PushTokens.unregister(context)
                    attempt { Repo.deleteMyAccount(me.profiles.map { it.id }) }
                        .onSuccess { AppState.signOut() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            }) { Text("Delete") }
        },
        dismissButton = { DialogCancel(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
internal fun ProfilesSection(onEditProfile: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<MyPage>>(emptyList()) }
    var creating by remember { mutableStateOf<String?>(null) }   // "profile" | "page"
    var managingPage by remember { mutableStateOf<MyPage?>(null) }
    var deletingProfile by remember { mutableStateOf<com.porch.app.data.Profile?>(null) }
    var pagesTick by remember { mutableStateOf(0) }
    fun reloadPages() { pagesTick++ }
    LaunchedEffect(pagesTick) { pages = runCatching { Repo.myPages() }.getOrDefault(emptyList()) }
    SettingsCard {
        ItemRow("Edit ${me.active.displayName}", "Name, username, about and photos", leading = { Avatar(me.active.avatarUrl, me.active.displayName, 44.dp, id = me.active.id) }, onClick = onEditProfile)
    }
    SettingsCard("Your profiles", footer = "Nobody else can see that your profiles belong to the same account.") {
        me.profiles.forEach { p ->
            ItemRow(p.displayName, "@${p.username}" + if (p.isPage) " · Page" else "", leading = { Avatar(p.avatarUrl, p.displayName, 40.dp, id = p.id) },
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (p.id == me.id) Text("In use", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = Space.sm))
                        else TextButton(onClick = { AppState.switchProfile(p.id) }) { Text("Switch") }
                        // an extra profile (not your first one, not the one in use) can be deleted
                        if (!p.isPage && p.id != me.id && p.id != me.profiles.firstOrNull()?.id) {
                            androidx.compose.material3.IconButton(onClick = { deletingProfile = p }) {
                                Icon(PorchIcons.Trash, "Delete @${p.username}", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }, onClick = { onOpenProfile(p.username) })
        }
        ItemRow("Add a profile", icon = PorchIcons.AddPeople, onClick = { creating = "profile" })
    }
    SettingsCard("Pages", footer = "A page is for a shop, a team or a creator. Friends you choose can help run it.") {
        pages.forEach { p ->
            ItemRow(p.displayName, "@${p.username} · " + if (p.role == "owner") "Owner" else "Admin", leading = { Avatar(p.avatarUrl, p.displayName, 40.dp, id = p.id) },
                trailing = { TextButton(onClick = { managingPage = p }) { Text("Admins") } }, onClick = { onOpenProfile(p.username) })
        }
        ItemRow("Create a page", icon = PorchIcons.Flag, onClick = { creating = "page" })
    }
    managingPage?.let { pg -> PageAdminsSheet(pg, onDismiss = { managingPage = null }, onDeleted = { managingPage = null; reloadPages(); AppState.reload() }) }
    deletingProfile?.let { p ->
        TypeToConfirm(
            title = "Delete @${p.username}?",
            text = "Its posts, chats and followers are deleted for good. Type the username to confirm.",
            word = p.username,
            onConfirm = {
                scope.launch {
                    attempt { Repo.deleteProfile(p.id) }
                        .onSuccess { AppState.toast("Deleted @${p.username}"); AppState.reload() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            },
            onDismiss = { deletingProfile = null },
        )
    }
    creating?.let { kind ->
        var username by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        PorchDialog(
            onDismissRequest = { creating = null },
            title = { Text(if (kind == "page") "Create a page" else "Add a profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    OutlinedTextField(name, { name = it.take(50) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(username, { username = cleanUsername(it) }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true,
                        isError = username.isNotEmpty() && !validUsername(username), modifier = Modifier.fillMaxWidth())
                    if (kind == "page") OutlinedTextField(category, { category = it.take(40) }, label = { Text("Category (e.g. Restaurant)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                DialogConfirm(enabled = !busy && name.isNotBlank() && validUsername(username), onClick = {
                    busy = true
                    scope.launch {
                        attempt { if (kind == "page") Repo.createPage(username, name.trim(), category.trim()) else Repo.createProfile(username, name.trim()) }
                            .onSuccess { creating = null; AppState.reload(); AppState.toast("Created @$username") }
                            .onFailure { error = Errors.message(it) }
                        busy = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { DialogCancel(onClick = { creating = null }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun PrivacySection() {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var p by remember { mutableStateOf(me.active) }
    var blocked by remember { mutableStateOf<List<BlockedRow>?>(null) }
    var blockedProblem by remember { mutableStateOf<String?>(null) }
    var blockedTries by remember { mutableIntStateOf(0) }
    LaunchedEffect(me.id, blockedTries) {
        blockedProblem = null
        attempt { Repo.blockedList(me.id) }.onSuccess { blocked = it }.onFailure { blockedProblem = Errors.message(it) }
    }
    fun save(field: String, value: String) {
        scope.launch {
            attempt { Repo.updateProfile(me.id, buildJsonObject { put(field, value) }) }
                .onSuccess {
                    p = when (field) {
                        "message_privacy" -> p.copy(messagePrivacy = value)
                        "follow_privacy" -> p.copy(followPrivacy = value)
                        "friends_list_visibility" -> p.copy(friendsListVisibility = value)
                        "follows_list_visibility" -> p.copy(followsListVisibility = value)
                        "default_audience" -> p.copy(defaultAudience = value)
                        "status" -> p.copy(status = value)
                        else -> p.copy(statusVisibility = value)
                    }
                    AppState.reload()
                    if (field == "status") runCatching { Repo.savePresence(p) }
                }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    fun saveFlag(field: String, value: Boolean) {
        scope.launch {
            attempt { Repo.updateProfile(me.id, buildJsonObject { put(field, value) }) }
                .onSuccess {
                    p = when (field) {
                        "review_tags" -> p.copy(reviewTags = value)
                        "is_private" -> p.copy(isPrivate = value)
                        else -> p.copy(shareTags = value)
                    }
                    AppState.reload()
                }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    val status = if (p.status == "playing") "auto" else p.status
    var sheet by remember { mutableStateOf<String?>(null) }
    val words by com.porch.app.data.MutedWords.words.collectAsState()
    LaunchedEffect(me.id) { com.porch.app.data.MutedWords.load(me.id) }

    if (!p.isPage) SettingsCard {
        if (!p.isBot) ToggleRow("Private profile", p.isPrivate, "Only friends and followers you approve see your posts, stories and details", PorchIcons.Lock) { saveFlag("is_private", it) }
        PickRow("Your status", PorchIcons.Circle, listOf(
            Pick("auto", "Automatic", "Online while you use Porch"),
            Pick("away", "Idle", "You look away from your phone"),
            Pick("dnd", "Do not disturb", "Shows friends you're busy"),
            Pick("invisible", "Invisible", "You look offline to other people"),
        ), status) { save("status", it) }
        // Online status is only ever shown to friends.
        PickRow("Who sees you online", PorchIcons.Eye, listOf(Pick("friends", "Friends"), Pick("nobody", "Nobody")),
            if (p.statusVisibility == "everyone") "friends" else p.statusVisibility) { save("status_visibility", it) }
    }
    SettingsCard("Who can reach you") {
        PickRow("Start a chat with you", PorchIcons.Message, listOf(Pick("everyone", "Everyone"), Pick("friends", "Friends"), Pick("nobody", "Nobody")), p.messagePrivacy,
            "People you already chat with can still write to you.") { save("message_privacy", it) }
        PickRow("Follow you", PorchIcons.AddPeople, listOf(Pick("everyone", "Everyone"), Pick("following", "People I follow"), Pick("friends", "Friends")), p.followPrivacy) { save("follow_privacy", it) }
    }
    val lists = listOf(Pick("everyone", "Everyone", icon = PorchIcons.Globe), Pick("friends", "Friends", icon = PorchIcons.People), Pick("only_me", "Only me", icon = PorchIcons.Lock))
    SettingsCard("Posts and lists") {
        if (!p.isPage) PickRow("New posts", PorchIcons.Compose, listOf(
            Pick("public", "Public", "Anyone on Porch", PorchIcons.Globe), Pick("friends", "Friends", "Only your friends", PorchIcons.People),
            Pick("fof", "Friends of friends", "Your friends and their friends", PorchIcons.AddPeople), Pick("only_me", "Only me", "Nobody else", PorchIcons.Lock),
        ), p.defaultAudience, "Who sees a new post, unless you change it while writing.") { save("default_audience", it) }
        if (!p.isPage) PickRow("Friends list", PorchIcons.People, lists, p.friendsListVisibility, "Who can see who your friends are.") { save("friends_list_visibility", it) }
        PickRow("Followers and following", PorchIcons.PersonCheck, lists, p.followsListVisibility, "Who can see these two lists.") { save("follows_list_visibility", it) }
        if (!p.isPage) ItemRow("Close friends", "They see your Close friends stories", PorchIcons.Star, onClick = { sheet = "close" })
    }
    SettingsCard("Tags") {
        ToggleRow("Review tags first", p.reviewTags, "Tagged posts wait for your yes before they show on your profile", PorchIcons.Tag) { saveFlag("review_tags", it) }
        ToggleRow("Share tagged posts with friends", p.shareTags, "Your friends can see friends-only posts you're tagged in", PorchIcons.Share) { saveFlag("share_tags", it) }
    }
    SettingsCard("What you don't want to see") {
        ItemRow("Muted words", icon = PorchIcons.Mute, value = words.size.takeIf { it > 0 }?.toString() ?: "None", onClick = { sheet = "words" })
        ItemRow("Snoozed people", icon = PorchIcons.Clock, onClick = { sheet = "snoozed" })
        ItemRow("Blocked people", icon = PorchIcons.Block, value = blocked?.let { if (it.isEmpty()) "None" else "${it.size}" }, onClick = { sheet = "blocked" })
    }
    when (sheet) {
        "close" -> com.porch.app.ui.home.CloseFriendsSheet(onDismiss = { sheet = null })
        "words" -> SettingsSheet("Muted words", "Posts and comments with these words are folded away for you. Nobody can see your list.", { sheet = null }) { MutedWordsSettings() }
        "snoozed" -> SettingsSheet("Snoozed people", "Their posts stay out of your feeds for 30 days.", { sheet = null }) { SnoozedList() }
        "blocked" -> SettingsSheet("Blocked people", "They can't see your profile, message you or follow you.", { sheet = null }) {
            when {
                blocked == null && blockedProblem != null -> RetryNote(blockedProblem!!) { blockedTries++ }
                blocked == null -> Loading(Modifier.fillMaxWidth().height(80.dp))
                blocked!!.isEmpty() -> Note("You haven't blocked anyone.")
                else -> Column { blocked!!.forEach { b ->
                    ItemRow(b.profile?.displayName ?: "Someone", leading = { Avatar(b.profile?.avatarUrl, b.profile?.displayName ?: "?", 40.dp) }, trailing = {
                        TextButton(onClick = {
                            scope.launch {
                                attempt { Repo.setBlocked(me.id, b.blocked, false) }
                                    .onSuccess { blocked = blocked!!.filter { it.blocked != b.blocked } }
                                    .onFailure { AppState.toast(Errors.message(it)) }
                            }
                        }) { Text("Unblock") }
                    })
                } }
            }
        }
    }
}

/** People you snoozed in your feeds (database update 087), with the date it ends. */
@Composable
internal fun SnoozedList() {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<kotlinx.serialization.json.JsonObject>?>(null) }
    LaunchedEffect(Unit) { list = runCatching { Repo.snoozed() }.getOrDefault(emptyList()) }
    val rows = list ?: run { Loading(Modifier.fillMaxWidth().height(80.dp)); return }
    if (rows.isEmpty()) { Note("Snooze someone from a post's menu to take a 30-day break from their posts in your feeds."); return }
    Column { rows.forEach { r ->
        val p = r["profile"] as? kotlinx.serialization.json.JsonObject
        fun f(o: kotlinx.serialization.json.JsonObject?, k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content
        val author = f(r, "author") ?: return@forEach
        val until = f(r, "until")?.let { runCatching { java.time.OffsetDateTime.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) }.getOrNull() }
        ItemRow(
            leading = { Avatar(f(p, "avatar_url"), f(p, "display_name") ?: "?", 40.dp) },
            title = f(p, "display_name") ?: "Someone",
            text = until?.let { "Until $it" },
            trailing = {
                TextButton(onClick = {
                    scope.launch {
                        attempt { Repo.snooze(author, false) }
                            .onSuccess { list = rows.filter { f(it, "author") != author } }
                            .onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("End snooze") }
            },
        )
    } }
}

@Composable
internal fun NotificationsSection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var prefs by remember { mutableStateOf<NotificationPrefs?>(null) }
    var allowed by remember { mutableStateOf(Notifier.canNotify(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = Notifier.canNotify(context) }
    LaunchedEffect(me.id) { prefs = runCatching { Repo.notificationPrefs(me.id) }.getOrNull() ?: NotificationPrefs(me.id) }
    fun update(p: NotificationPrefs) {
        val old = prefs
        prefs = p
        scope.launch { attempt { Repo.saveNotificationPrefs(p) }.onFailure { prefs = old; AppState.toast(Errors.message(it)) } }
    }
    // Phones that stop apps to save battery make messages late; ask Android to leave Porch alone.
    var keepRunning by remember { mutableStateOf(com.porch.app.notify.BackgroundRun.allowed(context)) }
    val hasBubbles = Build.VERSION.SDK_INT >= 30
    var bubbles by remember { mutableStateOf(hasBubbles && Notifier.bubblesAllowed(context)) }
    var headsOn by remember { mutableStateOf(com.porch.app.notify.ChatHeads.enabled(context)) }
    var canDraw by remember { mutableStateOf(com.porch.app.notify.ChatHeads.canDraw(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        keepRunning = com.porch.app.notify.BackgroundRun.allowed(context)
        if (hasBubbles) bubbles = Notifier.bubblesAllowed(context)
        canDraw = com.porch.app.notify.ChatHeads.canDraw(context)
        // Came back from Android's settings after allowing it: switch on.
        if (com.porch.app.ui.components.Setup.finishPending(context)) headsOn = true
    }
    fun openAndroid() {
        val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        runCatching { context.startActivity(i) }
    }
    SettingsCard("On this phone",
        footer = if (!PushTokens.available(context)) "This copy of the app was built without push notifications. You'll see new things when you open the app." else null) {
        ItemRow("Notifications", if (allowed) "Sounds and more are in Android's settings" else "Turned off for Porch. Tap to allow them.", if (allowed) PorchIcons.Bell else PorchIcons.BellOff,
            value = if (allowed) "On" else "Off", onClick = ::openAndroid)
        ItemRow("Run in the background", if (keepRunning) null else "Your phone may stop Porch and deliver messages late. Tap to allow it.", PorchIcons.Battery,
            value = if (keepRunning) "On" else "Off", onClick = { com.porch.app.notify.BackgroundRun.ask(context) })
        if (com.porch.app.notify.BackgroundRun.hasAutoStart) ItemRow("Auto-start", "Find Porch in the list and turn it on", PorchIcons.Rocket,
            onClick = { com.porch.app.notify.BackgroundRun.openAutoStart(context) })
    }
    // Floating chat heads, the old Messenger way (works even where Android bubbles don't).
    SettingsCard("Chats that float", footer = "Friends' pictures float over other apps when they message you. Tap to chat in a small window, drag onto the X to close.") {
        ToggleRow("Chat heads", headsOn && canDraw, if (headsOn && !canDraw) "Needs \"Display over other apps\". Tap to allow it." else null, PorchIcons.ChatHeads) { on ->
            if (on && !com.porch.app.notify.ChatHeads.canDraw(context)) com.porch.app.ui.components.Setup.askChatHeads(context)
            else { com.porch.app.notify.ChatHeads.setEnabled(context, on); headsOn = on }
        }
        if (hasBubbles) ItemRow("Android bubbles", if (bubbles) null else "Android's own version. Choose \"All conversations can bubble\".", PorchIcons.Message,
            value = if (bubbles) "On" else "Off", onClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                    .onFailure { openAndroid() }
            })
    }
    val p = prefs ?: run { Loading(Modifier.fillMaxWidth().height(80.dp)); return }
    val on = p.pushEnabled
    SettingsCard(if (me.profiles.size > 1) "Tell ${me.active.displayName} about" else "Tell me about", footer = "These also decide what shows on your notifications page.") {
        ToggleRow("Push notifications", on, "Turn off to stop them all for this profile", PorchIcons.BellRing) { update(p.copy(pushEnabled = it)) }
        ToggleRow("Messages", p.messages, null, PorchIcons.Message, on) { update(p.copy(messages = it)) }
        ToggleRow("Group messages", p.groupMessages, null, PorchIcons.People, on) { update(p.copy(groupMessages = it)) }
        ToggleRow("Friend requests", p.friendRequests, null, PorchIcons.AddPeople, on) { update(p.copy(friendRequests = it)) }
        ToggleRow("New followers", p.follows, null, PorchIcons.PersonCheck, on) { update(p.copy(follows = it)) }
        ToggleRow("Mentions", p.mentions, null, PorchIcons.At, on) { update(p.copy(mentions = it)) }
        ToggleRow("Comments", p.comments, null, PorchIcons.MessageReply, on) { update(p.copy(comments = it)) }
        ToggleRow("Reactions and shares", p.reactions, null, PorchIcons.Heart, on) { update(p.copy(reactions = it)) }
        ToggleRow("Groups, pages and verification", p.account, null, PorchIcons.Verified, on) { update(p.copy(account = it)) }
    }
}

@Composable
internal fun AppearanceSection() {
    val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
    val scope = rememberCoroutineScope()
    SettingsCard("Theme") {
        Row(Modifier.fillMaxWidth().padding(Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            listOf("system" to "Same as phone", "light" to "Light", "dark" to "Dark").forEach { (k, label) ->
                ThemeTile(k, label, settings.theme == k, Modifier.weight(1f)) { scope.launch { PorchApp.settings.setTheme(k) } }
            }
        }
        if (Build.VERSION.SDK_INT >= 31) ToggleRow("Use wallpaper colours", settings.dynamicColor, "Match your phone's colours instead of Porch's", PorchIcons.Palette) {
            scope.launch { PorchApp.settings.setDynamicColor(it) }
        }
    }
    SettingsCard("Mobile data") {
        ToggleRow("Data saver", settings.dataSaver, "On mobile data, feed photos load only when you tap them", PorchIcons.Wifi) {
            scope.launch { PorchApp.settings.setDataSaver(it) }
        }
    }
}

/** A tiny drawing of the app in that theme. "Same as phone" is half light, half dark. */
@Composable
private fun ThemeTile(kind: String, label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val light = androidx.compose.ui.graphics.Color(0xFFF6F6F7) to androidx.compose.ui.graphics.Color(0xFFD9D9DE)
    val dark = androidx.compose.ui.graphics.Color(0xFF121214) to androidx.compose.ui.graphics.Color(0xFF3A3A3F)
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton, onClick = onClick).padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(14.dp))
                .border(if (on) 2.5.dp else 1.dp, if (on) accent else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
        ) {
            fun page(c: Pair<androidx.compose.ui.graphics.Color, androidx.compose.ui.graphics.Color>) {
                fun off(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * size.width, y * size.height)
                fun bar(x: Float, y: Float, w: Float, h: Float) = drawRoundRect(c.second, off(x, y),
                    androidx.compose.ui.geometry.Size(w * size.width, h * size.height), androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
                drawRect(c.first)
                drawCircle(accent, 7.dp.toPx(), off(0.22f, 0.2f))
                bar(0.38f, 0.16f, 0.44f, 0.08f)
                bar(0.13f, 0.36f, 0.74f, 0.3f)
                bar(0.13f, 0.74f, 0.74f, 0.07f)
                bar(0.13f, 0.86f, 0.5f, 0.07f)
            }
            if (kind == "dark") page(dark) else page(light)
            if (kind == "system") clipRect(left = size.width / 2) { page(dark) }
        }
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal),
            color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = Space.sm))
    }
}

/** Like Messenger: choose the emojis in your picker. The first is your quick reaction. Shared with the website. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ReactionsSection() {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    val saved = com.porch.app.data.MyReactions.emojis
    var list by remember { mutableStateOf<List<String>?>(null) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val shown = list ?: saved
    val max = com.porch.app.data.MyReactions.MAX
    val default = com.porch.app.data.MyReactions.DEFAULT

    fun toggle(e: String) {
        list = when {
            e in shown -> if (shown.size > 1) shown - e else shown
            shown.size >= max -> { AppState.toast("You can have up to $max. Remove one first."); shown }
            else -> shown + e
        }
    }
    fun save(next: List<String>) {
        busy = true
        scope.launch {
            runCatching { com.porch.app.data.MyReactions.save(me.id, next) }
                .onSuccess { list = null; AppState.toast("Your reactions are saved") }
                .onFailure { AppState.toast(com.porch.app.data.Errors.message(it)) }
            busy = false
        }
    }

    SettingsCard("Yours", footer = "The first one is your quick reaction: one tap gives it. Tap another to make it the first. The website uses the same ones.") {
        Box(Modifier.padding(vertical = Space.sm)) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        shown.forEachIndexed { i, e ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(16.dp))
                            .background(if (i == 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .then(if (i == 0) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                            .clickable(enabled = i > 0, onClickLabel = "Make this your quick reaction") { list = listOf(e) + (shown - e) },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 28.sp) }
                    if (shown.size > 1) Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp).size(22.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.inverseSurface).clickable(onClickLabel = "Remove $e") { toggle(e) },
                        contentAlignment = Alignment.Center,
                    ) { Icon(PorchIcons.Close, "Remove", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.inverseOnSurface) }
                }
                if (i == 0) Text("Quick", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
        }
    }
    SettingsCard("Add or remove (up to $max)") {
        Column(Modifier.padding(vertical = Space.sm)) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = Space.md),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        com.porch.app.data.MyReactions.CHOICES.forEach { e ->
            val on = e in shown
            Box(
                Modifier.padding(2.dp).size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(onClickLabel = if (on) "Remove $e" else "Add $e") { toggle(e) },
                contentAlignment = Alignment.Center,
            ) { Text(e, fontSize = 24.sp) }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(typed, { typed = it.take(32) }, Modifier.weight(1f), placeholder = { Text("Or type any emoji") }, singleLine = true)
        Spacer(Modifier.width(Space.sm))
        TextButton(enabled = typed.isNotBlank(), onClick = {
            val e = com.porch.app.data.MyReactions.firstEmoji(typed)
            if (e == null) AppState.toast("That is not an emoji.") else { typed = ""; if (e !in shown) toggle(e) }
        }) { Text("Add") }
    }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        OutlinedButton(enabled = !busy && shown != default, onClick = { save(default) }, modifier = Modifier.weight(1f)) { Text("Usual ones") }
        Button(enabled = !busy && list != null && list != saved, onClick = { list?.let(::save) }, modifier = Modifier.weight(1f)) { Text("Save") }
    }
}

@Composable
internal fun SecuritySection() {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var sessions by remember { mutableStateOf<List<DeviceSession>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var sessionsProblem by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refresh) {
        sessionsProblem = null
        attempt { Repo.mySessions() }.onSuccess { sessions = it }.onFailure { sessionsProblem = Errors.message(it) }
    }
    var ending by remember { mutableStateOf(false) }
    SettingsCard("Change password") {
        CardForm {
            val problem = if (password.isEmpty()) null else passwordProblem(password)
            PasswordField(password, { password = it }, "New password", isNew = true, supporting = problem, isError = problem != null)
            PasswordField(confirm, { confirm = it }, "Type it again", isError = confirm.isNotEmpty() && confirm != password,
                supporting = if (confirm.isNotEmpty() && confirm != password) "The passwords don't match." else null)
            BusyButton("Change password", busy, enabled = password.isNotEmpty() && problem == null && confirm == password, onClick = {
                busy = true; note = null
                scope.launch {
                    attempt { Repo.setNewPassword(password) }
                        .onSuccess { note = "Password changed."; password = ""; confirm = "" }
                        .onFailure { note = Errors.message(it) }
                    busy = false
                }
            })
            note?.let { Text(it) }
        }
    }
    val list = sessions
    if (list == null) {
        if (sessionsProblem != null) RetryNote(sessionsProblem!!) { refresh++ } else Loading(Modifier.fillMaxWidth().height(80.dp))
        return
    }
    SettingsCard("Signed-in devices", footer = "Don't know one of these? Sign it out and change your password.") {
        list.forEach { s ->
            ItemRow(deviceName(s.userAgent), if (s.current) "This phone" else "Last active ${timeAgo(s.lastActive ?: s.createdAt)}",
                if (deviceName(s.userAgent).let { "computer" in it || it == "Mac" || it == "Web browser" }) PorchIcons.Computer else PorchIcons.Phone,
                trailing = {
                    if (!s.current) TextButton(onClick = {
                        scope.launch { attempt { Repo.endSession(s.id) }.onSuccess { refresh++ }.onFailure { AppState.toast(Errors.message(it)) } }
                    }) { Text("Sign out") }
                })
        }
        if (list.count { !it.current } > 0) ItemRow("Sign out everywhere else", icon = PorchIcons.Leave, danger = true, onClick = { ending = true })
    }
    if (ending) ConfirmDialog("Sign out everywhere else?", "Every other phone and computer will need your password again.", "Sign out", danger = true, onConfirm = {
        ending = false
        scope.launch { attempt { Repo.signOutOthers() }.onSuccess { AppState.toast("Signed out everywhere else"); refresh++ }.onFailure { AppState.toast(Errors.message(it)) } }
    }, onDismiss = { ending = false })
}

@Composable
internal fun VerificationSection() {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var latest by remember { mutableStateOf<VerificationRequest?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf("person") }
    var note by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun load() { latest = runCatching { Repo.latestVerification(me.id) }.getOrNull(); loaded = true }
    LaunchedEffect(me.id) { load() }
    if (!loaded) { Loading(Modifier.fillMaxWidth().height(120.dp)); return }
    val v = me.active.verified
    if (v != null) {
        SettingsCard { ItemRow("${me.active.displayName} is verified", verifiedLabel(v), PorchIcons.Verified) }
        return
    }
    latest?.let { r ->
        SettingsCard {
            ItemRow(when (r.status) { "pending" -> "Waiting for review"; "declined" -> "Your last request was declined"; else -> "Your badge was removed. You can ask again below." },
                listOfNotNull(if (r.status != "approved") "Sent ${dateText(r.createdAt)} · ${verifiedLabel(r.kind)}" else null,
                    if (r.status == "declined" && r.declineReason.isNotBlank()) "Reason: ${r.declineReason}" else null).joinToString("\n"),
                if (r.status == "pending") PorchIcons.Clock else PorchIcons.Info)
        }
    }
    if (latest?.status == "pending") return
    SettingsCard("Ask to be verified", footer = "For eligible creators, businesses, public figures and organizations. Staff check that it's really you.") {
        CardForm {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            listOf("person" to "Person", "creator" to "Creator", "business" to "Business").forEach { (k, l) ->
                FilterChip(kind == k, { kind = k }, label = { Text(l) })
            }
        }
        OutlinedTextField(note, { note = it.take(500) }, label = { Text("Why should this profile be verified?") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(link, { link = it.trim().take(300) }, label = { Text("A link that proves it (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        BusyButton("Send request", busy, enabled = note.isNotBlank(), onClick = {
            busy = true; error = null
            scope.launch {
                attempt { Repo.requestVerification(kind, note.trim(), link) }
                    .onSuccess { AppState.toast("Request sent"); note = ""; link = ""; load() }
                    .onFailure { error = Errors.message(it) }
                busy = false
            }
        })
    }
    }
}

@Composable
internal fun DeveloperSection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var bots by remember { mutableStateOf<List<BotRow>>(emptyList()) }
    LaunchedEffect(Unit) { bots = runCatching { Repo.myBots(me.accountId) }.getOrDefault(emptyList()) }
    SettingsCard("This app", footer = "Tap a line to copy it.") {
        listOf(
        "Version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "App ID" to context.packageName,
        "Build" to if (BuildConfig.DEBUG) "Debug" else "Release",
        "Push notifications" to if (PushTokens.available(context)) "Set up" else "Not set up in this build",
        "Update checks" to if (UpdateChecker.configured) "On" else "Not set up in this build",
        "Profile ID" to me.id,
        ).forEach { (k, v) ->
            ItemRow(k, v, arrow = false, trailing = { Icon(PorchIcons.Copy, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline) },
                onClick = { clipboard.setText(AnnotatedString(v)); AppState.toast("Copied") })
        }
    }
    SettingsCard("Your bots") {
        if (bots.isEmpty()) ItemRow("No bots yet", "BOTS.md in the Porch code shows how to make one", PorchIcons.Bot)
        bots.forEach { b ->
            ItemRow(b.profile?.displayName ?: "Bot", "Posting: ${b.canPost} · Reading the feed: ${b.canRead}",
                leading = { Avatar(b.profile?.avatarUrl, b.profile?.displayName ?: "Bot", 40.dp) })
        }
    }
    me.staffRole?.let { role ->
        SettingsCard("Staff", footer = "Your tools are in Settings, under Admin.") { ItemRow("Your role", icon = PorchIcons.Admin, value = role.replaceFirstChar { it.uppercase() }) }
    }
}

@Composable
internal fun AboutSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.porch.app.R.drawable.ic_porch_logo), null, Modifier.size(72.dp))
        Text("Porch", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = Space.sm))
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    SettingsCard(footer = "Porch only installs updates when you choose to, and Android asks you before installing.") {
        if (!UpdateChecker.configured) ItemRow("This copy can't check for updates", "Ask the person who gave you the app for new versions", PorchIcons.Info)
        else ItemRow("Check for updates", result, PorchIcons.Refresh, value = if (checking) "Checking…" else null, enabled = !checking, onClick = {
            checking = true; result = null
            scope.launch {
                runCatching { UpdateChecker.check() }
                    .onSuccess { u -> update = u; if (u == null) result = "You have the newest version" }
                    .onFailure { result = "Couldn't check right now. Try again later." }
                checking = false
            }
        })
    }
    fun open(page: String) {
        runCatching {
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(BuildConfig.SITE_URL.trimEnd('/') + "/#/" + page)))
        }.onFailure { AppState.toast("Couldn't open your browser.") }
    }
    SettingsCard("Legal") {
        ItemRow("Terms of Service", "The rules for using Porch", PorchIcons.Article, onClick = { open("terms") })
        ItemRow("Privacy Policy", "What we keep and why", PorchIcons.Lock, onClick = { open("privacy") })
    }
    update?.let { UpdateDialog(it, onDismiss = { update = null }) }
}

/** Muted words: posts and comments with them are folded away for you; nobody else is affected. */
@Composable
internal fun MutedWordsSettings() {
    val me = AppState.me ?: return
    val words by com.porch.app.data.MutedWords.words.collectAsState()
    var word by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.OutlinedTextField(word, { word = it.take(40) }, Modifier.weight(1f),
            placeholder = { Text("A word or phrase") }, singleLine = true)
        Spacer(Modifier.width(Space.sm))
        androidx.compose.material3.Button(
            enabled = !busy && com.porch.app.data.MutedWords.clean(word).length >= 2,
            onClick = {
                busy = true
                scope.launch {
                    attempt { com.porch.app.data.MutedWords.add(me.id, word) }
                        .onSuccess { word = "" }
                        .onFailure { AppState.toast(if (it.message?.contains("row-level", true) == true) "You can mute up to 100 words." else Errors.message(it)) }
                    busy = false
                }
            },
        ) { Text("Mute") }
    }
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        words.forEach { w ->
            androidx.compose.material3.InputChip(
                selected = false, onClick = {
                    scope.launch { attempt { com.porch.app.data.MutedWords.remove(me.id, w) }.onFailure { AppState.toast(Errors.message(it)) } }
                },
                label = { Text(w) },
                trailingIcon = { Icon(PorchIcons.Close, "Unmute $w", Modifier.size(16.dp)) },
            )
        }
    }
    }
}
