package com.porch.app.ui.chats

import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.data.MessageReaction
import com.porch.app.data.REACTIONS
import com.porch.app.data.reactionEmoji
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Mic
import com.porch.app.data.isMuted
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Drafts
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateFloat
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.ChatInfo
import com.porch.app.data.ChatMember
import com.porch.app.data.ChatSummary
import com.porch.app.data.Errors
import com.porch.app.data.Message
import com.porch.app.data.Repo
import com.porch.app.data.SearchResult
import com.porch.app.data.attempt
import com.porch.app.notify.Notifier
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.ConfirmDialog
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.ErrorState
import com.porch.app.ui.components.Loading
import com.porch.app.ui.components.MentionTextField
import com.porch.app.ui.components.NameLine
import com.porch.app.ui.components.ReportDialog
import com.porch.app.ui.components.RichText
import com.porch.app.ui.components.SmallLoading
import com.porch.app.ui.components.clockText
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * What we already know about a chat, so opening it shows the right name and the
 * last messages at once instead of a blank "Chat" header and a spinner.
 * Kept in memory only; the chat is always refreshed from the server too.
 */
object ChatCache {
    data class Preview(val kind: String, val title: String, val avatarUrl: String?, val username: String?, val verified: String?, val isBot: Boolean)
    data class Loaded(val info: ChatInfo?, val members: List<ChatMember>, val messages: List<Message>)
    val previews = java.util.concurrent.ConcurrentHashMap<String, Preview>()
    val loaded = java.util.concurrent.ConcurrentHashMap<String, Loaded>()
    fun clear() { previews.clear(); loaded.clear() }
}

/** All of this profile's chats, newest first. */
@Composable
fun ChatsScreen(onOpenChat: (String) -> Unit, onNewChat: () -> Unit) {
    var chats by remember { mutableStateOf<List<ChatSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val version by AppState.chatVersion.collectAsState()
    val me = AppState.me ?: return

    suspend fun load() {
        attempt { Repo.myChats() }.onSuccess { list ->
            chats = list; error = null
            list.forEach { c ->
                ChatCache.previews[c.id] = ChatCache.Preview(c.kind, c.title, if (c.kind == "direct") c.otherAvatar else c.avatarUrl,
                    c.otherUsername, if (c.kind == "direct") c.otherVerified else null, c.otherIsBot == true)
            }
        }.onFailure { error = Errors.message(it) }
        refreshing = false
    }
    LaunchedEffect(version, me.id) { load() }

    Scaffold(
        topBar = { PorchTopBar(title = { Text("Chats") }, big = true) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onNewChat, icon = { Icon(Icons.Outlined.Edit, null) }, text = { Text("New chat") })
        },
    ) { pad ->
        PullToRefreshBox(refreshing, { refreshing = true; scope.launch { load() } }, Modifier.padding(pad).fillMaxSize()) {
            when {
                error != null && chats == null -> ErrorState(error!!) { scope.launch { load() } }
                chats == null -> Loading()
                chats!!.isEmpty() -> EmptyState(Icons.Outlined.ChatBubbleOutline, "No chats yet", "Message a friend or start a group.", "New chat", onNewChat)
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(chats!!, key = { it.id }) { c ->
                        val preview = when {
                            c.lastKind == "system" -> c.lastBody.orEmpty()
                            c.lastBody.isNullOrBlank() && c.lastHasAudio == true -> if (c.lastSender == me.id) "You sent a voice message" else "Voice message"
                            c.lastBody.isNullOrBlank() && c.lastHasImage == true -> "Photo"
                            c.lastBody.isNullOrBlank() -> if (c.kind == "group") "${c.memberCount} members" else "Say hello"
                            c.lastSender == me.id -> "You: ${c.lastBody}"
                            else -> c.lastBody
                        }
                        ListItem(
                            modifier = Modifier.clickable { onOpenChat(c.id) },
                            leadingContent = { Avatar(c.picture, c.title, 52.dp) },
                            headlineContent = {
                                NameLine(c.title, if (c.kind == "direct") c.otherVerified else null, c.otherIsBot == true,
                                    style = if (c.unread > 0) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold) else MaterialTheme.typography.titleSmall)
                            },
                            supportingContent = {
                                Text(preview, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (c.unread > 0) FontWeight.SemiBold else null)
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(timeAgo(c.lastMessageAt), style = MaterialTheme.typography.labelSmall)
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (isMuted(c.mutedUntil)) Icon(Icons.Outlined.NotificationsOff, "Muted",
                                                Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (c.unread > 0) Badge(containerColor = if (isMuted(c.mutedUntil)) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error) {
                                                Text(if (c.unread > 99) "99+" else "${c.unread}")
                                            }
                                        }
                                    }
                                    ChatOptionsMenu(c.id, me.id, unread = c.unread > 0, mutedUntil = c.mutedUntil,
                                        onChanged = { scope.launch { load() } })
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * One conversation. Used inside the app and in the chat bubble window.
 * New messages arrive live; the screen marks them read while it is open.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(chatId: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, inBubble: Boolean = false) {
    val me = AppState.me
    if (me == null) { Loading(); return }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cached = remember(chatId) { ChatCache.loaded[chatId] }
    val preview = remember(chatId) { ChatCache.previews[chatId] }
    val messages = remember(chatId) { mutableStateListOf<Message>().apply { cached?.messages?.let { addAll(it) } } }
    var info by remember(chatId) { mutableStateOf(cached?.info) }
    var members by remember(chatId) { mutableStateOf(cached?.members ?: emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember(chatId) { mutableStateOf(false) }
    var olderDone by remember { mutableStateOf(false) }
    var loadingOlder by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf(TextFieldValue("")) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var sending by remember { mutableStateOf(false) }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var menuFor by remember { mutableStateOf<Message?>(null) }
    // reactions on the messages on screen: message id -> list
    var reacts by remember(chatId) { mutableStateOf<Map<Long, List<MessageReaction>>>(emptyMap()) }
    var reactTick by remember { mutableStateOf(0) }
    var reactorsFor by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Message?>(null) }
    var reporting by remember { mutableStateOf<Message?>(null) }
    var topMenu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val version by AppState.chatVersion.collectAsState()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) photo = it }
    val recorder = remember { VoiceRecorder(context) }
    var recording by remember { mutableStateOf(false) }
    var recordMs by remember { mutableStateOf(0L) }
    var nicknames by remember { mutableStateOf(false) }
    var muteDialog by remember { mutableStateOf(false) }
    var deleteChat by remember { mutableStateOf(false) }
    LaunchedEffect(recording) { while (recording) { recordMs = System.currentTimeMillis() - recorder.startedAt; delay(250) } }
    DisposableEffect(Unit) { onDispose { recorder.stop(false) } }
    fun startRecording() {
        runCatching { recorder.start() }.onSuccess { recording = true }.onFailure { AppState.toast("Couldn't start recording.") }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecording() else AppState.toast("Allow the microphone to send voice messages.")
    }

    val byId = members.associateBy { it.profileId }
    fun nameOf(id: String?): String? = byId[id]?.let { it.nickname ?: it.profile?.displayName }
    val other = members.firstOrNull { it.profileId != me.id }
    val kind = info?.kind ?: preview?.kind
    val title = if (kind == "group") info?.name ?: preview?.title ?: "Group" else other?.nickname ?: other?.profile?.displayName ?: preview?.title ?: ""
    val mine = byId[me.id]
    val shown = messages.filter { it.id > (mine?.clearedId ?: 0) }
    val avatarUrl = if (kind == "group") null else other?.profile?.avatarUrl ?: preview?.avatarUrl
    val username = other?.profile?.username ?: preview?.username
    val verified = if (kind == "group") null else other?.profile?.verified ?: preview?.verified
    val isBot = other?.profile?.isBot ?: preview?.isBot ?: false
    val amAdmin = byId[me.id]?.role == "admin"

    fun merge(list: List<Message>) {
        list.forEach { m ->
            val i = messages.indexOfFirst { it.id == m.id }
            if (i >= 0) messages[i] = m else messages.add(m)
        }
        messages.sortBy { it.id }
    }

    suspend fun markRead() {
        val last = messages.lastOrNull()?.id ?: return
        attempt { Repo.markChatRead(chatId, me.id, last) }
        // In an Android bubble the notification must stay: removing it closes the bubble.
        if (!inBubble) Notifier.clearChat(context, chatId)
        AppState.refreshCounters()
    }

    suspend fun loadAll() {
        attempt { Triple(Repo.chatInfo(chatId), Repo.chatMembers(chatId), Repo.messages(chatId)) }
            .onSuccess { (i, m, msgs) ->
                info = i; members = m; messages.clear(); merge(msgs); olderDone = msgs.size < 40; error = null
                ChatCache.loaded[chatId] = ChatCache.Loaded(i, m, msgs)
                if (i == null) error = "This chat isn't available. You may have left it."
            }
            .onFailure { error = Errors.message(it) }
        loaded = true
        markRead()
    }

    LaunchedEffect(chatId, me.id) { loadAll() }
    LaunchedEffect(version) {
        if (!loaded || version == 0) return@LaunchedEffect
        val last = messages.lastOrNull()?.id ?: 0
        attempt { Repo.messagesAfter(chatId, last) to Repo.messages(chatId) }
            .onSuccess { (newer, recent) -> merge(recent); merge(newer) }
        attempt { Repo.chatMembers(chatId) }.onSuccess { members = it }
        markRead()
    }
    // Reactions: reload when messages change, chat activity arrives, or you react.
    LaunchedEffect(messages.size, messages.lastOrNull()?.id, version, reactTick) {
        val ids = messages.takeLast(200).map { it.id }
        reacts = Repo.messageReactions(ids).groupBy { it.messageId }
    }
    fun react(m: Message, emoji: String) {
        val had = reacts[m.id]?.firstOrNull { it.profileId == me.id }?.emoji
        scope.launch {
            attempt { Repo.setMessageReaction(m.id, me.id, if (had == emoji) null else emoji) }
                .onSuccess { reactTick++ }
                .onFailure { AppState.toast(Errors.message(it)) }
        }
    }

    // Scroll to the newest message when one arrives and the person is near the bottom.
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) {
            val atBottom = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 3 } ?: true
            if (atBottom || messages.last().senderId == me.id) listState.animateScrollToItem(messages.size)
        }
    }
    // Load older messages when scrolled to the top.
    LaunchedEffect(listState.firstVisibleItemIndex, loaded) {
        if (loaded && !olderDone && !loadingOlder && listState.firstVisibleItemIndex == 0 && messages.isNotEmpty()) {
            loadingOlder = true
            attempt { Repo.messages(chatId, beforeId = messages.first().id) }
                .onSuccess { older -> olderDone = older.size < 40; merge(older); if (older.isNotEmpty()) listState.scrollToItem(older.size) }
            loadingOlder = false
        }
    }
    // While this chat is on screen, don't show notifications for it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(chatId, lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> { Notifier.visibleChatId = chatId; if (!inBubble) Notifier.clearChat(context, chatId) }
                Lifecycle.Event.ON_PAUSE -> if (Notifier.visibleChatId == chatId) Notifier.visibleChatId = null
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); if (Notifier.visibleChatId == chatId) Notifier.visibleChatId = null }
    }

    fun sendVoice() {
        val clip = recorder.stop(true)
        recording = false
        if (clip == null) return
        sending = true
        scope.launch {
            attempt { Repo.sendVoice(chatId, me.id, clip.first, clip.second, replyTo?.id) }
                .onSuccess { merge(listOf(it)); replyTo = null; markRead() }
                .onFailure { AppState.toast(Errors.message(it)) }
            sending = false
        }
    }

    fun send() {
        val body = text.text.trim()
        if ((body.isEmpty() && photo == null) || sending) return
        sending = true
        scope.launch {
            val editingNow = editing
            attempt {
                if (editingNow != null) {
                    Repo.editMessage(editingNow.id, body)
                    merge(listOf(editingNow.copy(body = body, editedAt = java.time.Instant.now().toString())))
                } else {
                    val url = photo?.let { uri ->
                        val (bytes, gif) = withContext(Dispatchers.IO) { readPhoto(context, uri) }
                        Repo.uploadPhoto(me.id, bytes, gif)
                    }
                    merge(listOf(Repo.sendMessage(chatId, me.id, body, replyTo?.id, url)))
                }
            }.onSuccess { text = TextFieldValue(""); photo = null; replyTo = null; editing = null; markRead() }
                .onFailure { AppState.toast(Errors.message(it)) }
            sending = false
        }
    }

    Scaffold(
        topBar = {
            PorchTopBar(
                navigationIcon = { if (!inBubble) BackButton(onBack) },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(enabled = kind != "group" && username != null) { username?.let(onOpenProfile) }) {
                        Avatar(avatarUrl, title.ifEmpty { " " }, 36.dp)
                        Spacer(Modifier.width(Space.md))
                        Column {
                            if (title.isNotEmpty()) NameLine(title, verified, isBot)
                            val sub = when {
                                kind == "group" && members.isNotEmpty() -> "${members.size} members"
                                kind != "group" && username != null -> "@$username"
                                else -> null
                            }
                            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    if (info != null) Box {
                        IconButton(onClick = { topMenu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(topMenu, { topMenu = false }) {
                            if (isMuted(mine?.mutedUntil)) DropdownMenuItem(text = { Text("Unmute") }, onClick = {
                                topMenu = false
                                scope.launch { attempt { Repo.unmuteChat(chatId, me.id) }.onSuccess { members = Repo.chatMembers(chatId) } }
                            }) else DropdownMenuItem(text = { Text("Mute") }, onClick = { topMenu = false; muteDialog = true })
                            DropdownMenuItem(text = { Text("Nicknames") }, onClick = { topMenu = false; nicknames = true })
                            DropdownMenuItem(text = { Text("Delete conversation") }, onClick = { topMenu = false; deleteChat = true })
                            if (info?.kind == "group") {
                                DropdownMenuItem(text = { Text("Members") }, onClick = { topMenu = false; showMembers = true })
                                if (amAdmin) DropdownMenuItem(text = { Text("Rename group") }, onClick = { topMenu = false; renaming = true })
                                DropdownMenuItem(text = { Text("Leave group") }, onClick = { topMenu = false; leaving = true })
                            } else if (other?.profile != null) {
                                DropdownMenuItem(text = { Text("View profile") }, onClick = { topMenu = false; onOpenProfile(other.profile.username) })
                            }
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            when {
                error != null && messages.isEmpty() -> ErrorState(error!!) { scope.launch { loadAll() } }
                !loaded && messages.isEmpty() -> ChatSkeleton(Modifier.weight(1f).fillMaxWidth())
                else -> {
                    LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        item { if (loadingOlder) SmallLoading() else if (shown.isEmpty()) EmptyState(Icons.Outlined.ChatBubbleOutline, "No messages yet", "Say hello!") }
                        items(shown, key = { it.id }) { m ->
                            val idx = shown.indexOf(m)
                            val prev = shown.getOrNull(idx - 1)
                            if (prev == null || dateText(prev.createdAt) != dateText(m.createdAt)) {
                                Text(dateText(m.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = Space.sm), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                            val mine = m.senderId == me.id
                            val showName = info?.kind == "group" && !mine && (prev?.senderId != m.senderId || prev?.kind == "system")
                            val quoted = m.replyTo?.let { r -> messages.firstOrNull { it.id == r } }
                            if (m.kind == "system") ChatEventLine(m.body) else Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                                Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 300.dp)) {
                                    if (showName) Text(nameOf(m.senderId) ?: "Someone", style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = Space.sm, top = Space.sm).clickable {
                                            members.firstOrNull { it.profileId == m.senderId }?.profile?.let { onOpenProfile(it.username) }
                                        })
                                    Surface(
                                        color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        shape = RoundedCornerShape(20.dp, 20.dp, if (mine) 6.dp else 20.dp, if (mine) 20.dp else 6.dp),
                                        modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { if (m.deletedAt == null) menuFor = m }),
                                    ) {
                                        Column(Modifier.padding(horizontal = Space.md, vertical = Space.sm)) {
                                            if (quoted != null) {
                                                Text("↪ ${nameOf(quoted.senderId) ?: ""}: ${quoted.body.ifBlank { if (quoted.audioUrl != null) "Voice message" else "Photo" }}",
                                                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                            }
                                            if (m.deletedAt != null) {
                                                Text("Message deleted", style = MaterialTheme.typography.bodyMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                                            } else {
                                                m.imageUrl?.let {
                                                    AsyncImage(it, "Photo", contentScale = ContentScale.Crop,
                                                        modifier = Modifier.padding(vertical = Space.xs).heightIn(max = 260.dp).clip(MaterialTheme.shapes.medium))
                                                }
                                                m.audioUrl?.let { VoicePlayer(it, (m.audioMs ?: 0).toLong(), androidx.compose.material3.LocalContentColor.current) }
                                                if (m.body.isNotBlank()) RichText(m.body, onMention = onOpenProfile, style = MaterialTheme.typography.bodyLarge)
                                            }
                                        }
                                    }
                                    val mr = reacts[m.id].orEmpty()
                                    if (mr.isNotEmpty() && m.deletedAt == null) {
                                        Row(
                                            Modifier.offset(y = (-6).dp).padding(horizontal = Space.sm)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                                .clickable { reactorsFor = m.id }
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            mr.groupBy { it.emoji }.toList().sortedByDescending { it.second.size }.take(3)
                                                .forEach { (e, _) -> Text(reactionEmoji(e), fontSize = 13.sp) }
                                            if (mr.size > 1) Text(" ${mr.size}", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    val seen = mine && m == shown.last() && info?.kind == "direct" && (other?.lastReadId ?: 0) >= m.id
                                    Text(clockText(m.createdAt) + (if (m.editedAt != null && m.deletedAt == null) " · edited" else "") + (if (seen) " · Seen" else ""),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = Space.sm))
                                }
                            }
                        }
                    }
                    // Composer
                    if (replyTo != null || editing != null) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (editing != null) "Editing message" else "Replying to ${nameOf(replyTo?.senderId) ?: ""}: ${replyTo?.body?.ifBlank { "Voice message or photo" }}",
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { replyTo = null; if (editing != null) { editing = null; text = TextFieldValue("") } }) { Icon(Icons.Filled.Close, "Cancel") }
                        }
                    }
                    if (photo != null) {
                        Box(Modifier.padding(horizontal = Space.md)) {
                            AsyncImage(photo, "Chosen photo", contentScale = ContentScale.Crop, modifier = Modifier.size(96.dp).clip(MaterialTheme.shapes.medium))
                            IconButton(onClick = { photo = null }, modifier = Modifier.align(Alignment.TopEnd)) { Icon(Icons.Filled.Close, "Remove photo") }
                        }
                    }
                    if (recording) Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { recorder.stop(false); recording = false }) { Icon(Icons.Outlined.Delete, "Cancel recording") }
                        Box(Modifier.size(10.dp).clip(CircleShape).background(com.porch.app.ui.theme.LikeRed))
                        Spacer(Modifier.width(Space.sm))
                        Text("Recording ${voiceTime(recordMs)}", modifier = Modifier.weight(1f))
                        FilledIconButton(onClick = { sendVoice() }) { Icon(Icons.AutoMirrored.Filled.Send, "Send voice message") }
                    } else Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                        if (editing == null) IconButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                            Icon(Icons.Outlined.AddPhotoAlternate, "Add a photo or GIF", tint = MaterialTheme.colorScheme.primary)
                        }
                        MentionTextField(text, { text = it }, "Message…", Modifier.weight(1f), chatId = chatId, maxLines = 5, maxLength = 2000, pill = true)
                        Spacer(Modifier.width(Space.xs))
                        if (editing == null && text.text.isBlank() && photo == null) {
                            IconButton(onClick = {
                                if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) ==
                                    android.content.pm.PackageManager.PERMISSION_GRANTED) startRecording()
                                else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                            }) { Icon(Icons.Outlined.Mic, "Record a voice message", tint = MaterialTheme.colorScheme.primary) }
                        } else FilledIconButton(onClick = { send() }, enabled = !sending && (text.text.isNotBlank() || photo != null)) {
                            Icon(Icons.AutoMirrored.Filled.Send, "Send")
                        }
                    }
                }
            }
        }
    }

    if (nicknames) NicknamesDialog(chatId, members, onChanged = { scope.launch { attempt { Repo.chatMembers(chatId) }.onSuccess { members = it } } },
        onDismiss = { nicknames = false })
    if (muteDialog) AlertDialog(
        onDismissRequest = { muteDialog = false },
        title = { Text("Mute notifications") },
        confirmButton = { TextButton(onClick = { muteDialog = false }) { Text("Cancel") } },
        text = {
            Column {
                listOf("For 1 hour" to 1, "For 8 hours" to 8, "For 1 week" to 168, "Until I turn it back on" to null).forEach { (label, h) ->
                    ListItem(headlineContent = { Text(label) }, modifier = Modifier.clickable {
                        muteDialog = false
                        scope.launch {
                            attempt { Repo.muteChat(chatId, me.id, h) }.onSuccess { members = Repo.chatMembers(chatId) }
                                .onFailure { AppState.toast(Errors.message(it)) }
                        }
                    })
                }
            }
        },
    )
    if (deleteChat) ConfirmDialog("Delete conversation?", "It's cleared for you only. The others still have it.", "Delete", danger = true,
        onConfirm = {
            scope.launch {
                attempt { Repo.clearChat(chatId) }.onSuccess { ChatCache.loaded.remove(chatId); onBack() }
                    .onFailure { AppState.toast(Errors.message(it)) }
            }
        },
        onDismiss = { deleteChat = false })

    reactorsFor?.let { id ->
        val list = reacts[id].orEmpty()
        AlertDialog(
            onDismissRequest = { reactorsFor = null },
            confirmButton = { TextButton(onClick = { reactorsFor = null }) { Text("Close") } },
            title = { Text("Reactions") },
            text = {
                Column {
                    list.forEach { r ->
                        val who = members.firstOrNull { it.profile?.id == r.profileId }?.profile
                        Row(Modifier.fillMaxWidth().clickable { reactorsFor = null; who?.let { onOpenProfile(it.username) } }.padding(vertical = Space.sm),
                            verticalAlignment = Alignment.CenterVertically) {
                            Avatar(who?.avatarUrl, who?.displayName ?: "?", 32.dp)
                            Spacer(Modifier.width(Space.md))
                            Text(if (r.profileId == me.id) "You" else (nameOf(r.profileId) ?: "Someone"), Modifier.weight(1f))
                            Text(reactionEmoji(r.emoji), fontSize = 18.sp)
                        }
                    }
                }
            },
        )
    }
    menuFor?.let { m ->
        val mine = m.senderId == me.id
        AlertDialog(
            onDismissRequest = { menuFor = null },
            confirmButton = { TextButton(onClick = { menuFor = null }) { Text("Close") } },
            text = {
                Column {
                    // quick reactions
                    val myEmoji = reacts[m.id]?.firstOrNull { it.profileId == me.id }?.emoji
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        REACTIONS.forEach { (key, emoji) ->
                            Box(
                                Modifier.size(42.dp).clip(CircleShape)
                                    .background(if (myEmoji == key) MaterialTheme.colorScheme.surfaceContainerHighest else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable { react(m, key); menuFor = null },
                                contentAlignment = Alignment.Center,
                            ) { Text(emoji, fontSize = 22.sp) }
                        }
                    }
                    ListItem(headlineContent = { Text("Reply") }, modifier = Modifier.clickable { replyTo = m; editing = null; menuFor = null })
                    if (m.body.isNotBlank()) ListItem(headlineContent = { Text("Copy text") }, modifier = Modifier.clickable { clipboard.setText(AnnotatedString(m.body)); menuFor = null })
                    if (mine && m.body.isNotBlank()) ListItem(headlineContent = { Text("Edit") }, modifier = Modifier.clickable { editing = m; replyTo = null; text = TextFieldValue(m.body); menuFor = null })
                    if (mine) ListItem(headlineContent = { Text("Delete") }, modifier = Modifier.clickable { deleting = m; menuFor = null })
                    if (!mine) ListItem(headlineContent = { Text("Report") }, modifier = Modifier.clickable { reporting = m; menuFor = null })
                }
            },
        )
    }
    deleting?.let { m ->
        ConfirmDialog("Delete message?", "It will show as \"Message deleted\" for everyone.", "Delete", danger = true,
            onConfirm = { scope.launch { attempt { Repo.deleteMessage(m.id) }.onSuccess { merge(listOf(m.copy(deletedAt = java.time.Instant.now().toString()))) }.onFailure { AppState.toast(Errors.message(it)) } } },
            onDismiss = { deleting = null })
    }
    reporting?.let { m ->
        ReportDialog(onDismiss = { reporting = null }) { cat, reason -> attempt { Repo.report(me.id, messageId = m.id, category = cat, reason = reason) } }
    }
    if (leaving) {
        ConfirmDialog("Leave this group?", "You won't get its messages any more.", "Leave", danger = true,
            onConfirm = { scope.launch { attempt { Repo.leaveChat(chatId) }.onSuccess { AppState.bumpChats(); onBack() }.onFailure { AppState.toast(Errors.message(it)) } } },
            onDismiss = { leaving = false })
    }
    if (renaming) {
        var name by remember { mutableStateOf(info?.name ?: "") }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename group") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Group name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    renaming = false
                    scope.launch { attempt { Repo.renameGroupChat(chatId, name.trim()) }.onSuccess { info = info?.copy(name = name.trim()) }.onFailure { AppState.toast(Errors.message(it)) } }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (showMembers) {
        var adding by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showMembers = false },
            title = { Text("Members") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(members, key = { it.profileId }) { mem ->
                        ListItem(
                            leadingContent = { Avatar(mem.profile?.avatarUrl, mem.profile?.displayName ?: "?", 36.dp) },
                            headlineContent = { Text(mem.profile?.displayName ?: "Someone") },
                            supportingContent = { Text(if (mem.role == "admin") "Admin" else "@${mem.profile?.username ?: ""}") },
                            trailingContent = {
                                if (amAdmin && mem.profileId != me.id) TextButton(onClick = {
                                    scope.launch {
                                        attempt { Repo.removeGroupMember(chatId, mem.profileId) }
                                            .onSuccess { members = members.filter { it.profileId != mem.profileId } }
                                            .onFailure { AppState.toast(Errors.message(it)) }
                                    }
                                }) { Text("Remove") }
                            },
                            modifier = Modifier.clickable { mem.profile?.let { showMembers = false; onOpenProfile(it.username) } },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMembers = false }) { Text("Done") } },
            dismissButton = { if (amAdmin) TextButton(onClick = { adding = true }) { Text("Add people") } },
        )
        if (adding) PeoplePicker(
            title = "Add to group", multi = false, exclude = members.map { it.profileId }.toSet(),
            onDismiss = { adding = false },
        ) { picked ->
            adding = false
            scope.launch {
                picked.forEach { p -> attempt { Repo.addGroupMember(chatId, p.id) }.onFailure { AppState.toast(Errors.message(it)) } }
                attempt { Repo.chatMembers(chatId) }.onSuccess { members = it }
            }
        }
    }
}

data class PickedPerson(val id: String, val name: String, val avatar: String?)

/** Search for people (friends first) and pick one or several. */
@Composable
fun PeoplePicker(title: String, multi: Boolean, exclude: Set<String> = emptySet(), onDismiss: () -> Unit, onPicked: (List<PickedPerson>) -> Unit) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PickedPerson>>(emptyList()) }
    val chosen = remember { mutableStateListOf<PickedPerson>() }
    LaunchedEffect(q) {
        delay(250)
        results = if (q.isBlank()) {
            runCatching { Repo.friendLists().filter { it.relation == "friends" }.map { PickedPerson(it.id, it.displayName, it.avatarUrl) } }.getOrDefault(emptyList())
        } else {
            runCatching { Repo.search(q, "people").map { r: SearchResult -> PickedPerson(r.id, r.title, r.imageUrl) } }.getOrDefault(emptyList())
        }.filter { it.id !in exclude && it.id != AppState.me?.id }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(q, { q = it.take(40) }, singleLine = true, placeholder = { Text("Search people") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth())
                if (q.isBlank()) Text("Your friends", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = Space.sm))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(results, key = { it.id }) { p ->
                        val on = chosen.any { it.id == p.id }
                        ListItem(
                            leadingContent = { Avatar(p.avatar, p.name, 36.dp) },
                            headlineContent = { Text(p.name) },
                            trailingContent = { if (multi) Checkbox(on, { if (on) chosen.removeAll { it.id == p.id } else chosen.add(p) }) },
                            modifier = Modifier.clickable {
                                if (!multi) onPicked(listOf(p)) else if (on) chosen.removeAll { it.id == p.id } else chosen.add(p)
                            },
                        )
                    }
                }
            }
        },
        confirmButton = { if (multi) TextButton(enabled = chosen.isNotEmpty(), onClick = { onPicked(chosen.toList()) }) { Text("Next (${chosen.size})") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Start a chat with one person, or make a group. */
@Composable
fun NewChatScreen(onBack: () -> Unit, onOpened: (String) -> Unit) {
    var group by remember { mutableStateOf(false) }
    var groupPeople by remember { mutableStateOf<List<PickedPerson>?>(null) }
    var groupName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun open(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            attempt { block() }.onSuccess { AppState.bumpChats(); onOpened(it) }.onFailure { AppState.toast(Errors.message(it)) }
            busy = false
        }
    }

    Scaffold(topBar = { PorchTopBar(title = { Text("New chat") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ListItem(
                leadingContent = { Icon(Icons.Outlined.GroupAdd, null) },
                headlineContent = { Text("New group") },
                supportingContent = { Text("Chat with several people at once") },
                modifier = Modifier.clickable { group = true },
            )
            if (busy) SmallLoading()
            var q by remember { mutableStateOf("") }
            var results by remember { mutableStateOf<List<PickedPerson>?>(null) }
            LaunchedEffect(q) {
                delay(250)
                results = if (q.isBlank()) runCatching { Repo.friendLists().filter { it.relation == "friends" }.map { PickedPerson(it.id, it.displayName, it.avatarUrl) } }.getOrNull()
                else runCatching { Repo.search(q, "people").map { PickedPerson(it.id, it.title, it.imageUrl) } }.getOrNull()
                results = results?.filter { it.id != AppState.me?.id }
            }
            OutlinedTextField(q, { q = it.take(40) }, singleLine = true, placeholder = { Text("Who do you want to message?") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth().padding(Space.lg))
            LazyColumn {
                items(results.orEmpty(), key = { it.id }) { p ->
                    ListItem(
                        leadingContent = { Avatar(p.avatar, p.name, 44.dp) },
                        headlineContent = { Text(p.name) },
                        modifier = Modifier.clickable { open { Repo.startDirectChat(p.id) } },
                    )
                }
                if (results?.isEmpty() == true) item {
                    EmptyState(Icons.Filled.Search, if (q.isBlank()) "No friends yet" else "No one found", "Search for someone by name or @username.")
                }
            }
        }
    }
    if (group && groupPeople == null) {
        PeoplePicker("Choose people", multi = true, onDismiss = { group = false }) { groupPeople = it }
    }
    groupPeople?.let { people ->
        AlertDialog(
            onDismissRequest = { groupPeople = null; group = false },
            title = { Text("Name your group") },
            text = {
                Column {
                    OutlinedTextField(groupName, { groupName = it.take(60) }, singleLine = true, label = { Text("Group name") })
                    Text(people.joinToString { it.name }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Space.sm))
                }
            },
            confirmButton = {
                TextButton(enabled = groupName.isNotBlank() && !busy, onClick = {
                    open { Repo.createGroupChat(groupName.trim(), people.map { it.id }) }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { groupPeople = null; group = false }) { Text("Cancel") } },
        )
    }
}


/** Soft grey message shapes shown for a moment while a chat opens for the first time. */
@Composable
private fun ChatSkeleton(modifier: Modifier = Modifier) {
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "skeleton")
    val alpha by pulse.animateFloat(
        0.35f, 0.7f,
        androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(800), androidx.compose.animation.core.RepeatMode.Reverse),
        label = "alpha",
    )
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = alpha)
    Column(modifier.padding(horizontal = Space.md, vertical = Space.lg), verticalArrangement = Arrangement.spacedBy(Space.sm, Alignment.Bottom)) {
        listOf(0.55f to false, 0.4f to false, 0.62f to true, 0.35f to true, 0.5f to false).forEach { (w, mine) ->
            Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth(w).height(36.dp).background(color, shape))
            }
        }
    }
}


/** The ⋯ menu for a chat: read/unread, mute, delete for me. Used in the list and the chat screen. */
@Composable
fun ChatOptionsMenu(chatId: String, meId: String, unread: Boolean, mutedUntil: String?, onChanged: () -> Unit, onDeleted: () -> Unit = onChanged) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var muteOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun run(block: suspend () -> Unit) {
        open = false; muteOpen = false
        scope.launch {
            attempt { block() }.onSuccess { onChanged() }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreHoriz, "Chat options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false; muteOpen = false }) {
            if (unread) DropdownMenuItem(text = { Text("Mark as read") }, leadingIcon = { Icon(Icons.Outlined.Drafts, null) },
                onClick = { run { Repo.setChatUnread(chatId, meId, false) } })
            else DropdownMenuItem(text = { Text("Mark as unread") }, leadingIcon = { Icon(Icons.Outlined.MarkEmailUnread, null) },
                onClick = { run { Repo.setChatUnread(chatId, meId, true) } })
            if (isMuted(mutedUntil)) DropdownMenuItem(text = { Text("Unmute") }, leadingIcon = { Icon(Icons.Outlined.Notifications, null) },
                onClick = { run { Repo.unmuteChat(chatId, meId) } })
            else DropdownMenuItem(text = { Text("Mute") }, leadingIcon = { Icon(Icons.Outlined.NotificationsOff, null) },
                onClick = { muteOpen = !muteOpen })
            if (muteOpen) {
                listOf("For 1 hour" to 1, "For 8 hours" to 8, "For 1 week" to 168, "Until I turn it back on" to null).forEach { (label, h) ->
                    DropdownMenuItem(text = { Text(label, style = MaterialTheme.typography.bodyMedium) }, modifier = Modifier.padding(start = Space.lg),
                        onClick = { run { Repo.muteChat(chatId, meId, h) } })
                }
            }
            DropdownMenuItem(
                text = { Text("Delete conversation", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { open = false; confirmDelete = true },
            )
        }
    }
    if (confirmDelete) {
        ConfirmDialog("Delete conversation?", "It's cleared for you only. The others still have it.", "Delete", danger = true,
            onConfirm = {
                scope.launch {
                    attempt { Repo.clearChat(chatId) }
                        .onSuccess { ChatCache.loaded.remove(chatId); onDeleted() }
                        .onFailure { AppState.toast(Errors.message(it)) }
                }
            },
            onDismiss = { confirmDelete = false })
    }
}
