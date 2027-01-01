package com.porch.app.ui.chats

import androidx.compose.foundation.layout.statusBarsPadding
import com.porch.app.ui.components.PorchIcons
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import com.porch.app.ui.components.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.ChatMember
import com.porch.app.data.Errors
import com.porch.app.data.Message
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.ConfirmDialog
import kotlinx.coroutines.launch

/** What the chat's info screen can do; each is null when it doesn't apply to you here. */
class ChatInfoActions(
    val onProfile: (() -> Unit)?,
    val onSearch: () -> Unit,
    val onCustomize: () -> Unit,
    val onNicknames: () -> Unit,
    val onMute: () -> Unit,
    val onUnmute: () -> Unit,
    val onMembers: (() -> Unit)?,
    val onOpenMember: (String) -> Unit,
    val onPinned: () -> Unit,
    val onJump: (Long) -> Unit,
    val onIgnore: (() -> Unit)?,
    val onTimer: (() -> Unit)?,
    val onRename: (() -> Unit)?,
    val onGroupPhoto: (() -> Unit)?,
    val onRemoveGroupPhoto: (() -> Unit)?,
    val onOpenApp: (() -> Unit)?,
    val onDelete: () -> Unit,
    val onLeave: (() -> Unit)?,
)

/**
 * Chat info, like Messenger: the picture and name, round buttons (profile, nicknames,
 * search, customize), members, the photos sent here, then every setting of the chat.
 * Replaces the long "⋮" menu (it ran under the chat heads in the floating window).
 */
@Composable
fun ChatInfoScreen(
    chatId: String,
    clearedId: Long,
    meId: String,
    title: String,
    subtitle: String?,
    avatarUrl: String?,
    isGroup: Boolean,
    members: List<ChatMember>,
    other: ChatMember?,
    pinnedCount: Int,
    muted: Boolean,
    /** "until 9:18 PM", while muted. */
    mutedTill: String? = null,
    ignored: Boolean?,
    timerLabel: String,
    actions: ChatInfoActions,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    var photos by remember(chatId) { mutableStateOf<List<Message>?>(null) }
    var allPhotos by remember(chatId) { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Message?>(null) }
    var blocked by remember(other?.profileId) { mutableStateOf<Boolean?>(null) }
    var confirmBlock by remember { mutableStateOf(false) }
    LaunchedEffect(chatId, allPhotos) {
        photos = attempt { Repo.chatPhotos(chatId, clearedId, if (allPhotos) 90 else 9) }.getOrDefault(emptyList())
    }
    LaunchedEffect(other?.profileId) {
        val id = other?.profileId
        if (!isGroup && id != null) blocked = runCatching { Repo.isBlocked(meId, id) }.getOrNull()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(PorchIcons.Back, "Back to the chat") }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                // picture and name
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(avatarUrl, title.ifEmpty { " " }, 104.dp)
                    Spacer(Modifier.height(14.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    subtitle?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                }
                Spacer(Modifier.height(20.dp))
                // round buttons
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (actions.onProfile != null) RoundAction(PorchIcons.Person, "Profile", actions.onProfile)
                    else if (actions.onMembers != null) RoundAction(PorchIcons.People, "Members", actions.onMembers)
                    RoundAction(PorchIcons.Text, "Nicknames", actions.onNicknames)
                    RoundAction(PorchIcons.Search, "Search", actions.onSearch)
                    RoundAction(PorchIcons.Palette, "Customize", actions.onCustomize)
                    RoundAction(if (muted) PorchIcons.BellOff else PorchIcons.Bell, if (muted) "Unmute" else "Mute",
                        if (muted) actions.onUnmute else actions.onMute)
                }

                // members (groups)
                if (isGroup && members.isNotEmpty()) {
                    SectionHead("${members.size} members", if (actions.onMembers != null) "See all" else null, actions.onMembers)
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(members.sortedByDescending { if (it.creator) 2 else if (it.role == "admin") 1 else 0 }, key = { it.profileId }) { m ->
                            val p = m.profile
                            Column(Modifier.width(68.dp).clip(RoundedCornerShape(12.dp)).clickable(enabled = p != null) { actions.onOpenMember(m.profileId) },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Avatar(p?.avatarUrl, p?.displayName ?: "?", 56.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(if (m.profileId == meId) "You" else m.nickname ?: p?.displayName?.substringBefore(' ') ?: "",
                                    style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                groupRole(m)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                            }
                        }
                    }
                }

                // photos sent here
                SectionHead("Chat info", null, null)
                InfoRow(PorchIcons.Pin, "Pinned messages", when (pinnedCount) { 0 -> "None yet"; 1 -> "1 message"; else -> "$pinnedCount messages" }, onClick = actions.onPinned)
                val list = photos
                when {
                    list == null -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
                    list.isEmpty() -> InfoRow(PorchIcons.Photo, "No photos yet", "Photos you send each other show here.", onClick = null)
                    else -> {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            list.chunked(3).forEach { row ->
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    row.forEach { m -> MediaTile(m, Modifier.weight(1f)) { viewing = m } }
                                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                        if (!allPhotos && list.size >= 9) InfoRow(PorchIcons.Photos, "View all photos", null) { allPhotos = true }
                    }
                }

                SectionHead("Actions", null, null)
                if (muted) InfoRow(PorchIcons.BellOff, "Unmute ${if (isGroup) "this group" else title}", "Muted ${mutedTill.orEmpty()}".trim(), onClick = actions.onUnmute)
                else InfoRow(PorchIcons.Bell, "Mute ${if (isGroup) "this group" else title}", "Notifications are on", onClick = actions.onMute)
                actions.onTimer?.let { InfoRow(PorchIcons.Timer, "Disappearing messages", timerLabel, onClick = it) }
                if (ignored != null) actions.onIgnore?.let {
                    InfoRow(if (ignored) PorchIcons.Inbox else PorchIcons.Hide, if (ignored) "Move to inbox" else "Ignore chat",
                        if (ignored) null else "Moves it out of your inbox and silences it", onClick = it)
                }
                actions.onRename?.let { InfoRow(PorchIcons.Edit, "Rename group", null, onClick = it) }
                actions.onGroupPhoto?.let { InfoRow(PorchIcons.AddPhoto, if (avatarUrl != null) "Change group photo" else "Add group photo", null, onClick = it) }
                actions.onRemoveGroupPhoto?.let { InfoRow(PorchIcons.RemovePhoto, "Remove group photo", null, onClick = it) }
                actions.onOpenApp?.let { InfoRow(PorchIcons.Open, "Open in Porch", null, onClick = it) }

                SectionHead("Privacy and support", null, null)
                if (!isGroup && other != null && blocked != null) InfoRow(PorchIcons.Block,
                    if (blocked == true) "Unblock" else "Block", if (blocked == true) "They can message you again" else "They can't message you or see your posts") {
                    if (blocked == true) scope.launch {
                        attempt { Repo.setBlocked(meId, other.profileId, false) }
                            .onSuccess { blocked = false; AppState.toast("Unblocked") }.onFailure { AppState.toast(Errors.message(it)) }
                    } else confirmBlock = true
                }
                InfoRow(PorchIcons.Trash, "Delete conversation", "Clears it for you only", danger = true, onClick = actions.onDelete)
                actions.onLeave?.let { InfoRow(PorchIcons.Leave, "Leave group", null, danger = true, onClick = it) }
                Spacer(Modifier.height(24.dp).navigationBarsPadding())
            }
        }
    }

    viewing?.let { m ->
        val all = remember(m) { photos.orEmpty().filter { it.video == null }.flatMap { x -> x.photoUrls.map { it to x.id } } }
        val start = all.indexOfFirst { it.second == m.id }
        if (start >= 0) com.porch.app.ui.components.PhotoViewer(all.map { it.first }, start, onDismiss = { viewing = null }, link = { attachmentUrl(it) }) { at ->
            TextButton(onClick = { viewing = null; actions.onJump(all[at].second) }) { Text("Go to message") }
        }
    }
    if (confirmBlock && other != null) ConfirmDialog(
        "Block ${title}?", "They won't be able to message you, see your posts or find your profile. They aren't told.", "Block", danger = true,
        onConfirm = {
            confirmBlock = false
            scope.launch {
                attempt { Repo.setBlocked(meId, other.profileId, true) }
                    .onSuccess { blocked = true; AppState.toast("Blocked") }.onFailure { AppState.toast(Errors.message(it)) }
            }
        },
        onDismiss = { confirmBlock = false },
    )
}

@Composable
private fun RoundAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.width(72.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(24.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SectionHead(title: String, action: String?, onAction: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 24.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, sub: String?, danger: Boolean = false, onClick: (() -> Unit)?) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun MediaTile(m: Message, modifier: Modifier, onClick: () -> Unit) {
    val url = attachmentUrl(m.imageUrl)
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).clickable(onClick = onClick)) {
        if (url != null) AsyncImage(url, "Photo", contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        if (m.additionalImageUrls.isNotEmpty()) Text("+${m.additionalImageUrls.size}", style = MaterialTheme.typography.labelMedium,
            color = androidx.compose.ui.graphics.Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
    }
}
