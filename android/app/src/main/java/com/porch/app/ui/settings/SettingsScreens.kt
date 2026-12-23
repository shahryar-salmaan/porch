package com.porch.app.ui.settings

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.BuildConfig
import com.porch.app.PorchApp
import com.porch.app.activity.ActivitySharing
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
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.PasswordField
import com.porch.app.ui.components.SectionTitle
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

private data class Section(val key: String, val title: String, val text: String, val icon: ImageVector, val tint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFF8E8E93), val group: Int = 0)

private val sections = listOfNotNull(
    Section("account", "Account", "Email, sign out, delete account", Icons.Outlined.AccountCircle, androidx.compose.ui.graphics.Color(0xFF8E8E93), 0),
    Section("profile", "Profiles & pages", "Edit your profile, add a profile or page", Icons.Outlined.Person, androidx.compose.ui.graphics.Color(0xFF0A84FF), 0),
    Section("privacy", "Privacy", "Who can message you, who sees your lists, blocked people", Icons.Outlined.Lock, androidx.compose.ui.graphics.Color(0xFF34C759), 1),
    Section("notifications", "Notifications", "Push, chat heads, what to be told about", Icons.Outlined.Notifications, androidx.compose.ui.graphics.Color(0xFFFF3B30), 1),
    Section("appearance", "Appearance", "Theme and colours", Icons.Outlined.Palette, androidx.compose.ui.graphics.Color(0xFFAF52DE), 1),
    Section("reactions", "Your reactions", "Pick the emojis you react with", Icons.Outlined.EmojiEmotions, androidx.compose.ui.graphics.Color(0xFFFFB300), 1),
    Section("security", "Security", "Password and signed-in devices", Icons.Outlined.Security, androidx.compose.ui.graphics.Color(0xFF5856D6), 1),
    Section("verification", "Verification", "Ask for a verified badge", Icons.Outlined.Verified, androidx.compose.ui.graphics.Color(0xFF1D9BF0), 2),
    if (BuildConfig.ACTIVITY_SHARING) Section("activity", "Activity sharing (experimental)", "Show what you're listening to or playing", Icons.Outlined.Science, androidx.compose.ui.graphics.Color(0xFFFF9500), 2) else null,
    Section("staff", "Admin", "Dashboard, people, reports, posts, rules and more", Icons.Outlined.Flag, androidx.compose.ui.graphics.Color(0xFFFF3B30), 3),
    Section("developer", "Developer", "App details and bots", Icons.Outlined.Code, androidx.compose.ui.graphics.Color(0xFF636366), 3),
    Section("about", "About & updates", "Version and app updates", Icons.Outlined.Info, androidx.compose.ui.graphics.Color(0xFFE2683A), 3),
)

@Composable
fun SettingsScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    var confirmSignOut by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Scaffold(topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle("Settings") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = Space.lg, end = Space.lg, top = Space.sm, bottom = Space.xxl),
            verticalArrangement = Arrangement.spacedBy(Space.lg),
        ) {
            // You, at the top: tap to edit your profile.
            AppState.me?.active?.let { p ->
                item {
                    SettingsGroup {
                        Row(
                            Modifier.fillMaxWidth().clickable { onOpen("profile") }.padding(Space.md),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.porch.app.ui.components.Avatar(p.avatarUrl, p.displayName, 56.dp)
                            Spacer(Modifier.width(Space.md))
                            Column(Modifier.weight(1f)) {
                                Text(p.displayName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text("@${p.username} · Profiles & pages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
            val isStaff = AppState.me?.let { it.can("reports.view") || it.can("verification.review") } == true
            sections.filter { it.key != "profile" && (it.key != "staff" || isStaff) }.groupBy { it.group }.values.forEach { group ->
                item {
                    SettingsGroup {
                        group.forEachIndexed { i, s ->
                            SettingsRow(s.icon, s.tint, s.title, s.text) { onOpen(s.key) }
                            if (i < group.lastIndex) HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
            item {
                SettingsGroup {
                    Text("Sign out", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().clickable { confirmSignOut = true }.padding(vertical = 14.dp))
                }
            }
        }
    }
    if (confirmSignOut) ConfirmDialog("Sign out?", "You'll stop getting notifications on this phone.", "Sign out",
        onConfirm = { AppState.signOut { PushTokens.unregister(context) } }, onDismiss = { confirmSignOut = false })
}

@Composable
fun SettingsSectionScreen(section: String, onBack: () -> Unit, onEditProfile: () -> Unit, onOpenProfile: (String) -> Unit) {
    val title = sections.firstOrNull { it.key == section }?.title ?: "Settings"
    Scaffold(topBar = { PorchTopBar(title = { com.porch.app.ui.components.BarTitle(title) }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(bottom = Space.xl)) {
            when (section) {
                "account" -> AccountSection()
                "profile" -> ProfilesSection(onEditProfile, onOpenProfile)
                "privacy" -> PrivacySection()
                "notifications" -> NotificationsSection()
                "appearance" -> AppearanceSection()
                "reactions" -> ReactionsSection()
                "security" -> SecuritySection()
                "verification" -> VerificationSection()
                "activity" -> if (BuildConfig.ACTIVITY_SHARING) ActivitySection()
                "developer" -> DeveloperSection()
                "staff" -> StaffSection(onOpenProfile)
                else -> AboutSection()
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))
}

@Composable
private fun SwitchRow(title: String, text: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = text?.let { { Text(it) } },
        trailingContent = { Switch(checked, onCheckedChange = null, enabled = enabled) },
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
    )
}

@Composable
private fun Choice(title: String, options: List<Pair<String, String>>, value: String, onChange: (String) -> Unit) {
    SectionTitle(title)
    options.forEach { (k, label) ->
        ListItem(
            headlineContent = { Text(label) },
            leadingContent = { RadioButton(value == k, null) },
            modifier = Modifier.clickable { onChange(k) },
        )
    }
}

// ------------------------------------------------------------------ account

@Composable
private fun AccountSection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    SectionTitle("Email")
    Note("Signed in as ${Repo.currentEmail()}")
    Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
        OutlinedTextField(email, { email = it.trim() }, label = { Text("New email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        BusyButton("Change email", busy, enabled = email.contains('@') && email.contains('.'), onClick = {
            busy = true; note = null
            scope.launch {
                attempt { Repo.changeEmail(email) }
                    .onSuccess { note = "Check both your old and new email to confirm the change."; email = "" }
                    .onFailure { note = Errors.message(it) }
                busy = false
            }
        })
        note?.let { Text(it) }
    }
    SectionTitle("Your data")
    Note("Download everything your profiles posted, sent, saved and reacted to, with your follows, stories and settings, as one file.")
    var exporting by remember { mutableStateOf(false) }
    val saveFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        exporting = true
        scope.launch {
            attempt {
                val text = Repo.exportMyData(me.accountId, Repo.currentEmail(), me.profiles.map { it.id })
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } ?: error("no file")
                }
            }.onSuccess { AppState.toast("Your data is saved") }.onFailure {
                // don't leave an empty or half-written file behind
                runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                AppState.toast("Couldn't save your data. Please try again.")
            }
            exporting = false
        }
    }
    BusyButton("Download my data", exporting, modifier = Modifier.padding(horizontal = Space.lg), onClick = {
        saveFile.launch("porch-data-${java.time.LocalDate.now()}.json")
    })
    SectionTitle("Sign out")
    ListItem(headlineContent = { Text("Sign out of this phone") }, modifier = Modifier.clickable { AppState.signOut { PushTokens.unregister(context) } })
    me.ban?.let {
        SectionTitle("Account status")
        Note("Your account is restricted" + (it.until?.let { u -> " until ${dateText(u)}" } ?: "") + (if (it.reason.isNotBlank()) ": ${it.reason}" else "."))
    }
    SectionTitle("Danger zone")
    Note("Deleting your account removes all your profiles, pages, posts, photos and messages. This can't be undone.")
    OutlinedButton(onClick = { deleting = true }, modifier = Modifier.padding(horizontal = Space.lg)) {
        Text("Delete my account", color = MaterialTheme.colorScheme.error)
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete your account?") },
        text = {
            Column {
                Text("Type DELETE to confirm. Everything will be removed for good.")
                OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.padding(top = Space.sm))
            }
        },
        confirmButton = {
            TextButton(enabled = typed == "DELETE", onClick = {
                deleting = false
                scope.launch {
                    PushTokens.unregister(context)
                    attempt { Repo.deleteMyAccount(me.profiles.map { it.id }) }
                        .onSuccess { AppState.signOut() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

// ------------------------------------------------------------------ profiles & pages

@Composable
private fun ProfilesSection(onEditProfile: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<MyPage>>(emptyList()) }
    var creating by remember { mutableStateOf<String?>(null) }   // "profile" | "page"
    var managingPage by remember { mutableStateOf<MyPage?>(null) }
    var deletingProfile by remember { mutableStateOf<com.porch.app.data.Profile?>(null) }
    var pagesTick by remember { mutableStateOf(0) }
    fun reloadPages() { pagesTick++ }
    LaunchedEffect(pagesTick) { pages = runCatching { Repo.myPages() }.getOrDefault(emptyList()) }
    ListItem(headlineContent = { Text("Edit ${me.active.displayName}") }, supportingContent = { Text("Name, username, bio and photos") },
        leadingContent = { Avatar(me.active.avatarUrl, me.active.displayName, 40.dp) }, modifier = Modifier.clickable(onClick = onEditProfile))
    SectionTitle("Your profiles")
    Note("You can have more than one profile on one account. Nobody else can see that they belong to the same account.")
    me.profiles.forEach { p ->
        ListItem(
            leadingContent = { Avatar(p.avatarUrl, p.displayName, 40.dp) },
            headlineContent = { Text(p.displayName) },
            supportingContent = { Text("@${p.username}" + if (p.isPage) " · Page" else "") },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.id == me.id) Text("In use", color = MaterialTheme.colorScheme.primary)
                    else TextButton(onClick = { AppState.switchProfile(p.id) }) { Text("Switch") }
                    // an extra profile (not your first one, not the one in use) can be deleted
                    if (!p.isPage && p.id != me.id && p.id != me.profiles.firstOrNull()?.id) {
                        androidx.compose.material3.IconButton(onClick = { deletingProfile = p }) { Icon(androidx.compose.material.icons.Icons.Outlined.Delete, "Delete @${p.username}") }
                    }
                }
            },
            modifier = Modifier.clickable { onOpenProfile(p.username) },
        )
    }
    if (pages.isNotEmpty()) {
        SectionTitle("Pages you manage")
        pages.forEach { p ->
            ListItem(leadingContent = { Avatar(p.avatarUrl, p.displayName, 40.dp) }, headlineContent = { Text(p.displayName) },
                supportingContent = { Text("@${p.username} · " + if (p.role == "owner") "Owner" else "Admin") },
                trailingContent = { TextButton(onClick = { managingPage = p }) { Text("Admins") } },
                modifier = Modifier.clickable { onOpenProfile(p.username) })
        }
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
    Row(Modifier.padding(Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        OutlinedButton(onClick = { creating = "profile" }) { Text("Add a profile") }
        OutlinedButton(onClick = { creating = "page" }) { Text("Create a page") }
    }
    creating?.let { kind ->
        var username by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { creating = null },
            title = { Text(if (kind == "page") "Create a page" else "Add a profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                    OutlinedTextField(name, { name = it.take(50) }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(username, { username = cleanUsername(it) }, label = { Text("Username") }, prefix = { Text("@") }, singleLine = true,
                        isError = username.isNotEmpty() && !validUsername(username))
                    if (kind == "page") OutlinedTextField(category, { category = it.take(40) }, label = { Text("Category (e.g. Restaurant)") }, singleLine = true)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && name.isNotBlank() && validUsername(username), onClick = {
                    busy = true
                    scope.launch {
                        attempt { if (kind == "page") Repo.createPage(username, name.trim(), category.trim()) else Repo.createProfile(username, name.trim()) }
                            .onSuccess { creating = null; AppState.reload(); AppState.toast("Created @$username") }
                            .onFailure { error = Errors.message(it) }
                        busy = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { creating = null }) { Text("Cancel") } },
        )
    }
}

// ------------------------------------------------------------------ privacy

@Composable
private fun PrivacySection() {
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
    if (!p.isPage && !p.isBot) {
        SwitchRow("Private profile", "Only friends and followers you approve see your posts, stories and details", p.isPrivate) { saveFlag("is_private", it) }
    }
    if (!p.isPage) {
        Choice("Your status", listOf(
            "auto" to "Automatic: online while you use Porch",
            "away" to "Idle",
            "dnd" to "Do not disturb",
            "invisible" to "Invisible: you look offline",
        ), if (p.status == "playing") "auto" else p.status) { save("status", it) }
        // Online status is only ever shown to friends.
        Choice("Who can see when you're online", listOf("friends" to "Friends", "nobody" to "Nobody"),
            if (p.statusVisibility == "everyone") "friends" else p.statusVisibility) { save("status_visibility", it) }
    }
    Choice("Who can start a chat with you", listOf("everyone" to "Everyone", "friends" to "Friends only", "nobody" to "Nobody"), p.messagePrivacy) { save("message_privacy", it) }
    Choice("Who can follow you", listOf("everyone" to "Everyone", "following" to "Only people I follow", "friends" to "Friends only"), p.followPrivacy) {
        save("follow_privacy", it)
    }
    if (!p.isPage) Choice("Who sees your new posts by default", listOf(
        "public" to "Public", "friends" to "Friends", "fof" to "Friends of friends", "only_me" to "Only me",
    ), p.defaultAudience) { save("default_audience", it) }
    val listChoices = listOf("everyone" to "Everyone", "friends" to "Friends", "only_me" to "Only me")
    if (!p.isPage) Choice("Who can see your friends list", listChoices, p.friendsListVisibility) { save("friends_list_visibility", it) }
    Choice("Who can see your followers and who you follow", listChoices, p.followsListVisibility) { save("follows_list_visibility", it) }
    if (!p.isPage) {
        var closeFriends by remember { mutableStateOf(false) }
        SettingsRow(androidx.compose.material.icons.Icons.Outlined.StarOutline, androidx.compose.ui.graphics.Color(0xFF1FBF4F), "Close friends",
            "Who sees stories you share with Close friends") { closeFriends = true }
        if (closeFriends) com.porch.app.ui.home.CloseFriendsSheet(onDismiss = { closeFriends = false })
    }
    MutedWordsSettings()
    SectionTitle("Posts you are tagged in")
    SwitchRow("Review tags first", "Tagged posts only show on your profile after you allow them", p.reviewTags) { saveFlag("review_tags", it) }
    SwitchRow("Friends can see posts I'm tagged in", "Your friends can see friends-only posts you are tagged in", p.shareTags) { saveFlag("share_tags", it) }
    SectionTitle("Blocked")
    when {
        blocked == null && blockedProblem != null -> RetryNote(blockedProblem!!) { blockedTries++ }
        blocked == null -> Loading(Modifier.fillMaxWidth().height(80.dp))
        blocked!!.isEmpty() -> Note("You haven't blocked anyone.")
        else -> blocked!!.forEach { b ->
            ListItem(
                leadingContent = { Avatar(b.profile?.avatarUrl, b.profile?.displayName ?: "?", 40.dp) },
                headlineContent = { Text(b.profile?.displayName ?: "Someone") },
                trailingContent = {
                    TextButton(onClick = {
                        scope.launch {
                            attempt { Repo.setBlocked(me.id, b.blocked, false) }
                                .onSuccess { blocked = blocked!!.filter { it.blocked != b.blocked } }
                                .onFailure { AppState.toast(Errors.message(it)) }
                        }
                    }) { Text("Unblock") }
                },
            )
        }
    }
    SnoozedList()
}

/** People you snoozed in your feeds (database update 087), with the date it ends. */
@Composable
private fun SnoozedList() {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<kotlinx.serialization.json.JsonObject>?>(null) }
    LaunchedEffect(Unit) { list = runCatching { Repo.snoozed() }.getOrDefault(emptyList()) }
    val rows = list ?: return
    SectionTitle("Snoozed")
    if (rows.isEmpty()) { Note("Snooze someone from a post's menu to take a 30-day break from their posts in your feeds."); return }
    rows.forEach { r ->
        val p = r["profile"] as? kotlinx.serialization.json.JsonObject
        fun f(o: kotlinx.serialization.json.JsonObject?, k: String) = (o?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content
        val author = f(r, "author") ?: return@forEach
        val until = f(r, "until")?.let { runCatching { java.time.OffsetDateTime.parse(it).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) }.getOrNull() }
        ListItem(
            leadingContent = { Avatar(f(p, "avatar_url"), f(p, "display_name") ?: "?", 40.dp) },
            headlineContent = { Text(f(p, "display_name") ?: "Someone") },
            supportingContent = { until?.let { Text("Until $it") } },
            trailingContent = {
                TextButton(onClick = {
                    scope.launch {
                        attempt { Repo.snooze(author, false) }
                            .onSuccess { list = rows.filter { f(it, "author") != author } }
                            .onFailure { AppState.toast(Errors.message(it)) }
                    }
                }) { Text("End snooze") }
            },
        )
    }
}

// ------------------------------------------------------------------ notifications

@Composable
private fun NotificationsSection() {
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
    SectionTitle("On this phone")
    if (!PushTokens.available(context)) Note("This copy of the app was built without push notifications (no Firebase settings). You'll see new things when you open the app.")
    ListItem(
        headlineContent = { Text(if (allowed) "Notifications are allowed" else "Notifications are turned off") },
        supportingContent = { Text("Tap to open Android's notification settings for Porch.") },
        modifier = Modifier.clickable {
            val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
            runCatching { context.startActivity(i) }
        },
    )
    // Phones that stop apps to save battery make messages late; ask Android to leave Porch alone.
    var keepRunning by remember { mutableStateOf(com.porch.app.notify.BackgroundRun.allowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { keepRunning = com.porch.app.notify.BackgroundRun.allowed(context) }
    ListItem(
        headlineContent = { Text(if (keepRunning) "Porch can run in the background" else "Keep Porch running") },
        supportingContent = {
            Text(if (keepRunning) "Battery saving won't stop Porch, so messages arrive on time."
                else "Your phone may stop Porch to save battery, so messages arrive late. Tap to allow it.")
        },
        modifier = Modifier.clickable { com.porch.app.notify.BackgroundRun.ask(context) },
    )
    if (com.porch.app.notify.BackgroundRun.hasAutoStart) ListItem(
        headlineContent = { Text("Auto-start") },
        supportingContent = { Text("This phone also has its own Auto-start switch. Tap, find Porch and turn it on (if you don't see it, look under Battery or App launch).") },
        modifier = Modifier.clickable { com.porch.app.notify.BackgroundRun.openAutoStart(context) },
    )
    if (Build.VERSION.SDK_INT >= 30) {
        var bubbles by remember { mutableStateOf(Notifier.bubblesAllowed(context)) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { bubbles = Notifier.bubblesAllowed(context) }
        ListItem(
            headlineContent = { Text(if (bubbles) "Android bubbles are on" else "Allow Android bubbles") },
            supportingContent = {
                Text(
                    if (bubbles) "New messages can float on screen as a round picture. Tap the bubble icon on a message notification to open one."
                    else "Off now. Tap, then choose \"All conversations can bubble\" so new messages can float on screen as a round picture."
                )
            },
            modifier = Modifier.clickable {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                }.onFailure {
                    runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                }
            },
        )
    }
    // Floating chat heads, the old Messenger way (works even where Android bubbles don't).
    run {
        var headsOn by remember { mutableStateOf(com.porch.app.notify.ChatHeads.enabled(context)) }
        var canDraw by remember { mutableStateOf(com.porch.app.notify.ChatHeads.canDraw(context)) }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
            canDraw = com.porch.app.notify.ChatHeads.canDraw(context)
            // Came back from Android's settings after allowing it: switch on.
            if (com.porch.app.ui.components.Setup.finishPending(context)) headsOn = true
        }
        SwitchRow(
            "Floating chat heads",
            if (headsOn && !canDraw) "Needs \"Display over other apps\". Tap to allow it."
            else "Your friends' pictures float over other apps in one neat stack when they message you, the newest in front. Tap the stack to chat in a small window; drag it onto the X to close it.",
            headsOn && canDraw,
        ) { on ->
            if (on && !com.porch.app.notify.ChatHeads.canDraw(context)) {
                com.porch.app.ui.components.Setup.askChatHeads(context)
            } else {
                com.porch.app.notify.ChatHeads.setEnabled(context, on); headsOn = on
            }
        }
    }
    val p = prefs ?: run { Loading(Modifier.fillMaxWidth().height(80.dp)); return }
    SectionTitle("Tell me about (for ${me.active.displayName})")
    SwitchRow("Push notifications", "Turn off to stop all push for this profile", p.pushEnabled) { update(p.copy(pushEnabled = it)) }
    val on = p.pushEnabled
    SwitchRow("Messages", null, p.messages, on) { update(p.copy(messages = it)) }
    SwitchRow("Group messages", null, p.groupMessages, on) { update(p.copy(groupMessages = it)) }
    SwitchRow("Friend requests", "New requests and accepted requests", p.friendRequests, on) { update(p.copy(friendRequests = it)) }
    SwitchRow("Mentions", "When someone @mentions you", p.mentions, on) { update(p.copy(mentions = it)) }
    SwitchRow("Comments", null, p.comments, on) { update(p.copy(comments = it)) }
    SwitchRow("Reactions", "Likes and shares of your posts", p.reactions, on) { update(p.copy(reactions = it)) }
    SwitchRow("New followers", null, p.follows, on) { update(p.copy(follows = it)) }
    SwitchRow("Account", "Verification, groups and pages", p.account, on) { update(p.copy(account = it)) }
    Note("These also decide what appears in your notifications list.")
}

// ------------------------------------------------------------------ appearance

@Composable
private fun AppearanceSection() {
    val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
    val scope = rememberCoroutineScope()
    Choice("Theme", listOf("system" to "Same as phone", "light" to "Light", "dark" to "Dark"), settings.theme) { scope.launch { PorchApp.settings.setTheme(it) } }
    if (Build.VERSION.SDK_INT >= 31) {
        SectionTitle("Colours")
        SwitchRow("Use wallpaper colours", "Match Porch to your phone's colours instead of Porch orange", settings.dynamicColor) {
            scope.launch { PorchApp.settings.setDynamicColor(it) }
        }
    }
    SectionTitle("Mobile data")
    SwitchRow("Data saver", "On mobile data, photos in the feed load only when you tap them. Wi-Fi is not affected.", settings.dataSaver) {
        scope.launch { PorchApp.settings.setDataSaver(it) }
    }
}

// ------------------------------------------------------------------ your reactions

/** Like Messenger: choose the emojis in your picker. The first is your quick reaction. Shared with the website. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ReactionsSection() {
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

    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg), horizontalArrangement = Arrangement.End) {
        Button(enabled = !busy && list != null && list != saved, onClick = { list?.let(::save) }) { Text("Save") }
    }
    Note("Choose the emojis you react with on posts, comments and messages. The first one is your quick reaction: a tap or double-tap gives it. Your choice is shared with the website.")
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
                    ) { Icon(Icons.Outlined.Close, "Remove", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.inverseOnSurface) }
                }
                if (i == 0) Text("Quick", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    Note("Tap emojis to add or remove them (up to $max). Tap one above to make it your quick reaction.")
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
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        OutlinedButton(enabled = !busy && shown != default, onClick = { save(default) }) { Text("Back to the usual ones") }
    }
}

// ------------------------------------------------------------------ security

@Composable
private fun SecuritySection() {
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
    SectionTitle("Change password")
    Column(Modifier.padding(horizontal = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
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
    SectionTitle("Signed-in devices")
    when {
        sessions == null && sessionsProblem != null -> RetryNote(sessionsProblem!!) { refresh++ }
        sessions == null -> Loading(Modifier.fillMaxWidth().height(80.dp))
        sessions!!.isEmpty() -> Note("No other devices.")
        else -> sessions!!.forEach { s ->
            ListItem(
                headlineContent = { Text(deviceName(s.userAgent) + if (s.current) " (this phone)" else "") },
                supportingContent = { Text("Last active ${timeAgo(s.lastActive ?: s.createdAt)}") },
                trailingContent = {
                    if (!s.current) TextButton(onClick = {
                        scope.launch { attempt { Repo.endSession(s.id) }.onSuccess { refresh++ }.onFailure { AppState.toast(Errors.message(it)) } }
                    }) { Text("Sign out") }
                },
            )
        }
    }
    OutlinedButton(onClick = {
        scope.launch { attempt { Repo.signOutOthers() }.onSuccess { AppState.toast("Signed out everywhere else"); refresh++ }.onFailure { AppState.toast(Errors.message(it)) } }
    }, modifier = Modifier.padding(horizontal = Space.lg)) { Text("Sign out of all other devices") }
}

/** A list that did not load says so. It must never look like an empty one. */
@Composable
private fun RetryNote(problem: String, onRetry: () -> Unit) {
    Note(problem)
    TextButton(onClick = onRetry, modifier = Modifier.padding(horizontal = Space.sm)) { Text("Try again") }
}

private fun deviceName(ua: String?): String {
    val u = ua.orEmpty()
    return when {
        u.contains("okhttp", true) || u.contains("Ktor", true) -> "Porch Android app"
        u.contains("Android") -> "Android browser"
        u.contains("iPhone") -> "iPhone"
        u.contains("Windows") -> "Windows computer"
        u.contains("Mac OS") -> "Mac"
        u.contains("Linux") -> "Linux computer"
        u.isBlank() -> "Unknown device"
        else -> "Web browser"
    }
}

// ------------------------------------------------------------------ verification

@Composable
private fun VerificationSection() {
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
        Note("${me.active.displayName} is verified: ${verifiedLabel(v)}.")
        return
    }
    latest?.let { r ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), modifier = Modifier.fillMaxWidth().padding(Space.lg)) {
            Column(Modifier.padding(Space.lg)) {
                Text(when (r.status) { "pending" -> "Your request is waiting for review"; "declined" -> "Your last request was declined"; else -> "Your badge was removed. You can ask again below." },
                    style = MaterialTheme.typography.titleSmall)
                if (r.status != "approved") Text("Sent ${dateText(r.createdAt)} · ${verifiedLabel(r.kind)}")
                if (r.status == "declined" && r.declineReason.isNotBlank()) Text("Reason: ${r.declineReason}", Modifier.padding(top = Space.xs))
            }
        }
    }
    if (latest?.status == "pending") return
    SectionTitle("Ask to be verified")
    Note("Verification is for eligible creators, businesses, public figures and organizations. Staff check authenticity before granting a badge.")
    Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        listOf("person" to "Person", "creator" to "Creator", "business" to "Business").forEach { (k, l) ->
            FilterChip(kind == k, { kind = k }, label = { Text(l) })
        }
    }
    Column(Modifier.padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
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

// ------------------------------------------------------------------ activity sharing

@Composable
private fun ActivitySection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
    var notifAccess by remember { mutableStateOf(ActivitySharing.hasNotificationAccess(context)) }
    var usageAccess by remember { mutableStateOf(ActivitySharing.hasUsageAccess(context)) }
    var preview by remember { mutableStateOf<ActivitySharing.Preview?>(null) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var showApps by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifAccess = ActivitySharing.hasNotificationAccess(context); usageAccess = ActivitySharing.hasUsageAccess(context); refresh++
    }
    LaunchedEffect(refresh, settings) { preview = runCatching { ActivitySharing.preview(context) }.getOrNull() }
    val sharingProfile = me.profiles.firstOrNull { it.id == settings.activityProfile }

    fun turnOn(on: Boolean) {
        scope.launch {
            attempt { Repo.updateProfile(me.id, buildJsonObject { put("share_app_activity", on) }) }
                .onSuccess {
                    PorchApp.settings.setActivity(enabled = on, profile = if (on) me.id else "")
                    ActivitySharing.schedule(context, on && (settings.activityApps || settings.activityGames))
                    ActivitySharing.forgetLastSent()
                    if (!on) attempt { Repo.clearSharedActivity(me.id) }
                    AppState.reload()
                }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer), modifier = Modifier.fillMaxWidth().padding(Space.lg)) {
        Column(Modifier.padding(Space.lg), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text("Experimental", style = MaterialTheme.typography.titleSmall)
            Text("Show friends what you're listening to or playing. It's off unless you turn it on, and only apps you tick are shared.")
            Text("What is sent: the app's name, and for music the song title and artist. It disappears after 15 minutes. " +
                "Porch never reads your messages, notification text, screen or microphone.")
            Text("Honest note: Android's usage access only tells Porch which app is open. Song titles come from the music app's media controls, which needs notification access.")
        }
    }
    SwitchRow("Share my activity", if (settings.activityEnabled) "Shared from ${sharingProfile?.displayName ?: "your profile"}, seen by people allowed to see your online status" else "Off",
        settings.activityEnabled) { turnOn(it) }
    if (!settings.activityEnabled) return

    SectionTitle("What to share")
    SwitchRow("Music and podcasts", if (notifAccess) "Song and artist from apps you tick" else "Needs notification access (tap to allow)", settings.activityMedia && notifAccess) { on ->
        if (on && !notifAccess) runCatching { context.startActivity(ActivitySharing.notificationAccessIntent()) }
        else scope.launch { PorchApp.settings.setActivity(media = on) }
    }
    SwitchRow("Games", if (usageAccess) "The name of the game you're playing" else "Needs usage access (tap to allow)", settings.activityGames && usageAccess) { on ->
        if (on && !usageAccess) runCatching { context.startActivity(ActivitySharing.usageAccessIntent()) }
        else scope.launch { PorchApp.settings.setActivity(games = on); ActivitySharing.schedule(context, on || settings.activityApps) }
    }
    SwitchRow("Other apps", if (usageAccess) "The name of the app you're using" else "Needs usage access (tap to allow)", settings.activityApps && usageAccess) { on ->
        if (on && !usageAccess) runCatching { context.startActivity(ActivitySharing.usageAccessIntent()) }
        else scope.launch { PorchApp.settings.setActivity(apps = on); ActivitySharing.schedule(context, on || settings.activityGames) }
    }
    SectionTitle("Allowed apps (${settings.activityAllowed.size})")
    Note(if (settings.activityAllowed.isEmpty()) "No apps ticked yet, so nothing is shared." else settings.activityAllowed.joinToString { ActivitySharing.appLabel(context, it) })
    OutlinedButton(onClick = { showApps = true; scope.launch { apps = ActivitySharing.launchableApps(context) } }, modifier = Modifier.padding(horizontal = Space.lg)) {
        Text("Choose apps")
    }
    SectionTitle("Preview")
    Note(preview?.let { p ->
        when (p.kind) { "music" -> "Listening to ${p.title}" + (if (p.artist.isNotBlank()) " · ${p.artist}" else "") + " (${p.app})"; "game" -> "Playing ${p.app}"; else -> "Using ${p.app}" }
    } ?: "Nothing would be shared right now.")
    Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        Button(enabled = preview != null, onClick = { ActivitySharing.forgetLastSent(); ActivitySharing.report(context, preview); AppState.toast("Shared") }) { Text("Share now") }
        OutlinedButton(onClick = {
            scope.launch { attempt { Repo.clearSharedActivity(me.id) }.onSuccess { ActivitySharing.forgetLastSent(); AppState.toast("Stopped sharing") } }
        }) { Text("Stop sharing now") }
    }
    SectionTitle("Delete")
    OutlinedButton(onClick = {
        scope.launch {
            attempt { Repo.clearSharedActivity(me.id); Repo.updateProfile(me.id, buildJsonObject { put("share_app_activity", false) }) }
            PorchApp.settings.clearActivity(); ActivitySharing.schedule(context, false); ActivitySharing.forgetLastSent()
            AppState.reload(); AppState.toast("Activity sharing turned off and its data deleted")
        }
    }, modifier = Modifier.padding(horizontal = Space.lg)) { Text("Turn off and delete all activity data", color = MaterialTheme.colorScheme.error) }

    if (showApps) AlertDialog(
        onDismissRequest = { showApps = false },
        title = { Text("Apps that may be shared") },
        text = {
            val list = apps
            if (list == null) Loading(Modifier.fillMaxWidth().height(120.dp))
            else LazyColumn(Modifier.height(420.dp)) {
                items(list, key = { it.first }) { (pkg, label) ->
                    val on = pkg in settings.activityAllowed
                    ListItem(
                        headlineContent = { Text(label) },
                        trailingContent = { Checkbox(on, null) },
                        modifier = Modifier.clickable {
                            scope.launch { PorchApp.settings.setActivity(allowed = if (on) settings.activityAllowed - pkg else settings.activityAllowed + pkg) }
                        },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { showApps = false }) { Text("Done") } },
    )
}

// ------------------------------------------------------------------ developer

@Composable
private fun DeveloperSection() {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var bots by remember { mutableStateOf<List<BotRow>>(emptyList()) }
    LaunchedEffect(Unit) { bots = runCatching { Repo.myBots(me.accountId) }.getOrDefault(emptyList()) }
    SectionTitle("This app")
    listOf(
        "Version" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
        "App ID" to context.packageName,
        "Build" to if (BuildConfig.DEBUG) "Debug" else "Release",
        "Push notifications" to if (PushTokens.available(context)) "Set up" else "Not set up in this build",
        "Update checks" to if (UpdateChecker.configured) "On" else "Not set up in this build",
        "Profile ID" to me.id,
    ).forEach { (k, v) ->
        ListItem(headlineContent = { Text(k) }, supportingContent = { Text(v) },
            modifier = Modifier.clickable { clipboard.setText(AnnotatedString(v)); AppState.toast("Copied") })
    }
    SectionTitle("Your bots")
    if (bots.isEmpty()) Note("You have no bots. See BOTS.md in the Porch code for how to make one.")
    bots.forEach { b ->
        ListItem(
            leadingContent = { Avatar(b.profile?.avatarUrl, b.profile?.displayName ?: "Bot", 36.dp) },
            headlineContent = { Text(b.profile?.displayName ?: "Bot") },
            supportingContent = { Text("Posting: ${b.canPost} · Reading the feed: ${b.canRead}") },
        )
    }
    if (me.staffRole != null) {
        SectionTitle("Staff")
        Note("You are ${me.staffRole}." + (if (me.can("reports.view")) " Reports are in Settings → Reports." else "") +
            " Other staff tools are on the Porch website (Admin).")
    }
}

// ------------------------------------------------------------------ staff: reports

private val reportCategories = mapOf(
    "spam" to "Spam", "harassment" to "Harassment", "hate" to "Hate", "violence" to "Violence", "nudity" to "Nudity",
    "misinformation" to "False information", "impersonation" to "Pretending to be someone", "self_harm" to "Self-harm", "other" to "Other",
)
private val reportKinds = mapOf("post" to "Post", "comment" to "Comment", "message" to "Chat message", "deleted" to "Deleted")

/** The staff report queue, like the website's Admin → Reports. The database checks every permission and logs each decision. */
@Composable
private fun ReportsSection(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val scope = rememberCoroutineScope()
    var open by rememberSaveable { mutableStateOf(true) }
    // Start from the last list shown, so coming Back from a profile keeps your place.
    var rows by remember { mutableStateOf(StaffCache.reports[open]) }
    var reload by remember { mutableStateOf(0) }
    var acting by remember { mutableStateOf<Pair<com.porch.app.data.ModReport, String>?>(null) }
    LaunchedEffect(open, reload) {
        rows = StaffCache.reports[open]
        attempt { Repo.modReports(open) }
            .onSuccess { rows = it; StaffCache.reports[open] = it }
            .onFailure { if (rows == null) rows = emptyList(); AppState.toast(Errors.message(it)) }
    }
    Note("You only see what was reported. Private chats stay private.")
    Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
        androidx.compose.material3.FilterChip(open, { open = true }, { Text("Open") })
        androidx.compose.material3.FilterChip(!open, { open = false }, { Text("Resolved") })
    }
    val list = rows
    when {
        list == null -> Loading()
        list.isEmpty() -> Note(if (open) "Nothing to review. 🎉" else "No resolved reports yet.")
        else -> list.forEach { r ->
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs),
            ) {
                Column(Modifier.padding(Space.md)) {
                    Text(
                        listOfNotNull(reportKinds[r.kind] ?: r.kind, r.category?.let { reportCategories[it] ?: it }).joinToString(" · ") +
                            " · reported by @${r.reporterUsername ?: "?"} ${timeAgo(r.createdAt)}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    r.reason?.takeIf { it.isNotBlank() }?.let {
                        Text("“$it”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(Space.sm))
                    r.authorUsername?.let { u ->
                        Row(Modifier.clickable { onOpenProfile(u) }, verticalAlignment = Alignment.CenterVertically) {
                            Avatar(r.authorAvatar, r.authorName ?: u, 28.dp)
                            Spacer(Modifier.width(Space.sm))
                            Text(r.authorName ?: u, style = MaterialTheme.typography.titleSmall)
                            Text("  @$u", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (r.authorOpenReports > 1) Text("${r.authorOpenReports} open reports about this person",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    r.reportedBody?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 8,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = Space.xs))
                    }
                    r.reportedImage?.let {
                        coil3.compose.AsyncImage(it, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.padding(top = Space.sm).fillMaxWidth().height(180.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)))
                    }
                    if (!r.stillExists && open) Text("Already deleted", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.xs))
                    if (!open) Text("Resolved ${timeAgo(r.resolvedAt)}" + (r.resolution?.let { ": $it" } ?: ""),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Space.sm))
                    if (open && me.can("reports.resolve")) {
                        Row(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                            if (r.stillExists && me.can("content.remove")) {
                                Button(onClick = { acting = r to "remove" },
                                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Remove") }
                            }
                            OutlinedButton(onClick = { acting = r to "dismiss" }) { Text("Dismiss") }
                        }
                    }
                }
            }
        }
    }
    acting?.let { (r, action) ->
        var note by remember(r.id, action) { mutableStateOf("") }
        var busy by remember(r.id, action) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) acting = null },
            title = { Text(if (action == "remove") "Remove and close?" else "Close without removing?") },
            text = {
                Column {
                    Text(if (action == "remove") "This removes the ${reportKinds[r.kind]?.lowercase() ?: "item"} and closes every open report about it. Its author gets a notice saying it was removed, with your reason."
                        else "The report closes and nothing is removed.")
                    Spacer(Modifier.height(Space.sm))
                    OutlinedTextField(note, { note = it.take(200) }, label = { Text(if (action == "remove") "Reason (the author sees it)" else "Note for the log (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        attempt { Repo.resolveReport(r.id, action, note.trim()) }
                            .onSuccess { AppState.toast("Done"); acting = null; reload++ }
                            .onFailure { AppState.toast(Errors.message(it)); busy = false }
                    }
                }) { Text(if (action == "remove") "Remove" else "Dismiss", color = if (action == "remove") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { acting = null }) { Text("Cancel") } },
        )
    }
}

/** The last staff lists shown, so returning from a profile shows them at once, at the same place. */
private object StaffCache {
    val reports = mutableMapOf<Boolean, List<com.porch.app.data.ModReport>>()
    var verification: List<com.porch.app.data.VerifyQueueItem>? = null
}

/** The Admin panel on the phone: the same main tools as the website's Admin. Each tab shows only with the permission for it; the database checks again. */
@Composable
private fun StaffSection(onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    val tabs = listOfNotNull(
        if (me.can("stats.view")) "Overview" else null,
        if (me.can("users.view")) "People" else null,
        if (me.can("reports.view")) "Reports" else null,
        if (me.can("verification.review")) "Verification" else null,
        if (me.can("content.remove")) "Posts" else null,
        if (me.staffRole == "owner" || me.staffRole == "admin" || me.can("platform.config")) "Announce" else null,
        if (me.can("stats.view")) "Rules" else null,
        if (me.can("audit.view")) "Audit log" else null,
    )
    if (tabs.isEmpty()) { Note("Staff tools aren't available for your role."); return }
    // Saveable, so Back from a profile opened here returns to the same tab.
    var tab by rememberSaveable { mutableStateOf(0) }
    if (tabs.size > 1) com.porch.app.ui.components.PillTabs(tabs, tab, { tab = it })
    when (tabs.getOrNull(tab)) {
        "Verification" -> VerificationQueue(onOpenProfile)
        "Overview" -> AdminDashboard(onOpenTab = { name -> tabs.indexOf(name).takeIf { it >= 0 }?.let { tab = it } }, onOpenProfile = onOpenProfile)
        "People" -> AdminPeople(onOpenProfile)
        "Posts" -> AdminContent(onOpenProfile)
        "Announce" -> AdminAnnounce()
        "Audit log" -> AdminAudit(onOpenProfile)
        "Rules" -> RulesPanel(canChange = me.can("platform.config"))
        else -> ReportsSection(onOpenProfile)
    }
}

@Composable
private fun VerificationQueue(onOpenProfile: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(StaffCache.verification) }
    var reload by remember { mutableStateOf(0) }
    var declining by remember { mutableStateOf<com.porch.app.data.VerifyQueueItem?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(reload) {
        attempt { Repo.verificationQueue() }
            .onSuccess { rows = it; StaffCache.verification = it }
            .onFailure { if (rows == null) rows = emptyList(); AppState.toast(Errors.message(it)) }
    }
    fun review(r: com.porch.app.data.VerifyQueueItem, approve: Boolean, reason: String = "") {
        busy = true
        scope.launch {
            attempt { Repo.reviewVerification(r.id, approve, reason) }
                .onSuccess { AppState.toast(if (approve) "Verified ${r.displayName}" else "Declined"); declining = null; reload++ }
                .onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }
    val list = rows
    when {
        list == null -> Loading()
        list.isEmpty() -> Note("No verification requests right now.")
        else -> list.forEach { r ->
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs),
            ) {
                Column(Modifier.padding(Space.md)) {
                    Row(Modifier.clickable { onOpenProfile(r.username) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.avatarUrl, r.displayName, 44.dp)
                        Spacer(Modifier.width(Space.sm))
                        Column(Modifier.weight(1f)) {
                            Text(r.displayName, style = MaterialTheme.typography.titleSmall)
                            Text("@${r.username} · ${verifiedLabel(r.kind)} · ${timeAgo(r.createdAt)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text("${r.followers} followers · ${r.posts} posts · joined ${dateText(r.profileCreatedAt)}" +
                        (if (r.previousDeclines > 0) " · declined ${r.previousDeclines}× before" else ""),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = Space.sm))
                    if (r.note.isNotBlank()) Text(r.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = Space.xs))
                    r.link?.takeIf { it.isNotBlank() }?.let { link ->
                        val context = LocalContext.current
                        Text(link, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp).clickable {
                                if (link.startsWith("https://") || link.startsWith("http://"))
                                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(link))) }
                            })
                    }
                    if (r.isMine) Text("This is your own request.", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = Space.xs))
                    Row(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        Button(enabled = !busy, onClick = { review(r, true) }) { Text("Verify") }
                        OutlinedButton(enabled = !busy, onClick = { declining = r }) { Text("Decline") }
                    }
                }
            }
        }
    }
    declining?.let { r ->
        var reason by remember(r.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!busy) declining = null },
            title = { Text("Decline ${r.displayName}?") },
            text = {
                Column {
                    Text("They'll be told it was declined. A short reason helps them try again.")
                    Spacer(Modifier.height(Space.sm))
                    OutlinedTextField(reason, { reason = it.take(300) }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = { TextButton(enabled = !busy, onClick = { review(r, false, reason.trim()) }) { Text("Decline", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(enabled = !busy, onClick = { declining = null }) { Text("Cancel") } },
        )
    }
}

// ------------------------------------------------------------------ about & updates

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    SectionTitle("Porch for Android")
    Note("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
    if (!UpdateChecker.configured) {
        Note("This copy wasn't built with an update address, so it can't check for updates. Ask the person who gave you the app for new versions.")
    } else {
        BusyButton("Check for updates", checking, modifier = Modifier.padding(horizontal = Space.lg), onClick = {
            checking = true; result = null
            scope.launch {
                runCatching { UpdateChecker.check() }
                    .onSuccess { u -> update = u; if (u == null) result = "You have the newest version." }
                    .onFailure { result = "Couldn't check for updates right now. Try again later." }
                checking = false
            }
        })
        result?.let { Note(it) }
    }
    Spacer(Modifier.height(Space.lg))
    Note("Porch only installs updates when you choose to. Downloads open in your browser, and Android asks before installing.")
    Spacer(Modifier.height(Space.lg))
    SectionTitle("Legal")
    androidx.compose.foundation.layout.Box(Modifier.padding(horizontal = Space.lg)) { SettingsGroup {
        fun open(page: String) {
            runCatching {
                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(BuildConfig.SITE_URL.trimEnd('/') + "/#/" + page)))
            }.onFailure { AppState.toast("Couldn't open your browser.") }
        }
        SettingsRow(Icons.Outlined.Info, androidx.compose.ui.graphics.Color(0xFF8E8E93), "Terms of Service", "The rules for using Porch") { open("terms") }
        HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        SettingsRow(Icons.Outlined.Lock, androidx.compose.ui.graphics.Color(0xFF34C759), "Privacy Policy", "What we keep and why") { open("privacy") }
    } }
    update?.let { UpdateDialog(it, onDismiss = { update = null }) }
}

@Composable
fun UpdateDialog(info: UpdateInfo, onDismiss: () -> Unit, @Suppress("UNUSED_PARAMETER") onDownload: () -> Unit = {}) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    // null = not started, 0..1 = downloading, 2 = downloaded
    var progress by remember { mutableStateOf<Float?>(null) }
    var file by remember { mutableStateOf<java.io.File?>(null) }
    var failed by remember { mutableStateOf(false) }

    fun installNow() {
        val f = file ?: return
        if (!UpdateChecker.canInstall(context)) {
            AppState.toast("Allow Porch to install updates, then come back and tap Install.")
            UpdateChecker.openInstallPermission(context)
        } else UpdateChecker.install(context, f)
    }
    fun start() {
        failed = false
        progress = 0f
        scope.launch {
            runCatching { UpdateChecker.download(context, info) { p -> progress = p } }
                .onSuccess { file = it; progress = 2f; installNow() }
                .onFailure { failed = true; progress = null }
        }
    }

    AlertDialog(
        onDismissRequest = { if (progress == null || progress == 2f) onDismiss() },
        title = { Text("Porch ${info.versionName.ifBlank { "${info.versionCode}" }} is ready") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("You have ${BuildConfig.VERSION_NAME}.", style = MaterialTheme.typography.labelLarge)
                if (info.notes.isNotBlank()) { Spacer(Modifier.height(Space.sm)); Text("What's new", style = MaterialTheme.typography.titleSmall); Text(info.notes) }
                Spacer(Modifier.height(Space.md))
                val p = progress
                when {
                    failed -> Text("The download didn't finish. Check your internet and try again, or download it in your browser.",
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    p != null && p < 2f -> {
                        androidx.compose.material3.LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(Space.xs))
                        Text("Downloading… ${(p * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    }
                    p == 2f -> Text("Downloaded. Tap Install and confirm. Your account and chats stay as they are.",
                        style = MaterialTheme.typography.bodySmall)
                    else -> Text("Takes a few seconds. Android asks you to confirm before it installs. Your account and chats stay as they are.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            val p = progress
            when {
                p == 2f -> Button(onClick = { installNow() }) { Text("Install") }
                p != null -> Button(onClick = {}, enabled = false) { Text("Downloading…") }
                else -> Button(onClick = { start() }) { Text(if (failed) "Try again" else "Update now") }
            }
        },
        dismissButton = {
            if (failed) TextButton(onClick = { UpdateChecker.openDownload(context, info); onDismiss() }) { Text("Use browser") }
            else if (progress == null || progress == 2f) TextButton(onClick = onDismiss) { Text("Later") }
        },
    )
}

/** A rounded card that holds a few settings rows, like on iPhone and Samsung phones. */
@Composable
fun SettingsGroup(content: @Composable () -> Unit) {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) { Column { content() } }
}

/** One settings row: a coloured icon tile, a title with a short line under it, and an arrow. */
@Composable
fun SettingsRow(icon: ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, text: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.md, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).background(tint, androidx.compose.foundation.shape.RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint = androidx.compose.ui.graphics.Color.White)
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium))
            if (!text.isNullOrBlank()) Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.sm))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}


/** Who runs a page: add friends as admins, remove them, or delete the page (owner only). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PageAdminsSheet(page: MyPage, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val owner = page.role == "owner"
    var admins by remember { mutableStateOf<List<com.porch.app.data.PageAdminInfo>?>(null) }
    var username by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<com.porch.app.data.PageAdminInfo?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load() { admins = runCatching { Repo.pageAdmins(page.id) }.getOrDefault(emptyList()) }
    LaunchedEffect(page.id) { load() }
    fun act(block: suspend () -> Unit) {
        busy = true
        scope.launch { attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }; load(); busy = false }
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.Companion.navigationBars).padding(horizontal = Space.lg).padding(bottom = Space.lg)) {
            Text("${page.displayName}: admins", style = MaterialTheme.typography.titleLarge)
            Note("Admins can post and chat as the page. Only friends can be added.")
            when (val list = admins) {
                null -> Loading(Modifier.fillMaxWidth().height(80.dp))
                else -> list.forEach { a ->
                    ListItem(
                        headlineContent = { Text(a.displayName ?: "Deleted user") },
                        supportingContent = { Text((a.username?.let { "@$it · " } ?: "") + if (a.role == "owner") "Owner" else "Admin") },
                        trailingContent = {
                            if (owner && a.role != "owner") TextButton(onClick = { removing = a }, enabled = !busy) {
                                Text("Remove", color = MaterialTheme.colorScheme.error)
                            }
                        },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
            if (owner) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    OutlinedTextField(username, { username = cleanUsername(it) }, Modifier.weight(1f), prefix = { Text("@") },
                        placeholder = { Text("Friend's username") }, singleLine = true)
                    Button(onClick = { act { Repo.addPageAdmin(page.id, username); username = ""; AppState.toast("Added") } },
                        enabled = !busy && validUsername(username)) { Text("Add") }
                }
                Spacer(Modifier.height(Space.lg))
                TextButton(onClick = { deleting = true }) { Text("Delete this page", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    removing?.let { a ->
        ConfirmDialog("Remove ${a.displayName ?: "this admin"}?", "They will no longer be able to use the page.", "Remove", danger = true,
            onConfirm = { act { Repo.removePageAdmin(page.id, a.id) } }, onDismiss = { removing = null })
    }
    if (deleting) TypeToConfirm(
        title = "Delete @${page.username}?",
        text = "The page, its posts and its chats are deleted for good. Type the username to confirm.",
        word = page.username,
        onConfirm = {
            scope.launch {
                attempt { Repo.deletePage(page.id) }
                    .onSuccess { AppState.toast("Deleted @${page.username}"); onDeleted() }
                    .onFailure { AppState.toast(Errors.message(it)) }
            }
        },
        onDismiss = { deleting = false },
    )
}

/** A careful yes: type a word (like the username) before the red button works. */
@Composable
private fun TypeToConfirm(title: String, text: String, word: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                Text(text)
                OutlinedTextField(typed, { typed = it.trim() }, placeholder = { Text(word) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = typed.equals(word, ignoreCase = true), onClick = { onDismiss(); onConfirm() }) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Muted words: posts and comments with them are folded away for you; nobody else is affected. */
@Composable
private fun MutedWordsSettings() {
    val me = AppState.me ?: return
    val words by com.porch.app.data.MutedWords.words.collectAsState()
    var word by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(me.id) { com.porch.app.data.MutedWords.load(me.id) }
    SectionTitle("Muted words")
    Note("Posts and comments with these words are folded away for you. Nobody else is affected, and nobody can see your list.")
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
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
        Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        words.forEach { w ->
            androidx.compose.material3.InputChip(
                selected = false, onClick = {
                    scope.launch { attempt { com.porch.app.data.MutedWords.remove(me.id, w) }.onFailure { AppState.toast(Errors.message(it)) } }
                },
                label = { Text(w) },
                trailingIcon = { Icon(androidx.compose.material.icons.Icons.Outlined.Close, "Unmute $w", Modifier.size(16.dp)) },
            )
        }
    }
}
