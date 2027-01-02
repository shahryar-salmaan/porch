package com.porch.app.ui.chats

import com.porch.app.ui.components.PhotoEdits
import com.porch.app.ui.components.changed
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.SheetSearch
import com.porch.app.ui.components.SheetHeading
import com.porch.app.ui.components.SheetNote
import com.porch.app.ui.components.PickMark
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.settings.Pick
import com.porch.app.ui.settings.PickList
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.ColumnScope
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.animation.togetherWith
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.porch.app.ui.components.MAX_PHOTOS
import com.porch.app.ui.components.readChatPhoto
import com.porch.app.ui.components.shimmer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.sp
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.data.MessageReaction
import com.porch.app.data.ReactionTap
import com.porch.app.data.settle
import com.porch.app.data.withMine
import com.porch.app.data.withPending
import com.porch.app.data.reactionEmoji
import androidx.compose.foundation.shape.CircleShape
import com.porch.app.data.isMuted
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.animation.core.animateFloat
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Badge
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import com.porch.app.data.AppState
import com.porch.app.data.withRow
import com.porch.app.data.ChatInfo
import com.porch.app.data.ChatMember
import com.porch.app.data.ChatSummary
import com.porch.app.data.Errors
import com.porch.app.data.MentionSuggestion
import com.porch.app.data.Message
import com.porch.app.data.Repo
import com.porch.app.data.markFor
import com.porch.app.data.Outbox
import com.porch.app.data.Pending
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
import com.porch.app.ui.components.PillTabs
import com.porch.app.ui.components.ReportDialog
import com.porch.app.ui.components.RichText
import com.porch.app.ui.components.SmallLoading
import com.porch.app.ui.components.clockText
import com.porch.app.ui.components.dateText
import com.porch.app.ui.components.readPhoto
import com.porch.app.ui.components.timeAgo
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Runs [act] when a key changes, before that change is drawn. For keeping a list at its newest row: asked any later
 * (a LaunchedEffect), the list is first drawn once with the new row out of sight, then jumps, and its rows can't glide.
 */
@Composable
internal fun BeforeDrawing(vararg keys: Any?, act: () -> Unit) =
    DisposableEffect(*keys) { act(); onDispose { } }

/**
 * What we already know about a chat, so opening it shows the right name and the
 * last messages at once instead of a blank "Chat" header and a spinner.
 * Kept in memory only; the chat is always refreshed from the server too.
 */
object ChatCache {
    data class Preview(val kind: String, val title: String, val avatarUrl: String?, val username: String?, val verified: String?, val isBot: Boolean)
    @kotlinx.serialization.Serializable
    data class Loaded(val info: ChatInfo?, val members: List<ChatMember>, val messages: List<Message>,
        /** Reactions on them; null in copies saved before they were kept. */
        val reactions: List<MessageReaction>? = null)

    /** What we had last time: from memory, or from the phone's offline copy. */
    fun saved(context: android.content.Context, profileId: String, chatId: String): Loaded? {
        val value = loaded[chatId]
            ?: com.porch.app.data.OfflineStore.load(context, profileId, "chat-$chatId", Loaded.serializer())
            ?: return null
        value.reactions?.let { r -> reactions.putIfAbsent(chatId, r.groupBy { it.messageId }) }
        return value.copy(messages = value.messages.filterNot { it.isExpired() }).also { loaded[chatId] = it }
    }

    /** Keeps a copy on the phone (the newest messages) so the chat opens offline. */
    fun keep(context: android.content.Context, profileId: String, chatId: String, value: Loaded) {
        loaded[chatId] = value
        freshAt[chatId] = System.currentTimeMillis()
        keepQuietly(context, profileId, chatId, value)
    }
    /** Only the copy on the phone: doesn't say the messages are up to date. */
    private fun keepQuietly(context: android.content.Context, profileId: String, chatId: String, value: Loaded) {
        val recent = value.messages.filter { it.expiresAt == null }.takeLast(80)
        val ids = recent.mapTo(HashSet()) { it.id }
        val small = value.copy(messages = recent, reactions = reactions[chatId]?.filterKeys { it in ids }?.values?.flatten() ?: value.reactions)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.porch.app.data.OfflineStore.save(context, profileId, "chat-$chatId", Loaded.serializer(), small)
        }
    }
    /**
     * A new message arrived by push (the chat isn't open): add what's new to the saved copy
     * now, so opening the chat (or its chat head) shows it at once, not the old copy first.
     */
    suspend fun catchUp(context: android.content.Context, profileId: String, chatId: String) {
        val have = saved(context, profileId, chatId) ?: return prefetch(context, profileId, chatId)
        val last = have.messages.lastOrNull { it.id > 0 }?.id ?: return
        // the phone may only just be waking its internet: one more try
        val newer = (com.porch.app.data.attempt { com.porch.app.data.Repo.messagesAfter(chatId, last) }.getOrNull()
            ?: run { delay(1_000); com.porch.app.data.attempt { com.porch.app.data.Repo.messagesAfter(chatId, last) }.getOrNull() }).orEmpty()
        if (newer.isEmpty()) return
        // the chat may have been opened meanwhile and saved something newer: merge with that
        val now = loaded[chatId] ?: have
        if (com.porch.app.data.leavesHole(newer, com.porch.app.data.NEWS_MOST, last)) startOf.remove(chatId)
        val merged = com.porch.app.data.joinNews(now.messages, newer, com.porch.app.data.NEWS_MOST, last)
        keep(context, profileId, chatId, now.copy(messages = merged))
        caughtUp.emit(chatId to merged)
    }
    /** A message came with a newer picture of its sender: the chat opens with that one, not with the old one first. */
    fun newPicture(context: android.content.Context, profileId: String, chatId: String, person: String?, url: String?) {
        val have = saved(context, profileId, chatId) ?: return
        val members = com.porch.app.data.withPicture(have.members, person, url) ?: return
        loaded[chatId] = have.copy(members = members)
        previews.computeIfPresent(chatId) { _, p -> if (p.kind == "direct") p.copy(avatarUrl = url) else p }
    }
    /** What a push brought, for the chat if it was opened meanwhile. */
    val caughtUp = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, List<Message>>>(extraBufferCapacity = 8)
    /** What a chat's screen has now; unseen, it never writes over newer messages. */
    fun note(chatId: String, value: Loaded, seen: Boolean) {
        loaded[chatId] = if (seen) value else value.copy(messages = com.porch.app.data.keepNewer(value.messages, loaded[chatId]?.messages.orEmpty()), members = loaded[chatId]?.members ?: value.members)
    }

    private val gettingReady = java.util.concurrent.atomic.AtomicReference<String?>(null)
    /** The chats at the top of your list, once each: only those this phone has no copy of yet. */
    suspend fun getReady(context: android.content.Context, profileId: String, chats: List<ChatSummary>) {
        if (com.porch.app.data.ViewAs.on) return   // only a chat that is really opened is read (and logged)
        if (gettingReady.getAndSet(profileId) == profileId) return
        var done = false
        try {
            kotlinx.coroutines.delay(1_000)   // the list and its pictures first
            chats.filter { it.requestState == "open" }.take(8).forEach {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                prefetch(context, profileId, it.id)
            }
            done = true
        } finally { if (!done) gettingReady.compareAndSet(profileId, null) }   // you left Chats: next time
    }

    /** Loads a chat you haven't opened yet in the background, so it opens at once (a new chat head). */
    suspend fun prefetch(context: android.content.Context, profileId: String, chatId: String) {
        saved(context, profileId, chatId)?.let { have ->
            if (reactions[chatId] == null) { getReactions(chatId, have.messages); loaded[chatId]?.let { keepQuietly(context, profileId, chatId, it) } }
            return
        }
        runCatching { Triple(com.porch.app.data.Repo.chatInfo(chatId), com.porch.app.data.Repo.chatMembers(chatId), com.porch.app.data.Repo.messages(chatId)) }
            .onSuccess { (i, m, msgs) -> if (i != null && loaded[chatId] == null) {
                if (msgs.size < 40) startOf[chatId] = msgs.firstOrNull()?.id ?: 0
                getReactions(chatId, msgs)
                if (loaded[chatId] == null) keep(context, profileId, chatId, Loaded(i, m, msgs))
            } }
    }
    private suspend fun getReactions(chatId: String, messages: List<Message>) {
        val ids = messages.map { it.id }.filter { it > 0 }.takeLast(200)
        runCatching { com.porch.app.data.Repo.messageReactions(ids) }.onSuccess { r -> reactions.putIfAbsent(chatId, r.groupBy { it.messageId }) }
    }
    /** The first message of chats known to have nothing older, so opening them doesn't look for more each time. */
    val startOf = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Your message was sent: the chat list says so at once, instead of the old last message for a moment. */
    fun sentHere(profileId: String, m: Message) {
        val before = list?.takeIf { listOf == profileId && m.expiresAt == null } ?: return
        val c = before.firstOrNull { it.id == m.chatId } ?: return
        list = kotlin.collections.listOf(c.copy(lastBody = m.body, lastSender = m.senderId, lastMessageAt = m.createdAt, lastKind = m.kind,
            lastHasImage = m.imageUrl != null, lastHasAudio = m.audioUrl != null, lastGif = m.imageUrl?.endsWith(".gif") == true,
            lastSticker = Stickers.isSticker(m.imageUrl), lastSenderName = null, lastSeen = false)) + before.filter { it.id != m.chatId }
    }

    val previews = java.util.concurrent.ConcurrentHashMap<String, Preview>()

    /** Your chat with [p]: straight from the chat list when it is there, otherwise made (or found) by the server. Their name and picture come along, so the chat never opens as "?". */
    suspend fun withPerson(me: String, p: PickedPerson): String {
        val id = list?.takeIf { listOf == me }?.firstOrNull { it.kind == "direct" && it.otherId == p.id }?.id ?: Repo.startDirectChat(p.id)
        previews.putIfAbsent(id, Preview("direct", p.name, p.avatar, p.username.ifBlank { null }, p.verified, false))
        return id
    }
    val loaded = java.util.concurrent.ConcurrentHashMap<String, Loaded>()
    /** Reactions on each chat's messages as last seen (memory only). */
    val reactions = java.util.concurrent.ConcurrentHashMap<String, Map<Long, List<MessageReaction>>>()
    /** When each chat in memory was last up to date. */
    private val freshAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** Seen within the last few minutes: coming back only needs what is new since then. */
    fun isFresh(chatId: String) = loaded.containsKey(chatId) &&
        System.currentTimeMillis() - (freshAt[chatId] ?: 0) < 5 * 60_000
    /** The chat list as last loaded, and whose it is. */
    @Volatile var list: List<ChatSummary>? = null
    @Volatile var listOf: String? = null
    @Volatile private var extrasAt = 0L
    @Volatile private var extrasOf: String? = null
    /** Time to load streaks and pinned chats again? Every two minutes, or when you pull to refresh. */
    fun extrasDue(profileId: String): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (extrasOf == profileId && extrasAt != 0L && now - extrasAt < 120_000) return false
        extrasAt = now; extrasOf = profileId
        return true
    }
    /** You pulled to refresh: load everything again, not only what changed. */
    fun refreshAll() { extrasAt = 0; forgetStrip() }
    /** The pinned messages as last seen, also kept on the phone: the bar is there from the first moment, not half a second later. */
    private val pinsOf = java.util.concurrent.ConcurrentHashMap<String, List<Message>>()
    private val pinList = kotlinx.serialization.builtins.ListSerializer(Message.serializer())
    fun pins(context: android.content.Context, profileId: String, chatId: String): List<Message> = pinsOf.getOrPut("$profileId/$chatId") {
        com.porch.app.data.OfflineStore.load(context, profileId, "pins-$chatId", pinList).orEmpty()
    }
    fun keepPins(context: android.content.Context, profileId: String, chatId: String, list: List<Message>) {
        if (pinsOf.put("$profileId/$chatId", list) == list) return
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.porch.app.data.OfflineStore.save(context, profileId, "pins-$chatId", pinList, list)
        }
    }
    fun clear() { com.porch.app.ui.components.LastSeen.clear(); pinsOf.clear(); forgetStrip(); extrasAt = 0; previews.clear(); loaded.clear(); reactions.clear(); startOf.clear(); freshAt.clear(); readHere.clear(); list = null; listOf = null }

    /**
     * Chats you've read on this phone, and up to when. Opening a chat clears its unread mark at
     * once, without waiting for the server; and a list loaded before the server heard about it
     * (going back quickly) doesn't bring the mark back. A newer message still shows as unread.
     */
    private val readHere = java.util.concurrent.ConcurrentHashMap<String, java.time.Instant>()
    private fun instant(s: String?): java.time.Instant? = s?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() }

    fun readNow(chatId: String, upTo: String? = null) {
        val at = instant(upTo) ?: instant(list?.firstOrNull { it.id == chatId }?.lastMessageAt) ?: java.time.Instant.now()
        readHere.merge(chatId, at) { a, b -> if (a.isAfter(b)) a else b }
        val before = list ?: return
        val removed = before.firstOrNull { it.id == chatId }?.unread ?: 0
        if (removed > 0) {
            list = before.map { if (it.id == chatId) it.copy(unread = 0) else it }
            AppState.countChats()
        }
    }
    /** "Mark as unread": forget that it was read here. */
    fun unreadNow(chatId: String) { readHere.remove(chatId) }
    /** The server's list, with what you've read here already marked read. */
    fun withReadHere(chats: List<ChatSummary>): List<ChatSummary> = if (readHere.isEmpty()) chats else chats.map { c ->
        val r = readHere[c.id]; val last = instant(c.lastMessageAt)
        if (c.unread > 0 && r != null && last != null && !last.isAfter(r)) c.copy(unread = 0) else c
    }
}

/** What you were writing in each chat, kept on the phone until you send it. */
object Drafts {
    private fun prefs(context: android.content.Context) = context.getSharedPreferences("chat_drafts", android.content.Context.MODE_PRIVATE)
    // watched: the chats list shows a draft that is gone as gone, without being opened again (1 Jan 2027)
    private val memory = androidx.compose.runtime.mutableStateMapOf<String, String>()
    private fun key(profileId: String, chatId: String) = "$profileId:$chatId"
    fun get(context: android.content.Context, profileId: String, chatId: String): String =
        memory[key(profileId, chatId)] ?: prefs(context).getString(key(profileId, chatId), "").orEmpty()
    fun set(context: android.content.Context, profileId: String, chatId: String, text: String) {
        if (com.porch.app.data.ViewAs.keepsNothing(profileId)) return
        val k = key(profileId, chatId)
        if (get(context, profileId, chatId) == text) return
        memory[k] = text
        prefs(context).edit().apply { if (text.isBlank()) remove(k) else putString(k, text) }.apply()
    }
    /** For the chat list: the draft, if any (memory only after the first look, so the list stays quick). */
    fun peek(context: android.content.Context, profileId: String, chatId: String): String = get(context, profileId, chatId)
    fun clear(context: android.content.Context, profileId: String) {
        val mine = "$profileId:"
        memory.keys.filter { it.startsWith(mine) }.forEach(memory::remove)
        prefs(context).edit().apply { prefs(context).all.keys.filter { it.startsWith(mine) }.forEach(::remove) }.apply()
    }
    fun clearAll(context: android.content.Context) { memory.clear(); prefs(context).edit().clear().apply() }
}

/**
 * The draft as one message box knows it. The same chat can be open twice, in Porch and in the chat heads window: a box that
 * hasn't changed since must not write its old words back after they were sent from the other one.
 */
internal class DraftBox(private val context: android.content.Context, private val profileId: String, private val chatId: String, private var known: String) {
    fun keep(text: String) {
        if (text == known) return
        known = text
        Drafts.set(context, profileId, chatId, text)
    }
    /** Tells when the draft became something else in another window: what it is now, and what this box had. */
    suspend fun changedElsewhere(tell: (now: String, before: String) -> Unit) =
        androidx.compose.runtime.snapshotFlow { Drafts.get(context, profileId, chatId) }.collect { now -> if (now != known) { val before = known; known = now; tell(now, before) } }
}

private enum class ChatInbox(val title: String) {
    Main("Chats"), Requests("Message requests"), Ignored("Ignored chats"), Calls("Calls"),
}

internal enum class ChatFilter(val label: String) {
    All("All"), Unread("Unread"), Groups("Groups");

    fun includes(chat: ChatSummary): Boolean = chat.requestState == "open" && when (this) {
        All -> true
        Unread -> chat.unread > 0
        Groups -> chat.kind == "group"
    }
}

/** All of this profile's chats, newest first. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    onOpenChat: (String) -> Unit,
    onNewChat: () -> Unit,
    onOpenApp: (() -> Unit)? = null,
    onNotificationSettings: (() -> Unit)? = null,
    onOpenProfile: (String) -> Unit = {},
) {
    val me = AppState.me ?: return
    val stories = rememberChatStories(onOpenProfile)
    var search by rememberSaveable(me.id) { mutableStateOf("") }
    var inbox by rememberSaveable(me.id) { mutableStateOf(ChatInbox.Main) }
    remember { if (com.porch.app.ui.TabReselect.takeChatsOpened()) inbox = ChatInbox.Main }
    var filter by rememberSaveable(me.id) { mutableStateOf(ChatFilter.All) }
    var menuOpen by remember(me.id) { mutableStateOf(false) }
    var choosingStatus by remember(me.id) { mutableStateOf(false) }
    if (choosingStatus) com.porch.app.ui.settings.StatusSheet(me.active) { choosingStatus = false }
    val ignoredInbox = inbox == ChatInbox.Ignored
    val mainInbox = inbox == ChatInbox.Main
    val context = LocalContext.current
    var chats by remember(me.id) {
        mutableStateOf(ChatCache.list.takeIf { ChatCache.listOf == me.id }
            ?: com.porch.app.data.OfflineStore.load(context, me.id, "chats", kotlinx.serialization.builtins.ListSerializer(ChatSummary.serializer())))
    }
    var ignoredChats by remember(me.id) { mutableStateOf<List<ChatSummary>?>(null) }
    var error by remember(me.id, ignoredInbox) { mutableStateOf<String?>(null) }
    var refreshing by remember(me.id, ignoredInbox) { mutableStateOf(false) }
    var loads by remember(me.id) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    // Only while on screen: nothing is fetched for a list nobody is looking at (coming back reloads it).
    val version by AppState.chatVersion.collectAsStateWithLifecycle()
    val active by AppState.activeNow.collectAsState()

    suspend fun load() {
        val ignored = ignoredInbox
        attempt { (if (ignored) Repo.ignoredChats() else AppState.chatList()).let(ChatCache::withReadHere) }.onSuccess { list ->
            error = null
            if (ignored) {
                ignoredChats = list
            } else {
                chats = list
                ChatCache.list = list
                ChatCache.listOf = me.id
                // Streaks and pins hardly ever change: not with every message.
                if (ChatCache.extrasDue(me.id)) {
                    scope.launch { runCatching { Repo.myStreaks() }.onSuccess { AppState.streaks.value = it } }   // nothing before update 064
                    scope.launch { runCatching { Repo.pinnedChats(me.id) }.onSuccess { AppState.pinnedChats.value = it } }   // nothing before update 068
                }
                scope.launch(Dispatchers.IO) { ChatCache.getReady(context, me.id, list) }
                scope.launch(Dispatchers.IO) {
                    com.porch.app.data.OfflineStore.save(context, me.id, "chats", kotlinx.serialization.builtins.ListSerializer(ChatSummary.serializer()), list)
                    if (com.porch.app.data.Delivered.due(me.id, list)) Repo.markDelivered()
                }
            }
            list.forEach { c ->
                ChatCache.previews[c.id] = ChatCache.Preview(c.kind, c.title, c.picture,
                    c.otherUsername, if (c.kind == "direct") c.otherVerified else null, c.otherIsBot == true)
            }
        }.onFailure { error = Errors.message(it) }
        refreshing = false
        loads++
    }
    LaunchedEffect(version, me.id, ignoredInbox) { load() }
    androidx.lifecycle.compose.LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        chats = chats?.let(ChatCache::withReadHere)      // back from a chat: read at once
        if (loads > 0) scope.launch { load() }
        com.porch.app.notify.ChatHeads.finishOpen(context)   // back from allowing chat heads
    }
    LaunchedEffect(Unit) { AppState.checkActive() }   // fresh green dots when you open Chats
    val mainList = key(me.id) { rememberLazyListState() }
    val subList = key(me.id, inbox) { rememberLazyListState() }
    val chatList = if (mainInbox) mainList else subList
    LaunchedEffect(chatList) {
        com.porch.app.ui.TabReselect.events.collect {
            if (it == com.porch.app.ui.ChatsRoute) { if (mainInbox) chatList.animateScrollToItem(0) else inbox = ChatInbox.Main }
        }
    }

    androidx.activity.compose.BackHandler(enabled = !mainInbox) {
        inbox = ChatInbox.Main
    }
    val searching = mainInbox && search.isNotBlank()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    androidx.activity.compose.BackHandler(enabled = searching) { search = ""; focus.clearFocus() }
    val people = rememberPeopleFor(if (searching) search else "", me.id, chats)
    var starting by remember { mutableStateOf(false) }
    fun startChat(p: PickedPerson) {
        if (starting) return
        starting = true
        scope.launch {
            attempt { ChatCache.withPerson(me.id, p) }.onSuccess { search = ""; AppState.bumpChats(); onOpenChat(it) }
                .onFailure { AppState.toast(Errors.message(it)) }
            starting = false
        }
    }
    val requestCount = chats?.count { it.requestState == "pending" } ?: 0
    // requests you declined: under the waiting ones, so a slip of the finger isn't the end
    var declined by remember(me.id) { mutableStateOf<List<com.porch.app.data.DeclinedRequest>>(emptyList()) }
    var answering by remember(me.id) { mutableStateOf<String?>(null) }
    val requestsOpen = inbox == ChatInbox.Requests
    var invitation by remember(me.id) { mutableStateOf<String?>(null) }   // a group you are invited to, opened
    LaunchedEffect(me.id, requestsOpen, version) { if (requestsOpen) attempt { Repo.declinedRequests() }.onSuccess { declined = it } }
    fun answer(chat: String, accept: Boolean) {
        if (answering != null) return
        answering = chat
        scope.launch {
            attempt { Repo.answerRequest(chat, accept) }.onSuccess {
                chats = chats?.mapNotNull { if (it.id != chat) it else if (accept) it.copy(requestState = "open") else null }
                declined = declined.filter { it.id != chat }
                AppState.bumpChats(); AppState.refreshChatUnread()
                if (accept) onOpenChat(chat) else declinedToast(chat)
            }.onFailure { AppState.toast(Errors.message(it)); if ("invite_gone" in it.message.orEmpty()) AppState.bumpChats() }
            answering = null
        }
    }
    invitation?.let { id -> InvitationSheet(id, me.id, onDismiss = { invitation = null }, onBlocked = { AppState.bumpChats() }) { answer(id, it) } }
    Scaffold(
        topBar = {
            PorchTopBar(
                title = { com.porch.app.ui.components.BarTitle(inbox.title) },
                navigationIcon = { if (!mainInbox) BackButton { inbox = ChatInbox.Main } },
                actions = {
                    if (mainInbox) {
                        IconButton(onClick = { inbox = ChatInbox.Calls }) { Icon(PorchIcons.Call, "Recent calls") }
                        if (onOpenApp != null) IconButton(onClick = onOpenApp) {
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.porch.app.R.drawable.ic_porch_logo), "Open Porch",
                                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)))
                        }
                        else {
                            val headsUp by com.porch.app.notify.ChatHeads.up.collectAsState()
                            IconButton(onClick = {
                                if (headsUp) com.porch.app.notify.ChatHeadService.stopAll()
                                else if (com.porch.app.notify.ChatHeads.open(context)) AppState.toast("Chat heads are on. Drag them onto the X to close them.")
                            }) {
                                Icon(PorchIcons.ChatHeads, if (headsUp) "Close chat heads" else "Open chat heads",
                                    tint = if (headsUp) MaterialTheme.colorScheme.primary else androidx.compose.material3.LocalContentColor.current)
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                val label = if (requestCount > 0) "Chat inbox options, message requests available" else "Chat inbox options"
                                Icon(PorchIcons.More, contentDescription = label)
                            }
                            if (requestCount > 0) Badge(Modifier.align(Alignment.TopEnd).offset(x = (-8).dp, y = 8.dp))
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(ChatInbox.Requests.title) },
                                    trailingIcon = if (requestCount > 0) ({ Badge { Text(requestCount.toString()) } }) else null,
                                    onClick = { menuOpen = false; inbox = ChatInbox.Requests },
                                )
                                DropdownMenuItem(
                                    text = { Text(ChatInbox.Ignored.title) },
                                    onClick = { menuOpen = false; inbox = ChatInbox.Ignored },
                                )
                                if (!me.active.isPage && !com.porch.app.data.ViewAs.on) DropdownMenuItem(text = { Text("Your status") }, onClick = { menuOpen = false; choosingStatus = true })
                                ChatHeadsChoice(onNotificationSettings) { menuOpen = false }
                            }
                        }
                    }
                },
                big = mainInbox,
            )
        },
        floatingActionButton = {
            // The words only while there's room: over a full list the pencil alone, so it covers less of the last chat.
            val room by remember(chatList) { derivedStateOf { roomFor(chatList) } }
            if (mainInbox && !searching) ExtendedFloatingActionButton(onClick = onNewChat, icon = { Icon(PorchIcons.Compose, "New chat") }, text = { Text("New chat") },
                expanded = room,
                containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background,
                shape = RoundedCornerShape(20.dp))
        },
    ) { pad ->
        if (inbox == ChatInbox.Calls) RecentCalls(version, onOpenChat, Modifier.padding(pad))
        else PullToRefreshBox(refreshing, { refreshing = true; ChatCache.refreshAll(); AppState.bumpChats() }, Modifier.padding(pad).fillMaxSize()) {
            val visible = if (ignoredInbox) ignoredChats else chats
            val pins by AppState.pinnedChats.collectAsState()
            when {
                error != null && visible == null -> ErrorState(error!!) { scope.launch { load() } }
                visible == null -> Column { repeat(7) { ChatRowSkeleton() } }
                else -> LazyColumn(Modifier.fillMaxSize(), state = chatList, contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (mainInbox) item(key = "search") {
                        com.porch.app.ui.components.SearchField(search, { search = it.take(40) }, "Search chats and people",
                            Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs))
                    }
                    if (mainInbox && !searching) {
                        item(key = "quiet") { com.porch.app.ui.settings.QuietLine() }
                        item(key = "strip") { NotesStrip(me.active, visible, active, loads, onOpenChat, onOpenProfile) }
                        stickyHeader(key = "filters") {
                            Surface(color = MaterialTheme.colorScheme.background) {
                                PillTabs(ChatFilter.entries.map { it.label }, filter.ordinal, onSelect = { index ->
                                    if (filter.ordinal != index) {
                                        filter = ChatFilter.entries[index]
                                        if (chatList.firstVisibleItemIndex > 3) scope.launch { chatList.scrollToItem(3) }
                                    }
                                }, badges = listOf(0, visible.count(ChatFilter.Unread::includes)))
                            }
                        }
                    }
                    val rows = when (inbox) {
                        ChatInbox.Main -> if (searching) visible.filter { it.requestState == "open" && it.matches(search) } else visible.filter(filter::includes).let { list ->
                            // pinned chats first (the last one pinned on top), the rest as they were
                            val (pinned, rest) = list.partition { it.id in pins }
                            pinned.sortedByDescending { pins[it.id] } + rest
                        }
                        ChatInbox.Requests -> visible.filter { it.requestState == "pending" }
                        else -> visible
                    }
                    if (rows.isEmpty() && !searching && !(requestsOpen && declined.isNotEmpty())) item(key = "empty") {
                        val (title, description) = when (inbox) {
                            ChatInbox.Ignored, ChatInbox.Calls -> "No ignored chats" to "Chats you ignore are moved here."
                            ChatInbox.Requests -> "No message requests" to "When someone who isn't your friend writes to you, it shows here first."
                            ChatInbox.Main -> when (filter) {
                                ChatFilter.All -> "No chats yet" to "Message a friend or start a group."
                                ChatFilter.Unread -> "You're all caught up" to "Unread conversations will appear here."
                                ChatFilter.Groups -> "No group chats yet" to "Groups you start or join will appear here."
                            }
                        }
                        EmptyState(PorchIcons.Message, title, description)
                    }
                    if (requestsOpen) {
                        if (rows.isNotEmpty()) item(key = "about-requests") {
                            Text("These come from people who aren't your friends on Porch. Read first, then decide. They won't see that you've read it until you accept.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.xl, vertical = Space.sm))
                        }
                        items(rows, key = { it.id }) { c -> RequestCard(c, me.id, answering != null, { if (c.kind == "group") invitation = c.id else onOpenChat(c.id) }, { answer(c.id, it) }, Modifier.animateItem()) }
                        if (declined.isNotEmpty()) {
                            item(key = "declined-title") {
                                Text("Declined", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.animateItem().padding(start = Space.lg, top = Space.xl, bottom = Space.xs))
                            }
                            items(declined, key = { "declined-" + it.id }) { d -> DeclinedRow(d, answering != null, { if (d.username.isEmpty()) invitation = d.id else onOpenChat(d.id) }, { answer(d.id, true) }, Modifier.animateItem()) }
                        }
                    } else items(rows, key = { it.id }) { c ->
                        ChatRow(c, me.id, onOpen = { onOpenChat(c.id) },
                            onChanged = { AppState.bumpChats(); AppState.refreshChatUnread() },
                            Modifier.animateItem(), ignored = ignoredInbox, stories = stories)
                    }
                    if (searching) {
                        peopleResults(people) { startChat(it) }
                        if (rows.isEmpty() && people.isEmpty()) item(key = "no-match") {
                            EmptyState(PorchIcons.Search, "Nothing found", "Try a name or an @username.")
                        }
                    }
                }
            }
        }
    }
}

/** "Request declined", with Undo: it waits for your answer again. */
private fun declinedToast(chat: String) = AppState.toast("Request declined", "Undo") {
    AppState.finish { Repo.undoDecline(chat); AppState.bumpChats(); AppState.refreshChatUnread() }
}

private val chatTimerLabels = linkedMapOf(0 to "Off", 3600 to "1 hour", 86400 to "24 hours", 604800 to "7 days", 7776000 to "90 days")

/** What a chat's last message says, in a few words; in groups, who wrote it too. */
fun chatPreview(c: ChatSummary, meId: String): String {
    val said = lastWords(c, meId)
    val who = c.lastSenderName?.trim()?.substringBefore(' ')?.takeIf { it.isNotEmpty() && c.kind == "group" && c.lastSender != meId } ?: return said
    // "Rafi sent a photo", "Rafi: see you there"
    return if (c.lastBody.isNullOrBlank() && said.startsWith("Sent ")) "$who s" + said.drop(1) else "$who: $said"
}

private fun lastWords(c: ChatSummary, meId: String): String = when {
    c.lastGif && c.lastBody.isNullOrBlank() -> if (c.lastSender == meId) "You sent a GIF" else "Sent a GIF"
    c.lastKind == "system" -> TimerNews.of(c.lastBody.orEmpty())?.title(c.lastSender == meId) ?: c.lastBody.orEmpty()
    c.lastKind == "temporary" -> "Disappearing message"
    c.lastBody.isNullOrBlank() && c.lastHasAudio == true -> if (c.lastSender == meId) "You sent a voice message" else "Sent a voice message"
    c.lastBody.isNullOrBlank() && c.lastSticker -> if (c.lastSender == meId) "You sent a sticker" else "Sent a sticker"
    c.lastBody.isNullOrBlank() && c.lastHasImage == true -> if (c.lastSender == meId) "You sent a photo" else "Sent a photo"
    c.lastBody.isNullOrBlank() -> if (c.kind == "group") "${c.memberCount} members" else "Say hello 👋"
    com.porch.app.ui.components.sharedPostId(c.lastBody) != null -> if (c.lastSender == meId) "You sent a post" else "Sent a post"
    com.porch.app.ui.components.sharedProfileName(c.lastBody) != null -> if (c.lastSender == meId) "You sent a profile" else "Sent a profile"
    com.porch.app.ui.components.sharedGroup(c.lastBody) != null -> if (c.lastSender == meId) "You sent a group link" else "Sent a group link"
    GameInvite.parse(c.lastBody) != null -> GameInvite.parse(c.lastBody)!!.text.let { if (c.lastSender == meId) "You: $it" else it }
    NoteReply.parse(c.lastBody) != null -> NoteReply.parse(c.lastBody)!!.reply.let { if (c.lastSender == meId) "You replied to a note: $it" else "Replied to your note: $it" }
    c.lastSender == meId -> "You: ${c.lastBody}"
    else -> c.lastBody
}

/**
 * One chat in the list, like Messenger: photo, name, last message and time.
 * Unread chats are bold with a blue dot. Press and hold for options.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatRow(
    c: ChatSummary, meId: String, onOpen: () -> Unit, onChanged: () -> Unit, modifier: Modifier = Modifier,
    ignored: Boolean = false, stories: ChatStories? = null,
) {
    val haptics = LocalHapticFeedback.current
    val unread = c.unread > 0
    val muted = isMuted(c.mutedUntil)
    ChatOptionsMenu(c.id, meId, unread = unread, mutedUntil = c.mutedUntil, onChanged = onChanged, sheetTitle = c.title, sheetAvatar = c.picture,
        ignored = ignored.takeIf { c.requestState == "open" }, canHead = c.requestState == "open", blockId = c.otherId.takeIf { c.kind == "direct" && !c.withMe }) { openMenu ->
        Row(
            modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp))
                .combinedClickable(
                    onClick = onOpen,
                    onClickLabel = "Open conversation with ${c.title}",
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); openMenu() },
                    onLongClickLabel = "Chat options",
                )
                .padding(horizontal = 8.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val active by AppState.activeNow.collectAsState()
            val story = stories?.of(c.otherId.takeIf { c.kind == "direct" })
            Box(if (story == null) Modifier else stories.circle(story, 54.dp) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); openMenu() }) {
                Avatar(c.picture, c.title, 54.dp, id = c.otherId.takeIf { c.kind == "direct" })
                com.porch.app.ui.components.ActiveDot(
                    if (c.kind == "direct") active[c.otherId] else null, 16.dp,
                    Modifier.align(Alignment.BottomEnd).offset(x = (-1).dp, y = (-1).dp),
                )
            }
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                val soft = MaterialTheme.colorScheme.onSurfaceVariant
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f, fill = false)) {
                            NameLine(c.title, if (c.kind == "direct") c.otherVerified else null, c.otherIsBot == true,
                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium), of = c.otherId.takeIf { c.kind == "direct" })
                        }
                        // beside the name, small and soft: the right side is only for the time and who has seen it
                        val streaks by AppState.streaks.collectAsState()
                        streaks[c.id]?.let { st ->
                            // ⌛ instead of the flame after 8 pm when you haven't both written today
                            val ending = !st.todayDone && java.time.LocalTime.now(java.time.ZoneId.of("Asia/Dhaka")).hour >= 20
                            Text((if (ending) "⌛" else "🔥") + st.days, color = soft, maxLines = 1,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(start = 6.dp).semantics { contentDescription = "${st.days} day streak" + if (ending) ", write today to keep it" else "" })
                        }
                        val pinsNow by AppState.pinnedChats.collectAsState()
                        if (c.id in pinsNow) Icon(PorchIcons.Pin, "Pinned", Modifier.padding(start = 6.dp).size(14.dp), tint = soft)
                        if (muted) Icon(PorchIcons.BellOff, "Muted", Modifier.padding(start = 6.dp).size(14.dp), tint = soft)
                    }
                    if (c.lastMessageAt != null) Text(listTime(c.lastMessageAt), Modifier.padding(start = Space.sm), color = soft, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(2.dp))
                Row(Modifier.heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    val ctx = LocalContext.current
                    val draft by remember(c.id, meId) { androidx.compose.runtime.derivedStateOf { Drafts.peek(ctx, meId, c.id).trim().lines().first() } }
                    if (draft.isNotEmpty()) Text("Draft: ", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium)
                    if (draft.isEmpty() && c.lastKind == "temporary") Icon(PorchIcons.Timer, null, Modifier.padding(end = 4.dp).size(14.dp), tint = if (unread) MaterialTheme.colorScheme.onSurface else soft)
                    // One line, whatever the message has in it: a new line in it would leave an empty space here.
                    Text(draft.ifEmpty { com.porch.app.data.MentionNames.plain(oneLine(chatPreview(c, meId)), chat = true) }, color = if (unread) MaterialTheme.colorScheme.onSurface else soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (unread) Box(
                        Modifier.padding(start = Space.sm).size(10.dp)
                            .background(if (muted) MaterialTheme.colorScheme.outline else com.porch.app.ui.theme.UnreadBlue, CircleShape)
                            .semantics { contentDescription = "${c.unread} unread" },
                    ) else if (c.lastSeen) androidx.compose.runtime.CompositionLocalProvider(com.porch.app.ui.components.LocalStillPictures provides true) {
                        // their small picture: they have read your last message
                        Avatar(c.picture, c.title, 16.dp, Modifier.padding(start = Space.sm).semantics { contentDescription = "Seen" })
                    }
                }
            }
        }
    }
}

/** Every run of new lines and spaces becomes one space. */
internal fun oneLine(text: String) = text.trim().replace(Regex("\\s+"), " ")

/** When, on the right of the chats list: "12:36 PM" today, "Thu" this week, "3 Dec" before that. */
internal fun listTime(iso: String?, now: java.time.ZonedDateTime = java.time.ZonedDateTime.now()): String {
    val then = com.porch.app.data.parseInstant(iso ?: return "")?.atZone(now.zone) ?: return ""
    val days = java.time.temporal.ChronoUnit.DAYS.between(then.toLocalDate(), now.toLocalDate())
    val pattern = when { days <= 0 -> "h:mm a"; days < 7 -> "EEE"; then.year == now.year -> "d MMM"; else -> "d MMM yyyy" }
    return then.format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ENGLISH))
}

/**
 * One conversation. Used inside the app and in the chat bubble window.
 * New messages arrive live; the screen marks them read while it is open.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    chatId: String,
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    inBubble: Boolean = false,
    onOpenPost: (Long) -> Unit = {},
    onOpenSettings: ((String) -> Unit)? = null,
    onOpenApp: (() -> Unit)? = null,
    /** False while a chat heads window keeps this chat ready but shows another one (or is put away). */
    onScreen: Boolean = true,
    onOpenChat: ((String) -> Unit)? = null,
) = androidx.compose.runtime.CompositionLocalProvider(com.porch.app.ui.components.LocalStillPictures provides true) {
    OneChat(chatId, onBack, onOpenProfile, inBubble, onOpenPost, onOpenSettings, onOpenApp, onScreen, onOpenChat)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun OneChat(
    chatId: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, inBubble: Boolean,
    onOpenPost: (Long) -> Unit, onOpenSettings: ((String) -> Unit)?, onOpenApp: (() -> Unit)?, onScreen: Boolean, onOpenChat: ((String) -> Unit)?,
) {
    val me = AppState.me
    if (me == null) { Loading(); return }
    val stories = rememberChatStories(onOpenProfile)
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val cached = remember(chatId) { ChatCache.saved(context, me.id, chatId) }
    val preview = remember(chatId) { ChatCache.previews[chatId] }
    val messages = remember(chatId) { mutableStateListOf<Message>().apply { cached?.messages?.let { addAll(it) } } }
    var info by remember(chatId) { mutableStateOf(cached?.info) }
    var members by remember(chatId) { mutableStateOf(cached?.members ?: emptyList()) }
    var stickersOpen by remember { mutableStateOf(false) }
    var galleryOpen by remember { mutableStateOf(false) }
    var backToKeyboard by remember { mutableStateOf(false) }   // the keyboard is on its way up over the panel
    LaunchedEffect(stickersOpen) { if (!stickersOpen) backToKeyboard = false }
    var gamesOpen by remember { mutableStateOf(false) }
    var plusOpen by remember { mutableStateOf(false) }
    val plusTurn = remember { PlusTurn() }
    var coinsOpen by remember { mutableStateOf(false) }
    var pollOpen by remember { mutableStateOf(false) }
    var pollVotes by remember(chatId) { mutableStateOf<Long?>(null) }   // whose "who voted" is open
    val mentionPeople = rememberMentionPeople(members, messages, me.id)
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember(chatId) { mutableStateOf(false) }
    var resumes by remember(chatId) { mutableIntStateOf(0) }
    var olderDone by remember(chatId) { mutableStateOf(messages.isNotEmpty() && ChatCache.startOf[chatId] == messages.first().id) }
    var loadingOlder by remember { mutableStateOf(false) }
    var text by remember(chatId) { Drafts.get(context, me.id, chatId).let { mutableStateOf(TextFieldValue(it, androidx.compose.ui.text.TextRange(it.length))) } }
    val draftBox = remember(chatId) { DraftBox(context, me.id, chatId, text.text) }
    var photos by remember(chatId) { mutableStateOf(emptyList<Uri>()) }
    var sending by remember { mutableStateOf(false) }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var writeTo by remember(chatId) { mutableIntStateOf(0) }   // goes up with every "Reply" or "Edit": time to type
    var writeNow by remember(chatId) { mutableStateOf(false) }
    /** [now]: nothing was open over the chat (a swipe), so the keyboard can start with the quote. */
    val listState = rememberLazyListState()
    val unsent = remember(chatId) { UnsentWhileEditing() }
    fun startEdit(m: Message) {
        if (editing == null) unsent.take(text, listState.firstVisibleItemIndex <= 1)
        editing = m; replyTo = null; writeNow = false; text = TextFieldValue(m.body, androidx.compose.ui.text.TextRange(m.body.length)); writeTo++
    }
    /** What you were writing before the edit is there again. */
    fun stopEdit() {
        if (editing == null) return
        editing = null; text = unsent.words
        if (unsent.atEnd) scope.launch { listState.animateScrollToItem(0) }
    }
    fun quote(m: Message, now: Boolean = false) { stopEdit(); replyTo = m; writeNow = now; writeTo++ }
    var searchOpen by remember(chatId) { mutableStateOf(false) }   // "Search in this chat"
    var flashId by remember(chatId) { mutableStateOf<Long?>(null) }  // the message a search result jumped to
    var menuFor by remember(chatId, me.id) { mutableStateOf<Message?>(null) }
    var forwarding by remember(chatId, me.id) { mutableStateOf<List<Message>>(emptyList()) }   // messages being forwarded
    val pick = remember(chatId, me.id) { MessagePicker() }   // several messages at once
    var infoFor by remember(chatId, me.id) { mutableStateOf<Long?>(null) }   // "Message info"
    var unsending by remember(chatId, me.id) { mutableStateOf<List<Message>>(emptyList()) }
    // Only "is it up?": the screen isn't redrawn for every step of the keyboard's slide.
    val imeInsets = androidx.compose.foundation.layout.WindowInsets.ime
    val imeDensity = androidx.compose.ui.platform.LocalDensity.current
    val imeOpen by remember(imeInsets, imeDensity) { derivedStateOf { imeInsets.getBottom(imeDensity) > 0 } }
    val composerFocus = remember(chatId, me.id) { androidx.compose.ui.focus.FocusRequester() }
    var reactionPanelInline by remember(chatId, me.id) { mutableStateOf(false) }
    var holdFor by remember(chatId, me.id) { mutableStateOf<Pair<Message, Int>?>(null) }   // the message being held, and where its top is
    val screenAt = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(2) }   // this screen, and the list in it
    fun openMenu(m: Message) {
        reactionPanelInline = imeOpen
        val key = Outbox.keyOf(m.id)
        val list = listState.layoutInfo
        val row = list.visibleItemsInfo.firstOrNull { it.key == key }
        val (screen, inList) = screenAt
        // The list is drawn from the bottom, so a row's place counts up from there.
        val top = if (row != null && screen?.isAttached == true && inList?.isAttached == true)
            screen.localPositionOf(inList, androidx.compose.ui.geometry.Offset(0f,
                (list.viewportSize.height + list.viewportStartOffset - row.offset - row.size).toFloat())).y.toInt() else 0
        holdFor = m to top
    }
    var allEmojisFor by remember(chatId, me.id) { mutableStateOf<Message?>(null) }
    // reactions on the messages on screen: message id -> list
    // reactions as last seen, so their little chips are there from the first frame (no jump)
    var savedReacts by remember(chatId) { mutableStateOf<Map<Long, List<MessageReaction>>>(ChatCache.reactions[chatId] ?: emptyMap()) }
    var pendingReacts by remember(chatId) { mutableStateOf<Map<Long, ReactionTap>>(emptyMap()) }   // tapped, not saved yet
    val reacts = remember(savedReacts, pendingReacts, me.id) { savedReacts.withPending(pendingReacts, me.id) }
    val reactSaving = remember(chatId) { kotlinx.coroutines.sync.Mutex() }
    var reactSaves by remember(chatId) { mutableIntStateOf(0) }
    // (nothing yet is not the same as "no reactions")
    LaunchedEffect(chatId, reacts) { if (reacts.isNotEmpty() || ChatCache.reactions.containsKey(chatId)) ChatCache.reactions[chatId] = reacts }
    var reactTick by remember { mutableStateOf(0) }
    // reactions that load with the chat are simply there; the ones after that pop up
    var reactsReady by remember(chatId) { mutableStateOf(false) }
    val growth = remember(chatId) { ListGrowth() }
    var reactorsFor by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Message?>(null) }
    var removing by remember { mutableStateOf<Message?>(null) }
    var unreacting by remember { mutableStateOf<com.porch.app.data.MessageReaction?>(null) }
    var reporting by remember { mutableStateOf<Message?>(null) }
    var infoOpen by remember(chatId) { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    // Only while this chat is on screen. In the background it would also mark messages read that nobody has seen.
    val peopleVersion by AppState.chatPeopleVersion.collectAsStateWithLifecycle()
    val historyMarks by AppState.chatHistory.collectAsStateWithLifecycle()
    val reactionMarks by AppState.reactionVersions.collectAsStateWithLifecycle()
    val reactionMark = (reactionMarks[chatId] ?: 0) + (reactionMarks["*"] ?: 0)
    val historyMark = historyMarks.markFor(chatId)
    var checkedHistory by remember(chatId, me.id) { mutableStateOf(AppState.chatHistory.value.markFor(chatId)) }
    var checkedHistoryResume by remember(chatId, me.id) { mutableIntStateOf(1) }
    fun addPhotos(added: List<Uri>) {
        val combined = (photos + added).distinct()
        if (combined.size > MAX_PHOTOS) AppState.toast("You can attach up to $MAX_PHOTOS photos.")
        photos = combined.take(MAX_PHOTOS)
    }
    /** Photos from the keyboard or the clipboard: copied to our own files at once (the link to them stops working later). */
    fun keepPhotos(uris: List<Uri>) {
        if (editing != null) { AppState.toast("Finish editing first, then add the photo."); return }
        if ((info?.disappearingSeconds ?: 0) > 0) { AppState.toast("Only text can be sent while disappearing messages are on."); return }
        scope.launch {
            attempt { withContext(Dispatchers.IO) { uris.take(MAX_PHOTOS).map { com.porch.app.ui.components.keepKeyboardImage(context, it) } } }
                .onSuccess { addPhotos(it) }.onFailure { AppState.toast("Couldn't paste that photo. Try adding it from your photos.") }
        }
    }
    fun pastePhotos() {
        val copied = ClipPhotos.take(context)
        if (copied.isEmpty()) AppState.toast("There's no photo to paste.") else { ClipPhotos.markHandled(context); keepPhotos(copied) }
    }
    // Take a photo: the camera app writes it to a file of ours, then it waits above the box like a picked one.
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        shot?.let { if (ok) addPhotos(listOf(Uri.parse(it))) }
        shot = null
    }
    fun takePhoto() {
        runCatching {
            val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
            // old shots are already copied into the outbox when sent
            dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
            val file = java.io.File(dir, "photo-${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
            shot = uri.toString()
            camera.launch(uri)
        }.onFailure { AppState.toast("Couldn't open the camera.") }
    }
    // Group photo (admins): pick, shrink, upload to your own folder, then the database sets it.
    fun setGroupPhoto(uri: Uri?) {
        scope.launch {
            attempt {
                val url = uri?.let {
                    val (bytes, gif) = withContext(Dispatchers.IO) { readPhoto(context, it, 512) }
                    Repo.uploadPhoto(me.id, bytes, gif)
                }
                Repo.setGroupPhoto(chatId, url)
                url
            }.onSuccess { url -> info = info?.copy(avatarUrl = url); AppState.bumpChats() }
                .onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    var croppingGroup by remember { mutableStateOf<Uri?>(null) }
    val pickGroupPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        if (it == null) return@rememberLauncherForActivityResult
        if (com.porch.app.ui.components.isGif(context, it)) setGroupPhoto(it) else croppingGroup = it
    }
    croppingGroup?.let { u ->
        com.porch.app.ui.components.PhotoCropDialog(u, onDone = { croppingGroup = null; setGroupPhoto(it) }, onCancel = { croppingGroup = null })
    }
    val recorder = remember { VoiceRecorder(context) }
    val recording = recorder.active
    var held by remember { mutableStateOf<Float?>(null) }   // a finger is on the microphone, and how close it is to throwing it away
    var nicknames by remember { mutableStateOf(false) }
    var personOpen by remember { mutableStateOf<String?>(null) }     // someone's picture in a group was tapped
    var customize by remember { mutableStateOf(false) }
    var pickQuick by remember { mutableStateOf(false) }
    var chatIgnored by remember(chatId, me.id) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(chatId, me.id) {
        attempt { Repo.isChatIgnored(chatId) }.onSuccess { chatIgnored = it }
    }
    var muteDialog by remember { mutableStateOf(false) }
    var deleteChat by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { recorder.discard() } }
    // Voice messages play on while you scroll, one after the other, and stop when you leave the chat.
    val voiceList by androidx.compose.runtime.rememberUpdatedState(messages)
    DisposableEffect(chatId, onScreen) {
        val after: (String) -> Message? = { ref -> voiceAfter(voiceList, ref, me.id, VoiceFiles::isNew) }
        if (onScreen) VoicePlayback.next = after
        onDispose { if (onScreen) { if (VoicePlayback.next === after) VoicePlayback.next = null; VoicePlayback.stop() } }
    }
    fun startRecording() {
        runCatching { recorder.start() }.onFailure { AppState.toast("Couldn't start recording.") }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecording() else AppState.toast("Allow the microphone to send voice messages.")
    }

    val extraQuotes = remember(chatId) { androidx.compose.runtime.mutableStateMapOf<Long, Message>() }
    val byId = everyoneHere(members, messages, extraQuotes.toMap())
    fun nameOf(id: String?): String? = byId[id]?.let { it.nickname ?: it.profile?.displayName }
    val other = members.firstOrNull { it.profileId != me.id }
    val kind = info?.kind ?: preview?.kind
    val myself = info?.directKey == "${me.id}:${me.id}"   // the chat with yourself (197)
    val title = if (myself) com.porch.app.data.youName(me.active?.displayName.orEmpty()) else if (kind == "group") info?.name ?: preview?.title ?: "Group" else other?.nickname ?: other?.profile?.displayName ?: preview?.title ?: ""
    val mine = byId[me.id]
    // Messages you sent that are still on their way (or didn't go): shown at once, at the end.
    // (kept in the phone's outbox, so they survive no internet and closing the app)
    // Worked out again only when the messages change (not on every keystroke or scroll).
    val clearedId = mine?.clearedId ?: 0
    val timerSeconds = info?.disappearingSeconds ?: 0
    var showTimer by remember(chatId) { mutableStateOf(false) }
    var settingTimer by remember(chatId) { mutableStateOf(false) }

    // Recheck at the next deadline, including after a missed Realtime event or while offline.
    LaunchedEffect(chatId) {
        snapshotFlow {
            val cached = Outbox.justSent.filter { it.chatId == chatId }
            (messages + cached + listOfNotNull(replyTo, editing, menuFor, holdFor?.first, allEmojisFor)).mapNotNull { it.expiresAtMillis }.minOrNull()
        }.collectLatest { deadline ->
            if (deadline == null) return@collectLatest
            delay((deadline - System.currentTimeMillis()).coerceAtLeast(0))
            val now = System.currentTimeMillis()
            messages.removeAll { it.isExpired(now) }
            Outbox.justSent.removeAll { it.chatId == chatId && it.isExpired(now) }
            if (replyTo?.isExpired(now) == true) replyTo = null
            if (editing?.isExpired(now) == true) {
                stopEdit()
            }
            if (menuFor?.isExpired(now) == true) menuFor = null
            if (holdFor?.first?.isExpired(now) == true) holdFor = null
            if (allEmojisFor?.isExpired(now) == true) allEmojisFor = null
        }
    }
    // "Sam added Nadia", said here at once; the real line takes its place when it comes back from the server.
    val eventsSoon = remember(chatId) { androidx.compose.runtime.mutableStateListOf<Message>() }
    val shown by remember(chatId, clearedId) {
        derivedStateOf {
            val have = messages.filter { it.id > clearedId && it.deletedAt == null && !it.isExpired() }
            val ids = messages.mapTo(HashSet()) { it.id }
            // just sent from here but not in the list yet: show it already (no blink)
            val sentNow = Outbox.justSent.filter { it.chatId == chatId && it.id > clearedId && it.id !in ids && !it.isExpired() }
            val real = if (sentNow.isEmpty()) have else (have + sentNow).sortedBy { it.id }
            real + eventsSoon + Outbox.items.filter { it.chatId == chatId && it.profileId == me.id }.map { it.asMessage() }
        }
    }
    val messageById by remember(messages) { derivedStateOf { messages.associateBy { it.id } } }
    // Replies to messages older than what's loaded: fetch those few so the quote still shows.
    LaunchedEffect(chatId, messages) {
        val missing = messages.mapNotNull { it.replyTo }.filter { it > 0 && it !in messageById && it !in extraQuotes }.distinct().take(50)
        if (missing.isNotEmpty()) runCatching { Repo.messagesByIds(chatId, missing) }.onSuccess { got -> got.forEach { extraQuotes[it.id] = it } }
    }
    val avatarUrl = if (kind == "group") info?.avatarUrl ?: preview?.avatarUrl else if (myself) me.active?.avatarUrl else other?.profile?.avatarUrl ?: preview?.avatarUrl
    val username = other?.profile?.username ?: preview?.username
    val verified = if (kind == "group") null else other?.profile?.verified ?: preview?.verified
    val isBot = other?.profile?.isBot ?: preview?.isBot ?: false
    val caller = com.porch.app.calls.rememberCaller(chatId, kind, members, me.id)
    val amAdmin = byId[me.id]?.role == "admin"
    val canPin = mine != null && members.all { it.requestState == "open" } && (kind == "direct" || amAdmin)
    var pins by remember(chatId, me.id) { mutableStateOf(ChatCache.pins(context, me.id, chatId)) }
    LaunchedEffect(pins) { ChatCache.keepPins(context, me.id, chatId, pins) }
    var showingPin by remember(chatId, me.id) { mutableStateOf<Long?>(null) }   // the one in the bar
    var pinsOpen by remember(chatId, me.id) { mutableStateOf(false) }
    var changingPin by remember(chatId, me.id) { mutableStateOf(false) }
    LaunchedEffect(chatId, me.id, resumes, clearedId, changingPin) {
        if (resumes > 0 && !changingPin) attempt { Repo.pinnedMessages(chatId) }.onSuccess { pins = it }
    }
    // as they are now (edited or deleted meanwhile), newest message first
    val pinned = if (info == null || mine == null) emptyList()
        else pins.map { messageById[it.id] ?: it }.filter { it.chatId == chatId && it.id > clearedId && it.canBePinned() }
    fun togglePin(message: Message) {
        if (changingPin || !canPin || !message.canBePinned()) return
        val add = pinned.none { it.id == message.id }
        changingPin = true
        scope.launch {
            attempt { Repo.setPin("message", message.id, add) }
                .onSuccess {
                    pins = (pins.filter { it.id != message.id } + if (add) listOf(message) else emptyList()).sortedByDescending { it.id }
                    if (add) { showingPin = message.id; if (pins.size > 1) AppState.toast("Pinned. This chat has ${pins.size} pinned messages.") }
                    else if (pinsOpen) AppState.toast("Unpinned", "Undo") { AppState.finish { Repo.setPin("message", message.id, true); pins = (pins.filter { it.id != message.id } + message).sortedByDescending { it.id } } }
                }
                .onFailure { AppState.toast(if ("too_many_pinned" in it.message.orEmpty()) "A chat can have 50 pinned messages. Unpin one first." else Errors.message(it)) }
            changingPin = false
        }
    }
    // A chat head for this chat shows the same, current picture and name.
    LaunchedEffect(avatarUrl, title, loaded) {
        if (loaded && title.isNotEmpty()) com.porch.app.notify.ChatHeadService.current?.updateHead(chatId, title, avatarUrl)
    }
    // a theme from the coin shop: its colours come from the shop's list
    val shopThemes by com.porch.app.ui.components.Looks.items.collectAsState()
    LaunchedEffect(info?.theme) { if (info?.theme != null && ChatStyle.themes.none { it.key == info?.theme }) com.porch.app.ui.components.Looks.wantItems(listOfNotNull(info?.theme)) }
    val chatAccent = ChatStyle.of(info?.theme, shopThemes)?.accent
    val scheme = MaterialTheme.colorScheme
    // A little theme colour without competing with the messages.
    val chromeColor = chatAccent?.let { lerp(scheme.surface, it, 0.09f) } ?: scheme.surface
    val controlColor = chatAccent?.let { lerp(scheme.surfaceContainerHighest, it, 0.13f) } ?: scheme.surfaceContainerHighest
    val chromeLine = scheme.outlineVariant.copy(alpha = 0.6f)
    val sendColor = chatAccent ?: scheme.primary
    val sendInk = if (chatAccent == null) scheme.onPrimary else if (sendColor.luminance() > 0.179f) Color.Black else Color.White
    val sendColors = IconButtonDefaults.filledIconButtonColors(containerColor = sendColor, contentColor = sendInk)

    // Adds new messages and changes edited ones. Unchanged ones are left alone, so the
    // list isn't redrawn for nothing (a refresh that finds nothing new changes nothing).
    fun merge(list: List<Message>) {
        if (list.isEmpty()) return
        val at = HashMap<Long, Int>(messages.size * 2).apply { messages.forEachIndexed { i, m -> put(m.id, i) } }
        var added = false
        list.forEach { m ->
            if (m.isExpired()) return@forEach
            val i = at[m.id]
            if (i == null) { messages.add(m); at[m.id] = messages.lastIndex; added = true }
            else if (messages[i] != m) messages[i] = m
        }
        if (added && messages.zipWithNext().any { (a, b) -> a.id > b.id }) messages.sortBy { it.id }
    }

    // Up to here we have everything. Your own sent message doesn't count: something may have come in just before it.
    val upTo = remember(chatId) { longArrayOf(messages.lastOrNull { it.id > 0 }?.id ?: 0) }
    /** Adds the newest messages, asked for with [limit] when we had everything up to [since]. After a long absence the old ones make room for them. */
    fun mergeNews(block: List<Message>, since: Long, limit: Int = com.porch.app.data.NEWS_MOST) {
        if (block.isEmpty()) return
        if (com.porch.app.data.leavesHole(block, limit, since)) {
            messages.removeAll { it.id > 0 && it.id < block.first().id }
            olderDone = false; ChatCache.startOf.remove(chatId)
        }
        merge(block)
        upTo[0] = maxOf(upTo[0], block.last().id)
    }
    /** What came in since we last had everything. */
    suspend fun refreshNews() { val since = upTo[0]; attempt { Repo.messagesAfter(chatId, since) }.onSuccess { mergeNews(it, since) } }

    LaunchedEffect(chatId) { ChatCache.caughtUp.collect { (id, all) -> if (id == chatId && messages.isNotEmpty()) mergeNews(all.filter { it.id > 0 }, upTo[0], limit = 1) } }

    var markedRead by remember(chatId, me.id) { mutableStateOf(0L) }
    val since = remember(chatId, me.id) { SinceOpened() }   // for the line above the new messages
    suspend fun markRead() {
        if (com.porch.app.data.ViewAs.on) return
        val newest = messages.lastOrNull() ?: return
        val last = newest.id
        ChatCache.readNow(chatId, newest.createdAt)
        if (last > markedRead) attempt { Repo.markChatRead(chatId, me.id, last) }.onSuccess { markedRead = last }
        // In an Android bubble the notification must stay: removing it closes the bubble.
        if (!inBubble) Notifier.clearChat(context, chatId)
        AppState.readHere(chatId, last)
    }

    /** Something the server writes a grey line for: the line shows at once, and the real one is fetched instead of waited for. */
    suspend fun withEvent(words: String, block: suspend () -> Unit) {
        val line = Message(id = -System.nanoTime(), chatId = chatId, senderId = me.id, kind = "system", body = words, createdAt = java.time.Instant.now().toString())
        eventsSoon.add(line)
        try {
            block()
            val since = upTo[0]
            attempt { Repo.messagesAfter(chatId, since) }.onSuccess { new ->
                androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot { eventsSoon.remove(line); mergeNews(new, since) }
            }
        } finally { eventsSoon.remove(line) }
    }

    suspend fun loadAll() {
        // Opened from a notification, Porch may still be reading your saved sign-in: wait for it,
        // or the database answers as if nobody were signed in.
        com.porch.app.data.Backend.ensureSession()
        // Back in a chat you had open a moment ago: everything is still here, so only ask for
        // what came in since (and who has read what), not the whole chat again.
        if (!loaded && messages.isNotEmpty() && info != null && ChatCache.isFresh(chatId)) {
            val last = upTo[0]
            val ok = attempt {
                kotlinx.coroutines.coroutineScope {
                    val newer = async { Repo.messagesAfter(chatId, last) }
                    val m = async { Repo.chatMembers(chatId) }
                    val i = async { Repo.chatInfo(chatId) }
                    Triple(newer.await(), m.await(), i.await())
                }
            }.onSuccess { (newer, m, i) ->
                mergeNews(newer, last)
                members = m
                since.set(m, me.id, upTo[0])
                info = i
                error = if (i == null) "This chat isn't available. You may have left it." else null
            }.isSuccess
            if (ok) {
                loaded = true
                markRead()   // ("read" says it was delivered, too)
                return
            }
        }
        // the three asks go together (not one after another): about a third of the wait
        val had = upTo[0]
        attempt {
            kotlinx.coroutines.coroutineScope {
                val i = async { Repo.chatInfo(chatId) }
                val m = async { Repo.chatMembers(chatId) }
                val msgs = async { Repo.messages(chatId) }
                Triple(i.await(), m.await(), msgs.await())
            }
        }
            .onSuccess { (i, m, msgs) ->
                info = i; members = m
                // Update the saved copy in place (not clear-and-refill), so messages you already
                // had don't leave and come back. Drop only ones that are gone (deleted, cleared).
                val fresh = msgs.map { it.id }.toSet()
                val from = msgs.firstOrNull()?.id
                if (from == null) messages.clear() else messages.removeAll { it.id >= from && it.id !in fresh }
                mergeNews(msgs, had, limit = 40); since.set(m, me.id, upTo[0]); olderDone = msgs.size < 40; error = null
                if (olderDone) ChatCache.startOf[chatId] = messages.firstOrNull()?.id ?: 0
                ChatCache.keep(context, me.id, chatId, ChatCache.Loaded(i, m, msgs))
                if (i == null) error = "This chat isn't available. You may have left it."
            }
            .onFailure { error = Errors.message(it) }
        loaded = true
        markRead()
    }

    LaunchedEffect(chatId, me.id) {
        // read as soon as it opens: the list and the badge don't wait for the server
        ChatCache.readNow(chatId)
        if (!inBubble) Notifier.clearChat(context, chatId)
        loadAll()
    }
    LaunchedEffect(chatId, me.id, resumes) {
        if (resumes > 1) attempt { Repo.chatInfo(chatId) }.onSuccess { i -> if (i != null) info = i }
    }
    // Keep the copy in memory up to date while the chat is open (messages you send and get,
    // edits, members), so coming back to it (another chat head and back) shows exactly what
    // you saw last, not the copy from when you first opened it. Saved on the phone on leaving.
    LaunchedEffect(chatId) {
        snapshotFlow { if (loaded && info != null) ChatCache.Loaded(info, members, messages.filter { it.id > 0 }.takeLast(300)) else null }
            .collect { if (it != null) ChatCache.note(chatId, it, seen = Notifier.visibleChatId == chatId) }
    }
    DisposableEffect(chatId) {
        onDispose { ChatCache.loaded[chatId]?.let { ChatCache.keep(context, me.id, chatId, it) } }
    }
    // Who has read what comes with the live update itself: shown at once, nothing to download.
    LaunchedEffect(chatId, me.id) {
        AppState.memberRows.collect { row ->
            if (row.chatId == chatId && members.isNotEmpty()) {
                members = members.withRow(row) ?: attempt { Repo.chatMembers(chatId) }.getOrDefault(members)
            }
        }
    }
    // Someone joined or left, or you came back to the app: load the members again.
    LaunchedEffect(chatId, me.id, peopleVersion, resumes.coerceAtLeast(1)) {
        if (!loaded) return@LaunchedEffect
        com.porch.app.data.Backend.ensureSession()
        attempt { Repo.chatMembers(chatId) }.onSuccess { members = it }
    }
    // Member/read-receipt/reaction changes don't require fetching message bodies again.
    // On foreground return, still reconcile in case Realtime missed an edit or removal.
    // Only this chat's changes count. A new message needs only what's newer; an edit or removal,
    // or coming back to the app, also checks the recent messages again.
    LaunchedEffect(chatId, me.id, loaded, historyMark, resumes) {
        if (!com.porch.app.data.shouldRefreshChatHistory(
                loaded, historyMark.version, checkedHistory.version, resumes, checkedHistoryResume,
            )) return@LaunchedEffect
        val full = historyMark.edits != checkedHistory.edits || (resumes > 1 && resumes != checkedHistoryResume)
        com.porch.app.data.Backend.ensureSession()
        val last = upTo[0]
        val lastSystem = messages.lastOrNull { it.kind == "system" }?.id ?: 0
        val seen = historyMark
        attempt {
            kotlinx.coroutines.coroutineScope {
                val newer = async { Repo.messagesAfter(chatId, last) }
                val recent = if (full) async { Repo.messages(chatId) } else null
                (recent?.await() ?: emptyList()) to newer.await()
            }
        }.onSuccess { (recent, newer) ->
            if ((recent + newer).any { it.kind == "system" && it.id > lastSystem }) {
                attempt { Repo.chatInfo(chatId) }.onSuccess { i -> if (i != null) info = i }
                attempt { Repo.chatMembers(chatId) }.onSuccess { members = it }   // the line may say someone joined or left
            }
            mergeNews(newer, last)
            merge(recent)
            checkedHistory = seen
            checkedHistoryResume = resumes.coerceAtLeast(1)
            markRead()
        }
    }
    // Reactions: reload when messages or this chat's reactions change, you react, or you come back to the app.
    // A message that only just arrived has none yet (and says so itself when it gets one), so it asks nothing.
    val reactsAsked = remember(chatId) { com.porch.app.data.ReactionsAsked() }
    LaunchedEffect(messages.size, messages.lastOrNull()?.id, reactionMark, resumes.coerceAtLeast(1), reactTick) {
        val ids = messages.takeLast(200).map { it.id }.filter { it > 0 }
        if (ids.isEmpty()) return@LaunchedEffect
        val why = listOf(reactionMark, resumes.coerceAtLeast(1), reactTick)
        if (reactsAsked.covers(why, messages.takeLast(200))) return@LaunchedEffect
        val saves = reactSaves
        attempt { Repo.messageReactions(ids) }.onSuccess {
            // asked before your last reaction was saved: out of date, and a newer answer is coming
            if (saves == reactSaves) {
                reactsAsked.done(why, ids)
                savedReacts = it.groupBy { r -> r.messageId }
                ChatCache.reactions.putIfAbsent(chatId, savedReacts)
            }
            if (!reactsReady) { repeat(2) { androidx.compose.runtime.withFrameNanos { } }; reactsReady = true }
        }
    }
    fun react(m: Message, emoji: String) {
        if (m.id <= 0) return   // still sending
        val had = reacts[m.id]?.firstOrNull { it.profileId == me.id }?.emoji
        val next = if (had == emoji) null else emoji
        // Show it straight away; it goes back to what is saved if the database says no.
        val tap = ReactionTap(next)
        pendingReacts = pendingReacts + (m.id to tap)
        scope.launch {
            // one at a time, so quick taps are saved in the order you made them
            reactSaving.withLock { attempt { Repo.setMessageReaction(m.id, me.id, next) } }
                .onSuccess { reactSaves++; savedReacts = savedReacts.withMine(m.id, me.id, next); reactTick++ }
                .onFailure { AppState.toast(Errors.message(it)) }
            pendingReacts = pendingReacts.settle(m.id, tap)
        }
    }

    // A vote shows at once; the database's answer follows. Quick taps go one after another, and only the last answer counts.
    val pollSaves = remember(chatId) { kotlinx.coroutines.sync.Mutex() }
    val pollTaps = remember(chatId) { HashMap<Long, Int>() }
    fun setPoll(id: Long, change: (com.porch.app.data.ChatPoll) -> com.porch.app.data.ChatPoll) {
        val i = messages.indexOfFirst { it.id == id }
        messages.getOrNull(i)?.let { m -> m.poll?.let { messages[i] = m.copy(poll = change(it)) } }
    }
    fun vote(m: Message, choice: Int) {
        val poll = m.poll ?: return
        if (m.id <= 0 || poll.ended || com.porch.app.data.ViewAs.on) return
        val before = poll.of(me.id)
        val picked = poll.tapped(me.id, choice)
        val tap = (pollTaps[m.id] ?: 0) + 1
        pollTaps[m.id] = tap
        setPoll(m.id) { it.with(me.id, picked) }
        scope.launch {
            pollSaves.lock()
            try {
                attempt { Repo.voteChatPoll(m.id, picked) }
                    .onSuccess { saved -> if (pollTaps[m.id] == tap) setPoll(m.id) { saved } }
                    .onFailure { if (pollTaps[m.id] == tap) setPoll(m.id) { it.with(me.id, before) }; AppState.toast(Errors.message(it)) }
            } finally { pollSaves.unlock() }
        }
    }

    // The list is drawn from the bottom (newest first, like Messenger): it opens on the
    // newest message by itself, and the keyboard, new messages and photos that load late
    // push older messages up instead of moving what you are reading.
    var settled by remember(chatId) { mutableStateOf(false) }
    LaunchedEffect(chatId, messages.isNotEmpty(), loaded) { if (messages.isNotEmpty() || loaded) settled = true }
    // Opening a chat: the messages you already had (saved copy, then the fresh load) just appear,
    // with no sliding in. Only what arrives once the chat is open moves like a new message.
    // Same when you come back to the app: what came in while you were away is already "seen".
    var live by remember(chatId) { mutableStateOf(false) }
    val seenPlaces = remember(chatId) { SeenPlaces() }
    // With messages already on screen, one that comes a moment after opening slides in too (it used to jump in).
    LaunchedEffect(chatId, resumes) {
        live = false
        val had = messages.isNotEmpty()
        if (!had) snapshotFlow { loaded }.first { it }
        kotlinx.coroutines.delay(if (had) 250 else 800)
        live = true
    }
    // Are you reading the newest messages? Only your own scrolling changes this. (Index alone
    // can't tell: when new messages arrive the list keeps the message you saw in place, so
    // it moves up by one for each new message, even though you never scrolled.)
    var stick by remember(chatId) { mutableStateOf(true) }
    // A video goes alone, with what is written as its words. It shows in the chat at once and is made small and sent meanwhile.
    val pickMedia = com.porch.app.ui.components.rememberMediaPick(MAX_PHOTOS, chat = true, havePhotos = photos.isNotEmpty(), onPhotos = ::addPhotos) { film ->
        Outbox.addVideo(chatId, me.id, text.text.trim(), replyTo?.id, film)
        text = TextFieldValue(""); replyTo = null; stick = true
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 48) }
            .collect { (scrolling, bottom) -> if (scrolling) stick = bottom }
    }
    // Load older messages when scrolled to the top.
    val atTop by remember(listState) {
        derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= listState.layoutInfo.totalItemsCount - 1 }
    }
    LaunchedEffect(atTop, loaded, settled, olderDone, messages.firstOrNull()?.id) {
        if (loaded && settled && !olderDone && !loadingOlder && atTop && messages.isNotEmpty()) {
            loadingOlder = true
            attempt { Repo.messages(chatId, beforeId = messages.first().id) }
                .onSuccess { older ->
                    olderDone = older.size < 40
                    // older messages go on top; what you are reading stays put
                    merge(older)
                    if (olderDone) ChatCache.startOf[chatId] = messages.firstOrNull()?.id ?: 0
                }
            loadingOlder = false
        }
    }
    // While this chat is on screen, don't show notifications for it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Only a chat inside Porch itself puts the heads aside; in a head's own window they stay lined up above it.
    val insidePorch = !inBubble && onOpenApp == null
    DisposableEffect(chatId, lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> {
                    // what came in by push while this chat was kept ready: there from the first frame
                    live = false   // (simply there, not sliding in)
                    if (resumes > 0) ChatCache.loaded[chatId]?.messages?.let { mergeNews(it.filter { m -> m.id > 0 }, upTo[0], limit = 1) }
                    resumes++; Notifier.visibleChatId = chatId; if (!inBubble) Notifier.clearChat(context, chatId)
                    if (insidePorch) com.porch.app.notify.ChatHeads.setInAppChat(chatId)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (Notifier.visibleChatId == chatId) Notifier.visibleChatId = null
                    // leaving Porch (or a head's window on top): the heads come back
                    if (insidePorch && com.porch.app.notify.ChatHeads.inAppChat == chatId) com.porch.app.notify.ChatHeads.setInAppChat(null)
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs); if (Notifier.visibleChatId == chatId) Notifier.visibleChatId = null
            if (insidePorch && com.porch.app.notify.ChatHeads.inAppChat == chatId) com.porch.app.notify.ChatHeads.setInAppChat(null)
        }
    }

    // Your message goes into the phone's outbox at once: it is sent straight away, or,
    // with no internet, waits there and goes by itself when the connection is back.
    fun queue(o: Outgoing, onQueued: () -> Unit = {}) {
        val reply = replyTo
        if (o.photos.isNotEmpty()) sending = true
        scope.launch {
            try {
                attempt {
                    val pending = withContext(Dispatchers.IO) {
                        val paths = Outbox.keepPhotos(o.photos) { readChatPhoto(context, it) }
                        Pending(
                            id = o.id, chatId = chatId, profileId = me.id, body = o.body,
                            photoPath = paths.firstOrNull(), additionalPhotoPaths = paths.drop(1),
                            voicePath = o.voice?.let { Outbox.keepFile(it.bytes, "m4a") }, voiceMs = o.voice?.ms ?: 0, voiceWave = o.voice?.wave,
                            replyTo = o.replyTo, createdAt = o.createdAt, sticker = o.sticker,
                        )
                    }
                    Outbox.add(pending)
                    if (replyTo == reply) replyTo = null
                    onQueued()
                }.onFailure { AppState.toast(Errors.message(it)) }
            } finally {
                if (o.photos.isNotEmpty()) sending = false
            }
        }
    }
    // Sent from the outbox (now, or later when the internet came back): show the real message.
    LaunchedEffect(chatId) {
        Outbox.sent.collect { (_, msg) -> if (msg.chatId == chatId) { merge(listOf(msg)); markRead() } }
    }

    // Through the outbox like any message: it shows at once, and waits when there's no internet.
    fun sendSticker(sticker: String) {
        if (timerSeconds > 0) { AppState.toast("Only text can be sent while disappearing messages are on."); return }
        Stickers.remember(context, me.id, sticker)
        queue(Outgoing(-System.nanoTime(), "", emptyList(), null, replyTo?.id, java.time.Instant.now().toString(), sticker = sticker))
    }

    fun sendVoice() {
        if (timerSeconds > 0) {
            recorder.discard()
            AppState.toast("Only text can be sent while disappearing messages are on.")
            return
        }
        val answers = replyTo?.id
        scope.launch {
            runCatching { recorder.finish() }
                .onSuccess { clip ->
                    if (clip == null) AppState.toast("Too short. Hold the microphone while you talk, or tap it once.")
                    else queue(Outgoing(-System.nanoTime(), "", emptyList(), clip, answers, java.time.Instant.now().toString()))
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; AppState.toast("Couldn't save the recording. Please try again.") }
        }
    }

    fun send() {
        val body = text.text.trim()
        if (sending || (body.isEmpty() && photos.isEmpty())) return
        if (timerSeconds > 0 && photos.isNotEmpty()) {
            AppState.toast("Remove the photos to send a disappearing text.")
            return
        }
        val editingNow = editing
        if (editingNow != null) {
            // Edit: change it on screen at once, put it back if saving fails.
            stopEdit()
            if (!isRealEdit(editingNow, body)) return
            merge(listOf(editingNow.copy(body = body, editedAt = java.time.Instant.now().toString())))
            scope.launch {
                attempt { Repo.editMessage(editingNow.id, body) }
                    .onFailure { merge(listOf(editingNow)); AppState.toast(Errors.message(it)) }
            }
            return
        }
        val draft = text
        val selected = photos
        val o = Outgoing(-System.nanoTime(), body, selected, null, replyTo?.id, java.time.Instant.now().toString())
        if (selected.isEmpty()) { text = TextFieldValue(""); draftBox.keep("") }
        queue(o) {
            if (selected.isNotEmpty() && text == draft) text = TextFieldValue("")
            photos = photos - selected.toSet()
        }
    }

    // Who else is typing right now (live, nothing stored).
    val typingState = rememberTyping(chatId, me.id)
    // Seen, at once: the newest message is on this screen, so whoever wrote it hears so straight away (not while
    // you haven't accepted their request). `markRead` saves it in the database as before.
    val newestHere = messages.lastOrNull { it.id > 0 }
    val iAmIn = members.any { it.profileId == me.id && it.requestState == "open" }
    LaunchedEffect(newestHere?.id, typingState.joined, iAmIn) {
        if (newestHere != null && iAmIn && newestHere.senderId != me.id) typingState.tellSeen(me.id, newestHere.id)
    }
    LaunchedEffect(chatId) {
        snapshotFlow { typingState.seen.toMap() to (messages.lastOrNull { it.id > 0 }?.id ?: 0L) }
            .collect { (seen, newest) -> members = members.withSeen(seen, newest, System.currentTimeMillis()) }
    }
    // When each message first showed here (0: it was there when the chat opened), so only new ones slide in.
    val arrived = remember(chatId) { HashMap<Long, Long>() }
    remember(shown, live) { val now = System.currentTimeMillis(); shown.forEach { m -> arrived.getOrPut(Outbox.keyOf(m.id)) { if (live) now else 0L } } }
    val typers = stillTyping(typingState.who, shown.lastOrNull()?.senderId, shown.lastOrNull()?.let { arrived[Outbox.keyOf(it.id)] } ?: 0L)
    LaunchedEffect(text.text) {
        if (text.text.isNotBlank()) { if (editing == null) typingState.ping(me.id) }
        else {
            // emptied, not sent: sending also empties it, and then the message itself ends the dots
            kotlinx.coroutines.delay(150)
            val mineNow = shown.lastOrNull()?.takeIf { it.senderId == me.id }?.let { it.id < 0 || System.currentTimeMillis() - (arrived[Outbox.keyOf(it.id)] ?: 0L) < 3000 } == true
            if (!mineNow) typingState.stopped(me.id)
        }
    }
    LaunchedEffect(text.text, editing) { if (editing == null) { kotlinx.coroutines.delay(400); draftBox.keep(text.text) } }
    LaunchedEffect(draftBox, editing) { if (editing == null) draftBox.changedElsewhere { now, before -> if (text.text == before) text = TextFieldValue(now, androidx.compose.ui.text.TextRange(now.length)) } }
    DisposableEffect(chatId) { onDispose { if (editing == null) draftBox.keep(text.text) } }
    LaunchedEffect(shown.lastOrNull()?.id) { shown.lastOrNull()?.senderId?.let { typingState.who.remove(it) } }

    /** Brings a message into view and lights it up (search results, and tapping a reply's quote). */
    fun jumpTo(id: Long) {
        if (id <= clearedId) { AppState.toast("That message was cleared from this chat."); return }
        scope.launch {
            val oldest = messages.firstOrNull { it.id > 0 }?.id
            if (oldest != null && id < oldest) {
                val r = attempt { Repo.messagesBetween(chatId, id, oldest, 2000) }
                val got = r.getOrNull()
                if (got == null) { AppState.toast(r.exceptionOrNull()?.let { Errors.message(it) } ?: "Couldn't open it"); return@launch }
                if (got.size >= 2000) { AppState.toast("That message is too far back to open here."); return@launch }
                merge(got)
            }
            kotlinx.coroutines.delay(60)   // let the list draw the loaded messages
            val at = shown.indexOfFirst { it.id == id }
            if (at < 0) { AppState.toast("That message is no longer here."); return@launch }
            flashId = id
            listState.animateToMiddle(shown.lastIndex - at + 1)
            kotlinx.coroutines.delay(2000)
            if (flashId == id) flashId = null
        }
    }

    val nearEnd by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex <= 2   // 0 is the line at the bottom
        }
    }
    // Anchor the bottom in the same layout pass as new items, instead of starting another
    // scroll animation while the previous batch is still moving. Rows animate their placement.
    val latest = shown.lastOrNull()
    val latestKey = latest?.let { Outbox.keyOf(it.id) }
    var followedKey by remember(chatId, me.id) { mutableStateOf<Long?>(null) }
    BeforeDrawing(latestKey, typers.isNotEmpty(), loaded) {
        if (latest == null) return@BeforeDrawing
        val justQueuedHere = latest.id < 0 && latest.senderId == me.id && latestKey != followedKey
        followedKey = latestKey
        if (stick || justQueuedHere) {
            listState.requestScrollToItem(0)
            stick = true
        }
    }

    // Back puts the keyboard away first, so it doesn't hang over the chat list.
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val openGallery = rememberGallery({ stickersOpen = false; plusOpen = false; galleryOpen = true; keyboard?.hide() }, pickMedia.phone)

    // Put aside (another chat head, or the window was closed) but kept ready: tidy up as if it were left.
    LaunchedEffect(onScreen) {
        if (onScreen) return@LaunchedEffect
        if (recorder.active) recorder.discard()
        if (editing == null) draftBox.keep(text.text)
        ChatCache.loaded[chatId]?.let { ChatCache.keep(context, me.id, chatId, it) }
        delay(200)   // once it's out of sight, so nothing jumps while it goes
        stickersOpen = false; galleryOpen = false; plusOpen = false; gamesOpen = false; coinsOpen = false; pollOpen = false; pollVotes = null; searchOpen = false; infoOpen = false
        holdFor = null; menuFor = null; allEmojisFor = null; flashId = null
        stick = true
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) listState.requestScrollToItem(0)
    }

    // Quoting or editing a message: the keyboard comes up by itself, like Messenger.
    LaunchedEffect(writeTo) {
        if (writeTo == 0) return@LaunchedEffect
        stickersOpen = false; galleryOpen = false; plusOpen = false
        if (!writeNow) kotlinx.coroutines.delay(50)   // a sheet or menu that was open has to let go of the keyboard first
        if (runCatching { composerFocus.requestFocus() }.isSuccess) keyboard?.show()
        val changing = editing?.id ?: return@LaunchedEffect
        kotlinx.coroutines.delay(350)   // the keyboard is up
        val at = shown.indexOfFirst { it.id == changing }
        if (at >= 0) listState.keepInSight(shown.lastIndex - at + 1)
    }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            Column {
            TopAppBar(
                expandedHeight = 56.dp,
                colors = TopAppBarDefaults.topAppBarColors(containerColor = chromeColor),
                navigationIcon = { if (!inBubble) BackButton { keyboard?.hide(); onBack() } },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable(enabled = info != null) { infoOpen = true }) {
                        val active by AppState.activeNow.collectAsState()
                        val otherState = if (kind != "group") active[other?.profileId] else null
                        val story = stories.of(other?.profileId.takeIf { kind != "group" })
                        Box(if (story == null) Modifier else Modifier.padding(start = 2.dp).then(stories.circle(story, 34.dp))) {
                            Avatar(avatarUrl, title.ifEmpty { " " }, 34.dp)
                            com.porch.app.ui.components.ActiveDot(otherState, 10.dp, Modifier.align(Alignment.BottomEnd))
                        }
                        Spacer(Modifier.width(Space.sm))
                        Column {
                            if (title.isNotEmpty()) NameLine(title, verified, isBot, id = other?.profileId.takeIf { kind != "group" },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                            // last seen: asked once when the chat opens, and again when they go offline
                            var seenAt by com.porch.app.ui.components.rememberLast<String?>("last-seen/${other?.profileId}", null)
                            LaunchedEffect(other?.profileId, otherState) {
                                val id = other?.profileId
                                if (kind != "group" && id != null && otherState == null) attempt { Repo.lastSeen(id) }.onSuccess { seenAt = it }
                            }
                            val sub = when {
                                myself -> "Message yourself"
                                kind == "group" && members.isNotEmpty() -> {
                                    val online = members.count { m -> m.profileId != me.id && active[m.profileId].let { it == "online" || it == "playing" } }
                                    "${members.size} members" + if (online > 0) " · $online online" else ""
                                }
                                otherState == "online" || otherState == "playing" -> "Active now"
                                otherState == "dnd" && kind != "group" -> "Do not disturb"
                                kind != "group" && seenAt != null -> lastSeenLabel(seenAt!!, minuteNow())
                                kind != "group" && username != null -> "@$username"
                                else -> null
                            }
                            if (sub != null) HeaderLine(sub)
                        }
                    }
                },
                actions = {
                    // always there, so they don't pop in once the chat has loaded
                    com.porch.app.calls.CallButton(caller)
                    IconButton(onClick = { searchOpen = true }, enabled = info != null, modifier = Modifier.size(48.dp)) {
                        Icon(PorchIcons.Search, "Search in this chat", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { infoOpen = true }, enabled = info != null, modifier = Modifier.size(48.dp)) {
                        Icon(PorchIcons.Info, "Chat info", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
            )
            HorizontalDivider(thickness = 0.5.dp, color = chromeLine)
            }
        },
    ) { pad ->
        // The keyboard covers the phone's navigation strip: without "consume" its height was added twice (a black bar above the keyboard).
        Box(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize().imePadding().onPlaced { screenAt[0] = it }) {
        Column(Modifier.fillMaxSize()) {
            if (pinned.isNotEmpty()) {
                PinnedBar(pinned, showingPin, chromeColor, accent = chatAccent ?: MaterialTheme.colorScheme.primary,
                    onOpen = { m -> jumpTo(m.id); showingPin = nextPin(pinned, m.id) }, onAll = { pinsOpen = true })
                HorizontalDivider(thickness = 0.5.dp, color = chromeLine)
            }
            when {
                error != null && messages.isEmpty() -> ErrorState(error!!) { scope.launch { loadAll() } }
                !loaded && messages.isEmpty() -> {
                    // not in the chat list: a new chat, so who it is with instead of grey bubbles that turn into nothing
                    val maybeNew = remember(chatId) { preview?.kind == "direct" && ChatCache.list?.none { it.id == chatId } == true }
                    if (maybeNew) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { ChatIntro(me.id, title, avatarUrl, username, verified, isBot, null, null) }
                    else ChatSkeleton(Modifier.weight(1f).fillMaxWidth())
                    // the message box keeps its place while the chat loads
                    HorizontalDivider(thickness = 0.5.dp, color = chromeLine)
                    Box(Modifier.background(chromeColor)) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs, vertical = Space.sm), verticalAlignment = Alignment.Bottom) {
                            ChatMessageBar(text, {}, controlColor, ComposerActions({}, {}, {}, {}, {}, {}, {}), modifier = Modifier.weight(1f).padding(start = Space.xs), fieldModifier = Modifier,
                                chatId = chatId, people = emptyList(), allowEveryone = false, extras = true, canRecord = text.text.isBlank(), canSticker = true, stickersOpen = false, plusOpen = false)
                            Spacer(Modifier.width(Space.xs))
                            QuickReactionButton(ChatStyle.QUICK_DEFAULT) {}
                        }
                        Spacer(Modifier.matchParentSize().clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {})   // not ready yet
                    }
                }
                else -> {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                    val backdrop = chatAccent?.let { accent ->
                        Modifier.background(androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(accent.copy(alpha = 0.13f), accent.copy(alpha = 0.025f), accent.copy(alpha = 0.1f))))
                    } ?: Modifier
                    val new = remember(shown, since.readTo, since.newest, olderDone) { if (com.porch.app.data.ViewAs.on) null else newHere(shown, since.readTo, since.newest, me.id, olderDone) }
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().onPlaced { screenAt[1] = it }.then(backdrop), reverseLayout = true,
                        contentPadding = PaddingValues(start = Space.md, end = Space.md, top = Space.sm, bottom = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom)) {
                        // Drawn from the bottom: the first item here is the lowest on screen.
                        // Seen: each other person's picture under the newest message they have read (like the website).
                        val seenAt = members.filter { it.profileId != me.id && it.lastReadId > 0 && it.requestState == "open" }.mapNotNull { mem ->
                            shown.lastOrNull { it.id in 1..mem.lastReadId }?.let { it.id to mem }
                        }.groupBy({ it.first }, { it.second })
                        // Under your message while it is the newest, until someone has seen it: Sent, then Delivered (like Messenger).
                        val newest = shown.lastOrNull()
                        val myLast = newest?.takeIf { it.senderId == me.id && !it.failed && it.kind != "system" }
                        val others = members.filter { it.profileId != me.id }
                        val myLastState = myLast?.let { ml ->
                            when {
                                ml.id < 0 -> ""   // on its way
                                myself -> null
                                others.any { it.requestState == "open" && it.lastReadId >= ml.id } -> null   // their picture shows instead
                                others.any { it.lastDeliveredId >= ml.id } -> "Delivered"
                                else -> "Sent"
                            }
                        }
                        // The person whose message is the last one is typing more: the dots join it and take over the picture.
                        val dotsFollow = dotsFollow(newest, typers, System.currentTimeMillis())
                        // Always there and always the same height (taller only while someone types), so nothing above it hops.
                        item(key = "foot") {
                            ChatFoot(myLastState, newest?.let { seenAt[it.id] }.orEmpty(), seenPlaces, live, { nameOf(it) }, typing = if (typers.isEmpty()) null else ({
                                val group = info?.kind == "group"
                                TypingBubble(typers.map { who -> Typer(nameOf(who) ?: "Someone", byId[who]?.profile?.avatarUrl ?: avatarUrl.takeIf { !group }) },
                                    Modifier.riseIn(live), follows = dotsFollow, pop = live)
                            }))
                        }
                        val newFirst = new?.first
                        itemsIndexed(shown.asReversed(), key = { _, m -> Outbox.keyOf(m.id) }) { idx, m ->
                            val at = shown.lastIndex - idx   // its place from the oldest
                            val prev = shown.getOrNull(at - 1)
                            val next = shown.getOrNull(at + 1)
                            val lit by androidx.compose.animation.animateColorAsState(
                                if (flashId == m.id) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent,
                                androidx.compose.animation.core.tween(400), label = "found")
                            // (above its neighbours while a "seen" picture glides past them)
                            val justCame = remember { live && idx < 3 && System.currentTimeMillis() - (arrived[Outbox.keyOf(m.id)] ?: 0L) < 400 }
                            Box(Modifier.zIndex(if (seenAt.containsKey(m.id)) 1f else 0f).then(if (live) Modifier.animateItem(
                                fadeInSpec = androidx.compose.animation.core.tween(90),
                                placementSpec = if (growth.busy) null else androidx.compose.animation.core.tween(CHAT_MOVE_MS),
                                fadeOutSpec = null,
                            ) else Modifier).riseIn(justCame)) {
                            Column(Modifier.padding(end = if (m.senderId == me.id && m.kind != "system") SEEN_MARGIN else 0.dp).background(lit, RoundedCornerShape(12.dp))) {
                                val timeLine = needsTimeLine(prev, m)
                                if (timeLine) ChatTimeLine(m.createdAt)
                                val mine = m.senderId == me.id
                                if (m.id == newFirst) NewLine()
                                if (m.kind == "system") ChatEventLine(m.body, m.senderId == me.id) else {
                                    val first = timeLine || m.id == newFirst || !sameGroup(prev, m)
                                    val lastInGroup = (!sameGroup(m, next) && !(idx == 0 && dotsFollow)) || (next != null && (next.id == newFirst || needsTimeLine(m, next)))
                                    val sender = byId[m.senderId]?.profile
                                    CompositionLocalProvider(LocalChatTheme provides ChatStyle.of(info?.theme, shopThemes), LocalListGrowth provides growth, com.porch.app.calls.LocalCaller provides caller,
                                        LocalBubbleEnds provides bubbleEnds(prev, next)) {
                                    MessageBubble(
                                        m, mine, first = first, last = lastInGroup,
                                        senderName = if (info?.kind == "group" && prev?.senderId != m.senderId) nameOf(m.senderId) ?: "Someone" else null,
                                        senderAvatar = sender?.avatarUrl ?: avatarUrl.takeIf { info?.kind != "group" },   // (never the group's picture for a person)
                                        // the person's initials when they have no photo (never "?")
                                        avatarName = nameOf(m.senderId) ?: sender?.displayName ?: title,
                                        showAvatar = !mine,
                                        quoted = m.replyTo?.let { messageById[it] ?: extraQuotes[it] }?.takeIf { it.id > clearedId && !it.isExpired() },
                                        onOpenQuote = m.replyTo?.let { q -> { jumpTo(q) } },
                                        quotedName = m.replyTo?.let { messageById[it] ?: extraQuotes[it] }?.let { q ->
                                            if (q.senderId == me.id) "yourself".takeIf { mine } ?: "you" else nameOf(q.senderId)
                                        },
                                        reactions = reacts[m.id].orEmpty(),
                                        moveReactions = live && (reactsReady || pendingReacts.containsKey(m.id)),
                                        onLongPress = { if (m.id > 0) openMenu(m) },
                                        onDoubleTap = { react(m, com.porch.app.data.MyReactions.quickKind) },
                                        onRetry = { Outbox.retry(m.id) },
                                        onDiscard = { Outbox.discard(m.id) },
                                        onOpenPost = onOpenPost,
                                        onReply = { quote(m, now = true) },
                                        onOpenReactions = { reactorsFor = m.id },
                                        onOpenSender = { if (info?.kind == "group" && byId[m.senderId]?.role.let { it != null && it != "former" }) personOpen = m.senderId else sender?.let { onOpenProfile(it.username) } },
                                        onOpenProfile = onOpenProfile,
                                        onSendSticker = { sendSticker(it) },
                                        coinsTo = if (info?.kind == "group") m.coins?.to?.let { if (it == me.id) "you" else nameOf(it) ?: "someone" } else null,
                                        pollCard = m.poll?.let { poll -> { modifier, hold ->
                                            ChatPollCard(com.porch.app.data.ChatPoll.question(m.body), poll, me.id, { byId[it]?.profile }, { vote(m, it) }, { pollVotes = m.id }, hold, modifier)
                                        } },
                                    )
                                    }
                                }
                            }
                            // read up to an older message: beside it, in the margin
                            if (idx > 0) seenAt[m.id]?.let { SeenBy(it, seenPlaces, live, Modifier.align(Alignment.BottomEnd), beside = true) { id -> nameOf(id) } }
                            PickOver(pick, m, m.senderId == me.id)
                            }
                        }
                        item(key = "top") { if (loadingOlder) SmallLoading()
                            else if (kind == "direct" && (shown.isEmpty() || (olderDone && clearedId == 0L))) Box(if (shown.isEmpty()) Modifier.fillMaxWidth().fillParentMaxHeight(0.95f) else Modifier.fillMaxWidth().padding(top = Space.xl, bottom = Space.lg), contentAlignment = Alignment.Center) {
                                ChatIntro(me.id, title, avatarUrl, username, verified, isBot, username?.takeIf { !myself }?.let { u -> { onOpenProfile(u) } }, myself = myself, onHello =
                                    if (!myself && shown.isEmpty() && mine != null && mine.requestState == "open" && !com.porch.app.data.ViewAs.on) ({
                                        queue(Outgoing(-System.nanoTime(), "👋", emptyList(), null, null, java.time.Instant.now().toString()))
                                    }) else null)
                            }
                            else if (shown.isEmpty()) EmptyState(PorchIcons.Message, "No messages yet", "Say hello!") }
                    }
                    NewPill(new, new?.first?.let { Outbox.keyOf(it) }, since, listState, Modifier.align(Alignment.TopCenter).padding(Space.sm)) { jumpTo(it) }
                    // Scrolled up to read older messages: a round button back to the newest.
                    androidx.compose.animation.AnimatedVisibility(
                        !nearEnd && shown.size > 8,
                        enter = androidx.compose.animation.scaleIn() + androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.scaleOut() + androidx.compose.animation.fadeOut(),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(Space.md),
                    ) {
                        Surface(
                            onClick = { scope.launch { listState.animateScrollToItem(0) } },
                            shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 4.dp,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) { Icon(PorchIcons.Down, "Newest messages") }
                        }
                    }
                    }
                    if (com.porch.app.data.ViewAs.on) {
                        Text("Read-only view: you can't write here. Hold a message to remove it. Opening this chat is in the audit log.",
                            Modifier.fillMaxWidth().background(chromeColor).padding(horizontal = Space.lg, vertical = Space.md),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (pick.on) {
                        PickBar(pick, shown, me.id, chromeColor,
                            onCopy = { l -> clipboard.setText(AnnotatedString(pickedWords(l) { nameOf(it) ?: "Someone" })); AppState.toast("Copied") },
                            onForward = { forwarding = it }, onUnsend = { unsending = it })
                    } else if (mine != null && mine.requestState != "open") {
                        // someone you don't know wrote to you: still waiting, or you declined it before
                        var answering by remember(chatId) { mutableStateOf(false) }
                        var blocking by remember(chatId) { mutableStateOf(false) }
                        fun answer(accept: Boolean) {
                            if (answering) return
                            answering = true
                            scope.launch {
                                attempt { Repo.answerRequest(chatId, accept) }
                                    .onSuccess {
                                        AppState.bumpChats(); AppState.refreshChatUnread()
                                        if (accept) members = members.map { it.copy(requestState = "open") } else { declinedToast(chatId); onBack() }
                                    }.onFailure { AppState.toast(Errors.message(it)) }
                                answering = false
                            }
                        }
                        if (mine.requestState == "pending") RequestBar(title.ifEmpty { "Someone" }, answering, ::answer, onBlock = other?.let { { blocking = true } })
                        else DeclinedBar(title, answering) { answer(true) }
                        if (blocking && other != null) ConfirmDialog("Block $title?", "They won't be able to message you, see your posts or find your profile. They aren't told.", "Block", danger = true,
                            onConfirm = {
                                blocking = false
                                scope.launch {
                                    attempt { Repo.setBlocked(me.id, other.profileId, true); if (mine.requestState == "pending") Repo.answerRequest(chatId, false) }
                                        .onSuccess { AppState.toast("Blocked"); AppState.bumpChats(); onBack() }.onFailure { AppState.toast(Errors.message(it)) }
                                }
                            }, onDismiss = { blocking = false })
                    } else if (messages.isNotEmpty() && kind != "group" && other != null && other.requestState != "open") {
                        WaitingBar(title)
                    } else {
                    // Keep the composer inside the existing keyboard-aware layout.
                    Column(Modifier.fillMaxWidth().background(chromeColor)) {
                    HorizontalDivider(thickness = 0.5.dp, color = chromeLine)
                    if (timerSeconds > 0) TimerPill(chatTimerLabels[timerSeconds].orEmpty(), if (members.all { it.requestState == "open" } && (kind != "group" || amAdmin)) ({ showTimer = true }) else null)
                    com.porch.app.ui.components.GrowIn(editing?.let { it to true } ?: replyTo?.let { it to false }) { (r, edit) ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = Space.xs)
                                .clip(RoundedCornerShape(16.dp)).background(controlColor)
                                .padding(start = Space.md, end = Space.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (edit) "Editing message" else "Replying to ${if (r.senderId == me.id) "yourself" else nameOf(r.senderId) ?: ""}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                )
                                val body = r.body.ifBlank { if (r.audioUrl != null) "Voice message" else if (Stickers.isSticker(r.imageUrl)) "Sticker" else "Photo" }
                                com.porch.app.ui.components.EmojiText(body, maxLines = 2, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { replyTo = null; stopEdit() }) { Icon(PorchIcons.Close, if (edit) "Cancel editing" else "Cancel reply") }
                        }
                    }
                    if (photos.isNotEmpty()) {
                        ChatPhotoTray(
                            photos, onEdited = { old, new -> photos = photos.changed(old, new) }, onRemove = { photos = photos - it }, onClear = { photos = emptyList() },
                            onAddMore = openGallery,
                            onCamera = { takePhoto() }, modifier = Modifier.weight(1f, fill = false),   // a tall keyboard takes from this, never from the message box
                        )
                    }
                    PastePhotoChip(editing == null && timerSeconds == 0 && !recording) { pastePhotos() }
                    fun micAllowed() = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    val startVoice = {
                        stickersOpen = false; galleryOpen = false; plusOpen = false
                        if (micAllowed()) startRecording()
                        else micPermission.launch(android.Manifest.permission.RECORD_AUDIO)
                    }
                    val mentions = com.porch.app.ui.components.rememberMentions(text, { if (!recorder.active) text = it }, chatId, kind == "group", mentionPeople)
                    com.porch.app.ui.components.MentionsOver(mentions, color = controlColor) { Box {
                    // While recording, the message box stays underneath, out of sight: the finger holding the microphone and the keyboard stay where they are.
                    Row(Modifier.fillMaxWidth().then(if (recording) Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {} else Modifier)
                        .padding(horizontal = Space.xs, vertical = Space.sm), verticalAlignment = Alignment.Bottom) {
                        ChatMessageBar(text, { if (!recorder.active) text = it }, controlColor,
                            ComposerActions(
                                onCamera = { takePhoto() },
                                onPhotos = { if (galleryOpen) { galleryOpen = false; composerFocus.requestFocus(); keyboard?.show() } else openGallery() },
                                onPaste = { pastePhotos() },
                                onMic = startVoice,
                                hold = HoldToTalk(
                                    start = {
                                        if (!micAllowed()) { micPermission.launch(android.Manifest.permission.RECORD_AUDIO); false }
                                        else { stickersOpen = false; galleryOpen = false; plusOpen = false; startRecording(); if (recorder.active) held = 0f; recorder.active }
                                    },
                                    move = { held = it },
                                    end = { how ->
                                        held = null
                                        when (how) {
                                            Released.Send -> if (!recorder.paused) sendVoice()   // paused: it reached the longest time, so you decide
                                            Released.Cancel -> recorder.discard()
                                            Released.KeepRecording -> {}
                                        }
                                    },
                                ),
                                onStickers = {
                                    if (stickersOpen && !backToKeyboard) {
                                        backToKeyboard = true
                                        composerFocus.requestFocus(); keyboard?.show()
                                        // the panel closes itself once the keyboard is up; this is for phones where none comes
                                        scope.launch { kotlinx.coroutines.delay(1500); if (backToKeyboard) stickersOpen = false }
                                    } else { backToKeyboard = false; plusOpen = false; galleryOpen = false; stickersOpen = true; keyboard?.hide() }
                                },
                                // A GIF or sticker from the keyboard goes at once, like Porch's own stickers; a photo waits above the box.
                                onImage = { uri -> sendOrKeep(context, scope, uri, timerSeconds == 0 && editing == null, { keepPhotos(listOf(it)) }) { u ->
                                    queue(Outgoing(-System.nanoTime(), "", listOf(u), null, replyTo?.id, java.time.Instant.now().toString()))
                                } },
                                onPlus = {
                                    if (plusOpen && !plusTurn.leaving) {
                                        if (plusTurn.overKeyboard) {
                                            plusTurn.leaving = true
                                            composerFocus.requestFocus(); keyboard?.show()
                                            scope.launch { kotlinx.coroutines.delay(1500); if (plusTurn.leaving) plusOpen = false }
                                        } else plusOpen = false
                                    } else { stickersOpen = false; galleryOpen = false; plusTurn.leaving = false; plusOpen = true; keyboard?.hide() }
                                },
                            ),
                            modifier = Modifier.weight(1f).padding(start = Space.xs), fieldModifier = Modifier.focusRequester(composerFocus),
                            chatId = chatId, people = mentionPeople, allowEveryone = kind == "group",
                            extras = editing == null && timerSeconds == 0, canRecord = text.text.isBlank() && photos.isEmpty(),
                            canSticker = photos.isEmpty(), stickersOpen = stickersOpen && !backToKeyboard, plusOpen = plusOpen && !plusTurn.leaving, mentions = mentions)
                        if (text.text.length > 1800) Text("${2000 - text.text.length}", style = MaterialTheme.typography.labelSmall,
                            color = if (text.text.length >= 2000) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp))
                        Spacer(Modifier.width(Space.xs))
                        // The mic turns into a send button as soon as there's something to send.
                        val canRecord = editing == null && text.text.isBlank() && photos.isEmpty()
                        androidx.compose.animation.AnimatedContent(
                            canRecord,
                            transitionSpec = {
                                (androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(120), 0.8f) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(70))) togetherWith
                                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(50))
                            },
                            label = "send",
                        ) { record ->
                            if (record) Row(verticalAlignment = Alignment.CenterVertically) {
                                // The quick reaction, like Messenger's like button: one tap sends it big.
                                val quick = info?.quickEmoji ?: ChatStyle.QUICK_DEFAULT
                                QuickReactionButton(quick) {
                                    queue(Outgoing(-System.nanoTime(), quick, emptyList(), null, replyTo?.id, java.time.Instant.now().toString()))
                                }
                            }
                            else FilledIconButton(onClick = { send() }, modifier = Modifier.size(48.dp),
                                enabled = !sending && (text.text.isNotBlank() || photos.isNotEmpty()), colors = sendColors) {
                                Icon(if (editing != null) PorchIcons.Check else PorchIcons.Send, if (editing != null) "Save" else "Send", Modifier.size(20.dp))
                            }
                        }
                    }
                    if (recording) RecordingBar(recorder, held, controlColor, sendColors, onSend = { sendVoice() },
                        modifier = Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures {} })
                    } }
                    PlusPanel(plusOpen && !recording && editing == null && timerSeconds == 0, controlColor, plusChoices(text.text.isBlank() && photos.isEmpty(), withPeople = !isBot && members.size > 1,
                        onCamera = { plusOpen = false; takePhoto() }, onGallery = { plusOpen = false; openGallery() }, onVoice = { startVoice() },
                        onPoll = { plusOpen = false; pollOpen = true }, onGame = { plusOpen = false; gamesOpen = true }, onCoins = { plusOpen = false; coinsOpen = true },
                    ), onClose = { plusOpen = false }, onPaste = { plusOpen = false; pastePhotos() }, turn = plusTurn)
                    GalleryPanel(galleryOpen && !recording && editing == null && timerSeconds == 0, photos.map(PhotoEdits::from), { u -> if (photos.any { PhotoEdits.from(it) == u }) photos = photos.filter { PhotoEdits.from(it) != u } else addPhotos(listOf(u)) }, { pickMedia.take(listOf(it)) }, pickMedia.phone, { galleryOpen = false })
                    StickerPanel(me.id, stickersOpen && !recording, onClose = { stickersOpen = false }, onSend = { sendSticker(it) },
                        onEmoji = { e -> text = text.insert(e, 2000) }, onDelete = { text = text.deleteOne() },
                        stickers = editing == null && timerSeconds == 0 && photos.isEmpty())
                    }
                    }
                }
            }
        }
        if (gamesOpen) com.porch.app.ui.apps.ChatGameSheet(kind == "group", members.map { it.profileId }.filter { it != me.id },
            other?.profile?.displayName ?: "They", onDismiss = { gamesOpen = false })
        if (pollOpen) ChatPollSheet(kind == "group", onDismiss = { pollOpen = false }) { question, options, multi, key ->
            attempt { Repo.sendChatPoll(chatId, me.id, question, options, multi, key) }
                .onSuccess { merge(listOf(it)); stick = true; listState.requestScrollToItem(0) }
                .onFailure { AppState.toast(Errors.message(it)) }.isSuccess
        }
        pollVotes?.let { id -> messages.firstOrNull { it.id == id }?.let { m -> m.poll?.let { poll ->
            PollVotesSheet(com.porch.app.data.ChatPoll.question(m.body), poll, { byId[it]?.profile }, { nameOf(it) },
                canEnd = !poll.ended && !com.porch.app.data.ViewAs.on && (m.senderId == me.id || amAdmin),
                onEnd = { scope.launch { attempt { Repo.endChatPoll(id) }.onSuccess { saved -> setPoll(id) { saved } }.onFailure { AppState.toast(Errors.message(it)) } } },
                onOpen = { u -> pollVotes = null; onOpenProfile(u) }, onDismiss = { pollVotes = null })
        } } }
        if (coinsOpen) com.porch.app.ui.apps.ChatCoins(chatId, kind == "group", members.mapNotNull { it.profile }.filter { it.id != me.id && !it.isBot }
            .map { PickedPerson(it.id, it.displayName, it.avatarUrl, it.username, it.verified) },
            // the card is on its way by live update; ask too, in case that is slow
            onSent = { stick = true; refreshNews() }, onDismiss = { coinsOpen = false })
        if (searchOpen) ChatSearchSheet(
            chatId, clearedId, nameOf = { id -> nameOf(id) },
            onDismiss = { searchOpen = false },
            onPick = { id -> searchOpen = false; jumpTo(id) },
        )
        holdFor?.let { (m, top) ->
            MessageHold(
                m, mine = m.senderId == me.id, myEmoji = reacts[m.id]?.firstOrNull { it.profileId == me.id }?.emoji, messageTop = top,
                onDismiss = { holdFor = null },
                onReact = { key -> react(m, key) },
                onAllEmojis = { allEmojisFor = m },
                onReply = { quote(m) },
                onCopy = { clipboard.setText(AnnotatedString(m.body)); AppState.toast("Copied") },
                onForward = { forwarding = listOf(m) },
                onDelete = { deleting = m },
                onMore = { menuFor = m },
                onRemove = if (ownerMayRemove(m, me)) ({ removing = m }) else null,
                onEdit = if (mayEdit(m, me.id)) ({ startEdit(m) }) else null,
            )
        }
        menuFor?.let { m ->
            MessageSheet(
                m, actionsOnly = true, mine = m.senderId == me.id,
                myEmoji = reacts[m.id]?.firstOrNull { it.profileId == me.id }?.emoji,
                pinned = pinned.any { it.id == m.id },
                onPin = if (canPin && !changingPin && m.canBePinned()) ({ togglePin(m) }) else null,
                onDismiss = { menuFor = null },
                inlineAboveKeyboard = reactionPanelInline,
                onReact = { key -> react(m, key) },
                onMore = { allEmojisFor = m },
                onReply = { quote(m) },
                onCopy = { clipboard.setText(AnnotatedString(m.body)); AppState.toast("Copied") },
                onEdit = { startEdit(m) },
                onDelete = { deleting = m },
                onReport = { reporting = m },
                onForward = { forwarding = listOf(m) },
                onRemove = if (ownerMayRemove(m, me)) ({ removing = m }) else null,
                onSelect = if (com.porch.app.data.ViewAs.on) null else ({ stickersOpen = false; galleryOpen = false; plusOpen = false; keyboard?.hide(); pick.start(m.id) }),
                onInfo = if (!com.porch.app.data.ViewAs.on && hasInfo(m, me.id, kind == "group")) ({ infoFor = m.id }) else null,
            )
        }
        if (forwarding.isNotEmpty()) com.porch.app.ui.components.SendPostSheet(post = null, forward = forwarding, onDismiss = { forwarding = emptyList(); pick.stop() })
        allEmojisFor?.let { m ->
            val had = reacts[m.id]?.firstOrNull { it.profileId == me.id }?.emoji
            com.porch.app.ui.components.EmojiPickerSheet(
                selected = had?.let { com.porch.app.data.reactionEmoji(it) },
                onPick = { e -> react(m, com.porch.app.data.reactionKind(e)) },
                onDismiss = {
                    allEmojisFor = null
                    if (reactionPanelInline && imeOpen) composerFocus.requestFocus()
                },
                inlineAboveKeyboard = reactionPanelInline,
                onCustomize = onOpenSettings?.let { open -> { open("reactions") } },
            )
        }
        }
    }
    if (infoOpen && info != null) {
        val canChangeTimer = info?.disappearingSeconds != null && members.isNotEmpty() &&
            members.all { it.requestState == "open" } && (kind != "group" || amAdmin)
        ChatInfoScreen(
            chatId = chatId, clearedId = clearedId, meId = me.id, title = title,
            subtitle = if (myself) "Only you are in this chat" else if (kind == "group") "${members.size} members" else username?.let { "@$it" },
            avatarUrl = avatarUrl, isGroup = kind == "group", members = members,
            other = if (kind == "group") null else other, pinnedCount = pinned.size,
            muted = isMuted(mine?.mutedUntil), mutedTill = mine?.mutedUntil?.let { mutedTill(it) }, ignored = chatIgnored,
            timerLabel = chatTimerLabels[info?.disappearingSeconds ?: 0] ?: "On",
            actions = ChatInfoActions(
                onProfile = if (kind != "group") username?.let { u -> { onOpenProfile(u) } } else null,
                onSearch = { infoOpen = false; searchOpen = true },
                onCustomize = { customize = true },
                onNicknames = { nicknames = true },
                onMute = { muteDialog = true },
                onUnmute = { scope.launch { attempt { Repo.unmuteChat(chatId, me.id) }.onSuccess { members = Repo.chatMembers(chatId) } } },
                onMembers = if (kind == "group") ({ showMembers = true }) else null,
                onOpenMember = { personOpen = it },
                onPinned = { pinsOpen = true },
                onJump = { id -> infoOpen = false; jumpTo(id) },
                onIgnore = if (members.isNotEmpty() && members.all { it.requestState == "open" }) ({
                    val ignored = chatIgnored == true
                    scope.launch {
                        attempt { Repo.setChatIgnored(chatId, !ignored) }.onSuccess {
                            chatIgnored = !ignored
                            AppState.bumpChats()
                            AppState.refreshChatUnread()
                            if (!ignored) onBack()
                        }.onFailure { AppState.toast(Errors.message(it)) }
                    }
                    Unit
                }) else null,
                onTimer = if (canChangeTimer) ({ showTimer = true }) else null,
                onRename = if (kind == "group" && amAdmin) ({ renaming = true }) else null,
                onGroupPhoto = if (kind == "group" && amAdmin) ({ pickGroupPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) else null,
                onRemoveGroupPhoto = if (kind == "group" && amAdmin && info?.avatarUrl != null) ({ setGroupPhoto(null) }) else null,
                onOpenApp = onOpenApp,
                onDelete = { deleteChat = true },
                onLeave = if (kind == "group") ({ leaving = true }) else null,
            ),
            onClose = { infoOpen = false },
        )
    }
    if (pinsOpen) PinnedMessagesScreen(pinned, me.id, nameOf = { id -> id?.let { if (it == me.id) me.active.displayName else nameOf(it) } },
        pictureOf = { id -> if (id == me.id) me.active.avatarUrl else byId[id]?.profile?.avatarUrl },
        onOpen = { m -> pinsOpen = false; infoOpen = false; showingPin = m.id; jumpTo(m.id) },
        onUnpin = if (canPin && !com.porch.app.data.ViewAs.on) ({ m -> togglePin(m) }) else null, busy = changingPin, onClose = { pinsOpen = false })
    suspend fun usePower(m: ChatMember, power: GroupPower) {
        if (power == GroupPower.Remove) {
            withEvent("${me.active.displayName} removed ${m.profile?.displayName ?: "Someone"}") { Repo.removeGroupMember(chatId, m.profileId) }
            members = members.filter { it.profileId != m.profileId }
            return
        }
        if (power == GroupPower.MakeCreator) Repo.makeGroupCreator(chatId, m.profileId) else Repo.setGroupAdmin(chatId, m.profileId, power == GroupPower.MakeAdmin)
        refreshNews(); members = Repo.chatMembers(chatId)
    }
    personOpen?.let { byId[it] }?.let { m -> PersonCard(m, me.id, members, scope, { personOpen = null }, { u -> showMembers = false; infoOpen = false; onOpenProfile(u) }, onOpenChat,
        onMention = if (editing == null && !infoOpen && !showMembers) ({ u -> text = text.insert((if (text.text.isEmpty() || text.text.last().isWhitespace()) "" else " ") + "@$u ", 2000); composerFocus.requestFocus(); keyboard?.show() }) else null,
        onPower = { power -> usePower(m, power) }) }
    if (showMembers) {
        var adding by remember { mutableStateOf(false) }
        var relations by com.porch.app.ui.components.rememberLast<Map<String, String>?>("friend-relations", null)
        var busy by remember { mutableStateOf(emptySet<String>()) }
        LaunchedEffect(Unit) { attempt { Repo.friendLists() }.onSuccess { rows -> relations = rows.associate { it.id to it.relation } } }
        var invited by remember { mutableStateOf<List<com.porch.app.data.Invited>>(emptyList()) }
        suspend fun afterAdding() {
            attempt { Repo.groupInvited(chatId) }.onSuccess { invited = it }
            attempt { Repo.chatMembers(chatId) }.onSuccess { members = it }
            refreshNews()
        }
        LaunchedEffect(members.size) { attempt { Repo.groupInvited(chatId) }.onSuccess { invited = it } }
        fun act(m: ChatMember, block: suspend () -> Unit) {
            busy = busy + m.profileId
            scope.launch {
                attempt { block() }.onFailure { AppState.toast(Errors.message(it)) }
                busy = busy - m.profileId
            }
        }
        GroupMembersScreen(
            members, me.id, amAdmin, relations, busy,
            onClose = { showMembers = false },
            onAdd = { adding = true }, invites = GroupInvites(invited, info?.addApproval == true,
                onApproval = { on -> info = info?.copy(addApproval = on); scope.launch { attempt { Repo.setGroupApproval(chatId, on) }.onSuccess { refreshNews() }.onFailure { info = info?.copy(addApproval = !on); AppState.toast(Errors.message(it)) } } },
                onAnswer = { p, yes ->
                    invited = invited.filter { it.id != p.id }
                    scope.launch {
                        attempt { if (p.asked) Repo.answerGroupAdd(chatId, p.id, yes) else Repo.takeBackInvite(chatId, p.id) }.onFailure { AppState.toast(Errors.message(it)) }
                        afterAdding()
                    }
                }, link = GroupLink(chatId, info?.name ?: "the group")),
            onOpen = { m -> personOpen = m.profileId },
            onFriend = { m ->
                act(m) {
                    if (relations?.get(m.profileId) == "incoming") Repo.respondFriendRequest(m.profileId, true) else Repo.sendFriendRequest(m.profileId)
                    relations = Repo.friendLists().associate { it.id to it.relation }
                }
            },
        )
        if (adding) PeoplePicker(
            title = "Add to group", multi = true, exclude = members.map { it.profileId }.toSet() + invited.map { it.id },
            onDismiss = { adding = false },
        ) { picked ->
            adding = false
            scope.launch {
                val before = invited.map { it.id }.toSet()
                picked.forEach { p -> attempt { Repo.addGroupMember(chatId, p.id) }.onFailure { AppState.toast(Errors.message(it)) } }
                afterAdding()
                addedWords(invited.filter { it.id !in before && picked.any { p -> p.id == it.id } })?.let { AppState.toast(it) }
            }
        }
    }
    }

    val scopeInfo = info
    if (showTimer) PorchSheet("Disappearing messages",
        "New messages go away by themselves for everyone in this chat. While it is on, only words can be sent, no photos or voice messages.",
        onDismiss = { if (!settingTimer) showTimer = false }) { close ->
        PickList(chatTimerLabels.map { (seconds, label) -> Pick("$seconds", label) }, timerSeconds.toString()) { picked ->
            val seconds = picked.toInt()
            if (settingTimer) return@PickList
            if (seconds == timerSeconds) { close {}; return@PickList }
            settingTimer = true
            scope.launch {
                attempt { Repo.setChatDisappearing(chatId, seconds) }.onSuccess {
                    info = info?.copy(disappearingSeconds = seconds)
                    AppState.bumpChats()
                    close {}
                }.onFailure { AppState.toast(Errors.message(it)) }
                settingTimer = false
            }
        }
    }
    if (customize && scopeInfo != null) CustomizeChatSheet(
        theme = scopeInfo.theme, quick = scopeInfo.quickEmoji,
        onTheme = { key ->
            val before = info
            info = info?.copy(theme = key)   // show it at once; put it back if saving fails
            scope.launch { attempt { Repo.setChatTheme(chatId, key) }.onFailure { info = before; AppState.toast(Errors.message(it)) } }
        },
        onQuick = { customize = false; pickQuick = true },
        onNicknames = { customize = false; nicknames = true },
        onDismiss = { customize = false },
    )
    if (pickQuick) com.porch.app.ui.components.EmojiPickerSheet(
        selected = info?.quickEmoji ?: ChatStyle.QUICK_DEFAULT,
        onPick = { e ->
            val before = info
            info = info?.copy(quickEmoji = e.takeIf { it != ChatStyle.QUICK_DEFAULT })
            scope.launch { attempt { Repo.setChatEmoji(chatId, e) }.onFailure { info = before; AppState.toast(Errors.message(it)) } }
        },
        onDismiss = { pickQuick = false },
    )
    if (nicknames) NicknamesDialog(chatId, members, onChanged = { scope.launch { attempt { Repo.chatMembers(chatId) }.onSuccess { members = it } } },
        onDismiss = { nicknames = false })
    if (muteDialog) PorchSheet("Mute notifications", "Messages still arrive. Your phone just stays quiet about this chat.", onDismiss = { muteDialog = false }) { close ->
        MuteChoices { hours ->
            close {}
            scope.launch {
                attempt { Repo.muteChat(chatId, me.id, hours) }.onSuccess { AppState.toast(mutedToast(hours)); members = Repo.chatMembers(chatId) }
                    .onFailure { AppState.toast(Errors.message(it)) }
            }
        }
    }
    if (deleteChat) ConfirmDialog("Delete conversation?", if (myself) "Everything in it is cleared." else "It's cleared for you only. The others still have it.", "Delete", danger = true,
        onConfirm = {
            scope.launch {
                attempt { Repo.clearChat(chatId) }.onSuccess { ChatCache.loaded.remove(chatId); onBack() }
                    .onFailure { AppState.toast(Errors.message(it)) }
            }
        },
        onDismiss = { deleteChat = false })

    reactorsFor?.let { id ->
        val list = reacts[id].orEmpty()
        PorchSheet("Reactions", onDismiss = { reactorsFor = null }) { close ->
            Column(Modifier.padding(horizontal = Space.sm)) {
                list.forEach { r ->
                    val who = byId[r.profileId]?.profile   // (also someone who left)
                    ItemRow(if (r.profileId == me.id) "You" else (nameOf(r.profileId) ?: "Someone"), who?.let { "@${it.username}" },
                        leading = { Avatar(who?.avatarUrl, who?.displayName ?: "?", 44.dp) },
                        trailing = {
                            com.porch.app.ui.components.Emoji(reactionEmoji(r.emoji), 26.dp)
                            if (com.porch.app.data.ViewAs.on || (me.staffRole == "owner" && r.profileId != me.id))
                                IconButton(onClick = { close { unreacting = r } }) { Icon(PorchIcons.Close, "Remove reaction", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        },
                        onClick = who?.let { w -> { close { onOpenProfile(w.username) } } })
                }
            }
        }
    }
    removing?.let { m ->
        val from = if (m.senderId == me.id) me.active.displayName else nameOf(m.senderId) ?: "The sender"
        ConfirmDialog("Remove this message?", "It goes away for everyone here. $from is told that Porch removed it, and it's logged.", "Remove", danger = true,
            onConfirm = { scope.launch {
                attempt { Repo.ownerRemoveInChat(m.id) }.onSuccess {
                    merge(listOf(m.copy(deletedAt = java.time.Instant.now().toString()))); AppState.bumpChats(); AppState.toast("Message removed")
                }.onFailure { AppState.toast(Errors.message(it)) }
            } },
            onDismiss = { removing = null })
    }
    unreacting?.let { r ->
        ConfirmDialog("Remove this reaction?", "${nameOf(r.profileId) ?: "They"} will be told that Porch removed it, and it's logged.", "Remove", danger = true,
            onConfirm = { scope.launch {
                attempt { Repo.ownerRemoveInChat(r.messageId, r.profileId) }.onSuccess {
                    savedReacts[r.messageId]?.let { l -> savedReacts = savedReacts + (r.messageId to l.filterNot { it.profileId == r.profileId }) }; AppState.toast("Reaction removed")
                }.onFailure { AppState.toast(Errors.message(it)) }
            } },
            onDismiss = { unreacting = null })
    }
    infoFor?.let { id -> messages.firstOrNull { it.id == id } }?.let { m -> MessageInfoSheet(m, members, me.id, { nameOf(it) }, onOpenProfile) { infoFor = null } }
    if (unsending.isNotEmpty()) UnsendPicked(unsending, onDismiss = { unsending = emptyList() }) { l -> pick.stop(); merge(l) }
    deleting?.let { m ->
        ConfirmDialog("Unsend message?", "This will remove the message from the conversation for everyone.", "Unsend", danger = true,
            onConfirm = { scope.launch { attempt { Repo.deleteMessage(m.id); m.video?.let { com.porch.app.data.FileHost.videosEnded(listOf(it.name)) } }.onSuccess { merge(listOf(m.copy(deletedAt = java.time.Instant.now().toString()))) }.onFailure { AppState.toast(Errors.message(it)) } } },
            onDismiss = { deleting = null })
    }
    reporting?.let { m ->
        ReportDialog(onDismiss = { reporting = null }) { cat, reason -> attempt { Repo.report(me.id, messageId = m.id, category = cat, reason = reason) } }
    }
    if (leaving) {
        ConfirmDialog("Leave this group?", leaveWords(me.id, members), "Leave", danger = true,
            onConfirm = { scope.launch { attempt { Repo.leaveChat(chatId) }.onSuccess { AppState.bumpChats(); onBack() }.onFailure { AppState.toast(Errors.message(it)) } } },
            onDismiss = { leaving = false })
    }
    if (renaming) {
        var name by remember { mutableStateOf(info?.name ?: "") }
        PorchDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename group") },
            text = { OutlinedTextField(name, { name = it.take(60) }, singleLine = true, label = { Text("Group name") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                DialogConfirm(enabled = name.isNotBlank(), onClick = {
                    renaming = false
                    scope.launch { attempt { Repo.renameGroupChat(chatId, name.trim()); refreshNews() }.onSuccess { info = info?.copy(name = name.trim()) }.onFailure { AppState.toast(Errors.message(it)) } }
                }) { Text("Save") }
            },
            dismissButton = { DialogCancel(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
}


/** Grey outline of a chat row while the list loads. */
@Composable
internal fun ChatRowSkeleton() {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(CircleShape).shimmer())
        Spacer(Modifier.width(Space.md))
        Column {
            Box(Modifier.size(140.dp, 13.dp).clip(RoundedCornerShape(6.dp)).shimmer())
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(200.dp, 11.dp).clip(RoundedCornerShape(6.dp)).shimmer())
        }
    }
}

/** Soft grey message shapes shown for a moment while a chat opens for the first time. */
/** Who this chat is with, at its very start: big picture, name, how you know each other, and a hello to send with one tap. */
@Composable
internal fun ChatIntro(me: String, name: String, avatar: String?, username: String?, verified: String?, isBot: Boolean, onProfile: (() -> Unit)?, onHello: (() -> Unit)?, myself: Boolean = false) {
    val seen = remember(me, username) { username?.let { com.porch.app.ui.profile.ProfileMemory.get(me, it) } }
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val lines = buildList {
        if (myself) add("Keep notes, links and photos here. Only you are in this chat.")
        else if (seen?.friend == "friends") add("You're friends on Porch") else if (seen?.followsMe == true) add("Follows you")
        val m = seen?.mutuals.orEmpty()
        if (m.isNotEmpty()) add("You both know ${m[0].displayName}" + when (m.size) { 1 -> ""; 2 -> " and ${m[1].displayName}"; else -> " and ${m.size - 1} others" })
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(avatar, name, 96.dp, if (onProfile != null) Modifier.clip(CircleShape).clickable(onClickLabel = "View profile", onClick = onProfile) else Modifier, id = seen?.profile?.id)
        Row(Modifier.padding(top = Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = com.porch.app.ui.components.nameStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), com.porch.app.ui.components.wornBy(seen?.profile?.id)), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(4.dp))
            com.porch.app.ui.components.NameBadges(verified, isBot, of = seen?.profile?.id)
        }
        if (username != null && !myself) Text("@$username", style = MaterialTheme.typography.bodyMedium, color = grey)
        lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = grey, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
        Row(Modifier.padding(top = Space.lg).height(38.dp), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {   // the place stays while it loads, so nothing moves
            if (onProfile != null) com.porch.app.ui.components.ProfileButton("View profile", onProfile)
            if (onHello != null) com.porch.app.ui.components.ProfileButton("Say hi 👋", onHello, primary = true)
        }
    }
}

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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatOptionsMenu(
    chatId: String, meId: String, unread: Boolean, mutedUntil: String?, onChanged: () -> Unit, onDeleted: () -> Unit = onChanged,
    sheetTitle: String? = null, sheetAvatar: String? = null, ignored: Boolean? = null,
    canHead: Boolean = false, blockId: String? = null,
    trigger: @Composable (open: () -> Unit) -> Unit = { open ->
        IconButton(onClick = open) { Icon(PorchIcons.MoreRow, "Chat options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    },
) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var muteOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    val context = LocalContext.current
    fun run(block: suspend () -> Unit) {
        open = false; muteOpen = false
        scope.launch {
            attempt { block() }.onSuccess { onChanged() }.onFailure { AppState.toast(Errors.message(it)) }
        }
    }
    Box {
        trigger { open = true }
        val actions: @Composable () -> Unit = {
            val pins by AppState.pinnedChats.collectAsState()
            val pinned = chatId in pins
            ChatMenuRow(if (pinned) PorchIcons.Unpin else PorchIcons.Pin, if (pinned) "Unpin" else "Pin to top") {
                open = false
                val before = AppState.pinnedChats.value
                AppState.pinnedChats.value = if (pinned) before - chatId else before + (chatId to java.time.Instant.now().toString())
                scope.launch {
                    attempt { Repo.pinChat(meId, chatId, !pinned) }.onFailure {
                        AppState.pinnedChats.value = before
                        AppState.toast(if ("too_many_pins" in (it.message ?: "")) "You can pin up to 5 chats." else Errors.message(it))
                    }
                }
            }
            if (isMuted(mutedUntil)) ChatMenuRow(PorchIcons.Bell, "Unmute", note = mutedUntil?.let { "Muted ${mutedTill(it)}" }) {
                run { Repo.unmuteChat(chatId, meId); AppState.toast("Notifications are on") }
            }
            else ChatMenuRow(PorchIcons.BellOff, "Mute", more = true) { muteOpen = true }
            if (canHead) ChatMenuRow(PorchIcons.ChatHeads, "Open chat head") { open = false; com.porch.app.notify.ChatHeads.open(context, chatId) }
            if (unread) ChatMenuRow(PorchIcons.MarkRead, "Mark as read") { run { Repo.setChatUnread(chatId, meId, false) } }
            else ChatMenuRow(PorchIcons.MarkUnread, "Mark as unread") { ChatCache.unreadNow(chatId); run { Repo.setChatUnread(chatId, meId, true) } }
            if (ignored != null) ChatMenuRow(if (ignored) PorchIcons.Inbox else PorchIcons.Hide, if (ignored) "Move to inbox" else "Ignore chat") {
                run { Repo.setChatIgnored(chatId, !ignored) }
            }
            if (blockId != null) ChatMenuRow(PorchIcons.Block, "Block") { open = false; confirmBlock = true }
            ChatMenuRow(PorchIcons.Trash, "Delete conversation", danger = true) { open = false; confirmDelete = true }
        }
        if (sheetTitle != null) {
            if (open) ModalBottomSheet(onDismissRequest = { open = false; muteOpen = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                androidx.activity.compose.BackHandler(enabled = muteOpen) { muteOpen = false }
                // "Mute" slides to its own page of the sheet; the arrow goes back to the menu
                androidx.compose.animation.AnimatedContent(muteOpen, transitionSpec = {
                    val side = if (targetState) 1 else -1
                    (androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(220)) { side * it / 4 } + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180))) togetherWith
                        (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(220)) { -side * it / 4 } + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(100)))
                }, label = "mute") { muting ->
                if (muting) MutePage(sheetTitle, onBack = { muteOpen = false }) { hours -> run { Repo.muteChat(chatId, meId, hours); AppState.toast(mutedToast(hours)) } }
                else Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(sheetAvatar, sheetTitle, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(sheetTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    actions()
                    Spacer(Modifier.height(12.dp))
                }
                }
            }
        } else DropdownMenu(expanded = open, onDismissRequest = { open = false; muteOpen = false }) { actions() }
    }
    if (confirmBlock && blockId != null) ConfirmDialog(
        "Block ${sheetTitle ?: "this person"}?", "They won't be able to message you, see your posts or find your profile. They aren't told.", "Block", danger = true,
        onConfirm = { confirmBlock = false; run { Repo.setBlocked(meId, blockId, true); AppState.toast("Blocked") } },
        onDismiss = { confirmBlock = false })
    if (confirmDelete) {
        ConfirmDialog("Delete conversation?", "It's cleared for you. Anyone else in it still has it.", "Delete", danger = true,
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

private val muteTimes = listOf("For 1 hour" to 1, "For 8 hours" to 8, "For 1 week" to 168, "Until I turn it back on" to null)

/** The chat menu's second page: how long to mute this chat. */
@Composable
internal fun MutePage(name: String, onBack: () -> Unit, now: java.time.LocalDateTime = java.time.LocalDateTime.now(), onPick: (Int?) -> Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back to the menu") }
            Text("Mute $name", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp))
        }
        Text("Messages still arrive. Your phone just stays quiet about this chat.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp))
        MuteChoices(now, onPick)
    }
}

/** How long to stay quiet, with the time it ends. */
@Composable
internal fun ColumnScope.MuteChoices(now: java.time.LocalDateTime = java.time.LocalDateTime.now(), onPick: (Int?) -> Unit) {
    Column(Modifier.padding(horizontal = Space.sm)) {
        muteTimes.forEach { (label, hours) ->
            ItemRow(label, hours?.let { muteEnds(now, it) }, if (hours == null) PorchIcons.BellOff else PorchIcons.Clock, arrow = false, onClick = { onPick(hours) })
        }
    }
}

/** "Until 9:18 PM", "Until tomorrow, 4:18 AM", "Until Wednesday, 30 December". */
internal fun muteEnds(now: java.time.LocalDateTime, hours: Int): String = untilWords(now, now.plusHours(hours.toLong()))

/** When a muted chat makes sound again: "until 9:18 PM", or "until you turn it back on". */
internal fun mutedTill(until: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
    if (until == "infinity") "until you turn it back on"
    else runCatching { untilWords(now, java.time.OffsetDateTime.parse(until).atZoneSameInstant(zone).toLocalDateTime()).replaceFirstChar { it.lowercase() } }.getOrDefault("")

private fun mutedToast(hours: Int?) = "Muted " + if (hours == null) mutedTill("infinity") else muteEnds(java.time.LocalDateTime.now(), hours).replaceFirstChar { it.lowercase() }

private fun untilWords(now: java.time.LocalDateTime, end: java.time.LocalDateTime): String {
    val time = end.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
    return "Until " + when (java.time.temporal.ChronoUnit.DAYS.between(now.toLocalDate(), end.toLocalDate())) {
        0L -> time
        1L -> "tomorrow, $time"
        else -> end.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", java.util.Locale.ENGLISH))
    }
}

/** One roomy line of a chat's menu: the icon first, then what it does, with a small [note] under it. [more]: it opens another page. */
@Composable
private fun ChatMenuRow(icon: ImageVector, label: String, danger: Boolean = false, note: String? = null, more: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 54.dp).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = color)
        Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = color, style = MaterialTheme.typography.bodyLarge)
            if (!note.isNullOrBlank()) Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (more) Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

/** A message in the phone's outbox, drawn like any other (faded, with its state underneath). */
internal fun Pending.asMessage(): Message {
    val urls = if (sticker != null) listOf(Stickers.picture(sticker)) else photoPaths.map { Uri.fromFile(java.io.File(it)).toString() }
    return Message(
        id = id, chatId = chatId, senderId = profileId,
        body = if (video != null) body.ifBlank { com.porch.app.data.Videos.WORDS } else body, audioUrl = voicePath,
        video = video?.let { com.porch.app.data.VideoRef("", it.seconds, it.w, it.h) }, audioMs = voiceMs.toInt().takeIf { voicePath != null }, audioWave = voiceWave,
        imageUrl = urls.firstOrNull(), additionalImageUrls = urls.drop(1), replyTo = replyTo, createdAt = createdAt,
        sending = !failed && !waiting, failed = failed, waiting = waiting && !failed,
    )
}

private data class Outgoing(
    val id: Long,
    val body: String,
    val photos: List<Uri>,
    val voice: VoiceClip?,
    val replyTo: Long?,
    val createdAt: String,
    val sticker: String? = null,
)

/** Sends the chat's quick reaction with one tap; it bounces like Messenger's like button. */
@Composable
private fun ChatChromeIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Icon(icon, label, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun QuickReactionButton(emoji: String, onSend: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.75f else 1f,
        androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 700f), label = "quick")
    IconButton(
        onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onSend() },
        modifier = Modifier.size(48.dp).semantics { contentDescription = "Send $emoji" },
        interactionSource = interaction,
    ) {
        com.porch.app.ui.components.Emoji(emoji, 27.dp, Modifier.graphicsLayer { scaleX = scale; scaleY = scale })
    }
}

internal fun Message.canBePinned() = id > 0 && kind != "system" && deletedAt == null && expiresAt == null

/** "Search in this chat": type two letters or more, tap a result to jump to it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatSearchSheet(chatId: String, clearedId: Long, nameOf: (String) -> String?, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    var q by remember { mutableStateOf("") }
    val term = q.trim()
    var retry by remember { mutableStateOf(0) }
    var results by remember(chatId, clearedId, term) { mutableStateOf<List<Message>?>(null) }
    var failure by remember(chatId, clearedId, term) { mutableStateOf<String?>(null) }
    LaunchedEffect(chatId, clearedId, term, retry) {
        if (term.length < 2) return@LaunchedEffect
        delay(300)
        attempt { Repo.searchChat(chatId, term, clearedId) }
            .onSuccess { list -> results = list.filter {
                !it.isExpired() && com.porch.app.ui.components.sharedPostId(it.body) == null
            } }
            .onFailure { failure = Errors.message(it) }
    }
    // Search owns a separate list from the conversation. Remove timed messages here too.
    LaunchedEffect(results) {
        val rows = results ?: return@LaunchedEffect
        val deadline = rows.mapNotNull { it.expiresAtMillis }.minOrNull() ?: return@LaunchedEffect
        delay((deadline - System.currentTimeMillis()).coerceAtLeast(0L))
        results = rows.filterNot { it.isExpired() }
    }
    com.porch.app.ui.components.ModalBottomSheet(onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Space.lg, vertical = Space.sm)) {
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
            androidx.compose.material3.OutlinedTextField(q, { q = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("Search in this chat") }, singleLine = true,
                leadingIcon = { Icon(PorchIcons.Search, null) }, shape = RoundedCornerShape(14.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 80.dp, max = 420.dp)) {
                val list = results
                when {
                    failure != null -> ErrorState(failure!!) { failure = null; retry++ }
                    list == null -> if (term.length >= 2) SmallLoading()
                    list.isEmpty() -> Text("No messages with these words.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Space.lg))
                    else -> LazyColumn {
                        items(list, key = { it.id }) { m ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { if (!m.isExpired()) onPick(m.id) }.padding(vertical = 10.dp, horizontal = 4.dp)) {
                                Text((m.senderId?.let(nameOf) ?: "Someone") + " · " + com.porch.app.ui.components.timeAgo(m.createdAt),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(com.porch.app.ui.people.marked(com.porch.app.ui.people.searchSnippet(m.body, term), term), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Whether "New chat" stands there in words. Before the list is laid out nobody knows; then it is as it was last, or the words folded away at every visit. */
private var hadRoom = false
private fun roomFor(list: androidx.compose.foundation.lazy.LazyListState): Boolean {
    if (list.layoutInfo.totalItemsCount > 0) hadRoom = !list.canScrollForward && !list.canScrollBackward
    return hadRoom
}
