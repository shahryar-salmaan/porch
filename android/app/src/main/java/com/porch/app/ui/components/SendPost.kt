package com.porch.app.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.porch.app.BuildConfig
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.FeedPost
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Sending a post to a friend: the chat gets a message holding the post's link,
// and chats show that link as a small preview. Whether the person may see the
// post is still decided by the database when the preview loads.

/** The website link of a post (the same link the website's Send button sends). */
fun postLink(id: Long): String = "${BuildConfig.SITE_URL.trimEnd('/')}/#/p/$id"

private val POST_LINK = Regex("""^https?://\S+/#/p/(\d+)$""")

/** The post id when a whole message is just a link to a Porch post, else null. */
fun sharedPostId(body: String?): Long? = body?.trim()?.let { POST_LINK.matchEntire(it) }?.groupValues?.get(1)?.toLongOrNull()

/** The username when a whole message is just a link to a Porch profile, else null. */
fun sharedProfileName(body: String?): String? = body?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) && it.none(Char::isWhitespace) }
    ?.let { com.porch.app.ui.porchWebLink(it, BuildConfig.SITE_URL) }?.takeIf { it.type == "u" }?.id

/** People from profile links in chats: asked once while the app is open, not each time a message scrolls by. */
private val linkedPeople = java.util.concurrent.ConcurrentHashMap<String, com.porch.app.data.Profile>()

/** A link to someone's profile, shown in a chat as the person. */
@Composable
fun SharedProfileCard(name: String, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    var person by remember(name) { mutableStateOf(linkedPeople[name]) }
    var gone by remember(name) { mutableStateOf(false) }
    LaunchedEffect(name) {
        if (person == null) attempt { Repo.profileByUsername(name) }.onSuccess { p -> gone = p == null; if (p != null) { linkedPeople[name] = p; person = p } }
    }
    SharedProfileBody(name, person, gone, onOpen, modifier)
}

@Composable
internal fun SharedProfileBody(name: String, p: com.porch.app.data.Profile?, gone: Boolean, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = modifier.width(252.dp)) {
        if (gone) Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Lock, null, Modifier.size(16.dp), tint = soft)
            Spacer(Modifier.width(6.dp))
            Text("This profile isn't available", style = MaterialTheme.typography.bodyMedium, color = soft)
        } else Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p?.avatarUrl, p?.displayName ?: name, 48.dp, id = p?.id)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                NameLine(p?.displayName ?: name, p?.verified, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                Text("@$name", style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (p?.isPage == true) "View page" else "View profile", Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Android's share sheet with the post's link, for apps outside Porch. */
fun sharePostOutside(context: Context, id: Long) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, postLink(id))
    context.startActivity(Intent.createChooser(send, "Share post").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** The page to cut a video, known only once the sheet is drawn. */
private class CutFirst { var pick: MediaPick? = null }
@Composable private fun rememberUpdatedSend() = remember { CutFirst() }

private data class SendTarget(val key: String, val chatId: String?, val profileId: String?, val name: String, val sub: String, val avatar: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
/**
 * Sends a post, or forwards messages (post = null), oldest first: their words, photos or a voice message, copied into the other chat.
 * [shared]: what another app gave Porch (ShareInto.kt); it can also become a post, a story or a note.
 */
internal fun SendPostSheet(post: FeedPost?, onDismiss: () -> Unit, forward: List<com.porch.app.data.Message> = emptyList(), shared: Shared? = null, onPost: () -> Unit = {}, onStory: () -> Unit = {}) {
    val me = AppState.me ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var targets by rememberLast<List<SendTarget>?>("send-targets", null)
    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val sent = remember { mutableStateMapOf<String, Boolean>() } // false = sending, true = sent
    val gone = remember { HashMap<String, Int>() }   // how many of the messages each chat has already

    var film by remember { mutableStateOf<FilmCut?>(null) }
    var waiting by remember { mutableStateOf<SendTarget?>(null) }

    LaunchedEffect(me.id) {
        val (gotChats, gotFriends) = kotlinx.coroutines.coroutineScope {
            val c = async { attempt { Repo.myChats() } }
            val f = async { attempt { Repo.friendLists() } }
            c.await() to f.await()
        }
        if (targets != null && (gotChats.isFailure || gotFriends.isFailure)) return@LaunchedEffect   // keep the list from last time
        val chats = gotChats.getOrDefault(emptyList())
        val friends = gotFriends.getOrDefault(emptyList()).filter { it.relation == "friends" && !it.isBot }
        val list = chats.map {
            SendTarget("c-${it.id}", it.id, null, it.title,
                if (it.kind == "group") "Group chat" else "@${it.otherUsername.orEmpty()}",
                if (it.kind == "group") it.avatarUrl else it.otherAvatar)
        }
        val inChat = chats.mapNotNull { it.otherId }.toSet()
        val first = shared?.chat?.removePrefix("chat_")   // picked already in the phone's own list
        targets = list.sortedByDescending { it.chatId == first } + friends.filter { it.id !in inChat }.map { SendTarget("f-${it.id}", null, it.id, it.displayName, "@${it.username}", it.avatarUrl) }
    }

    // what came from another app goes through the outbox, like anything written in the chat: also without internet
    suspend fun give(s: Shared, chatId: String) {
        val f = film
        if (f != null) com.porch.app.data.Outbox.addVideo(chatId, me.id, s.text, null, f)
        else {
            val paths = withContext(Dispatchers.IO) { com.porch.app.data.Outbox.keepPhotos(s.media) { readChatPhoto(context, it) } }
            com.porch.app.data.Outbox.add(com.porch.app.data.Pending(id = -System.nanoTime(), chatId = chatId, profileId = me.id, body = s.text,
                photoPath = paths.firstOrNull(), additionalPhotoPaths = paths.drop(1), createdAt = java.time.Instant.now().toString()))
        }
    }
    val cut = rememberUpdatedSend()
    fun send(t: SendTarget) {
        if (sent.containsKey(t.key)) return
        // a video is cut first, once for everyone
        if (shared?.video == true && film == null) { waiting = t; cut.pick?.take(shared.media); return }
        sent[t.key] = false
        scope.launch {
            attempt {
                val chatId = t.chatId ?: Repo.startDirectChat(t.profileId!!)
                if (shared != null) { give(shared, chatId); if (note.isNotBlank()) Repo.sendMessage(chatId, me.id, note.trim().take(4000)); return@attempt }
                if (post != null) Repo.sendMessage(chatId, me.id, postLink(post.id))
                // (after a failure "Send" goes on where it stopped, so nothing arrives twice)
                else while ((gone[t.key] ?: 0) < forward.size) { forwardOne(forward[gone[t.key] ?: 0], chatId, me.id); gone[t.key] = (gone[t.key] ?: 0) + 1 }
                if (note.isNotBlank()) Repo.sendMessage(chatId, me.id, note.trim().take(4000))
            }.onSuccess { sent[t.key] = true }
                .onFailure { sent.remove(t.key); AppState.toast(Errors.message(it)) }
        }
    }

    cut.pick = rememberMediaPick(1, chat = true, havePhotos = false, onPhotos = {}) { film = it; waiting?.let(::send); waiting = null }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = Space.lg).navigationBarsPadding()) {
            Text(if (shared != null) "Share to Porch" else if (post != null) "Send to" else "Forward to", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            val one = forward.singleOrNull()
            if (forward.size > 1) Text("${forward.size} messages", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (one?.isVoice == true) Box(Modifier.padding(top = Space.sm).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 8.dp, vertical = 4.dp)) {
                com.porch.app.ui.chats.VoicePlayer(one.audioUrl.orEmpty(), (one.audioMs ?: 0).toLong(), MaterialTheme.colorScheme.onSurface, one.audioWave)
            }
            one?.photoUrls?.takeIf { it.isNotEmpty() }?.let { ForwardedPhotos(it) }
            shared?.let { SharedPreview(it) }
            if (!com.porch.app.data.ViewAs.on && (shared != null || post != null)) Row(Modifier.fillMaxWidth().padding(top = Space.sm)) {
                if (shared != null) QuickPlace(PorchIcons.Edit, "New post", onClick = onPost)
                if (shared != null && shared.media.isNotEmpty()) QuickPlace(PorchIcons.Plus, "Your story", onClick = onStory)
                if (shared != null && shared.media.isEmpty()) QuickPlace(PorchIcons.Note, "Note") { onDismiss(); noteFrom(me.id, shared.text) }
                if (post != null) {
                    QuickPlace(PorchIcons.Plus, "Your story") { onDismiss(); AppState.storyRequests.tryEmit(post) }
                    QuickPlace(PorchIcons.Share, "Other apps") { onDismiss(); sharePostOutside(context, post.id) }
                }
            }
            Spacer(Modifier.size(Space.sm))
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search") },
                leadingIcon = { Icon(PorchIcons.Search, null) }, singleLine = true, shape = RoundedCornerShape(14.dp))
            val q = query.trim().lowercase()
            val shown = targets?.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.sub.lowercase().contains(q) }
            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 380.dp)) {
                when {
                    shown == null -> Loading(Modifier.fillMaxWidth().heightIn(min = 120.dp))
                    shown.isEmpty() -> Text("No chats or friends found.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Space.lg))
                    else -> LazyColumn {
                        items(shown, key = { it.key }) { t ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(t.avatar, t.name, 44.dp)
                                Spacer(Modifier.width(Space.md))
                                Column(Modifier.weight(1f)) {
                                    Text(t.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(t.sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                val s = sent[t.key]
                                ProfileButton(when (s) { true -> "Sent"; false -> "…"; null -> "Send" }, { send(t) },
                                    Modifier.width(84.dp), primary = s == null, enabled = s == null)
                            }
                        }
                    }
                }
            }
            OutlinedTextField(note, { if (it.length <= 500) note = it }, Modifier.fillMaxWidth().padding(top = Space.sm),
                placeholder = { Text("Add a message (optional)") }, shape = RoundedCornerShape(14.dp), maxLines = 3)
            Spacer(Modifier.size(Space.md))
        }
    }
}

/** One message into another chat: its words, and its photos or voice as a copy of their own. */
private suspend fun forwardOne(m: com.porch.app.data.Message, chatId: String, me: String) {
    val voice = m.audioUrl?.takeIf { m.isVoice }
    if (voice != null) Repo.sendVoice(chatId, me, com.porch.app.ui.chats.VoiceFiles.bytes(voice), (m.audioMs ?: 0).toLong(), wave = m.audioWave, ext = voice.substringAfterLast('.', "m4a"), forwarded = true)
    else Repo.sendMessage(chatId, me, m.body.take(4000), photoUrls = m.photoUrls.map { Repo.copyChatPhoto(it, me, chatId) }, forwarded = true)
}

/** The photos that are about to be forwarded, small. */
@Composable
private fun ForwardedPhotos(refs: List<String>) {
    Row(Modifier.padding(top = Space.sm), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        refs.take(5).forEach { ref ->
            AsyncImage(com.porch.app.ui.chats.attachmentUrl(ref), "Photo to forward", contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest))
        }
        if (refs.size > 5) Text("+${refs.size - 5}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A post inside a chat: author, photo and a few lines. Loads only if you may see it. */
@Composable
fun SharedPostCard(id: Long, modifier: Modifier = Modifier) {
    var post by remember(id) { mutableStateOf<FeedPost?>(null) }
    var gone by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        runCatching { Repo.post(id) }.onSuccess { post = it; gone = it == null }.onFailure { gone = true }
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.widthIn(max = 260.dp),
    ) {
        val p = post
        when {
            gone -> Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(PorchIcons.Lock, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text("This post isn't available", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            p == null -> Text("Loading…", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.authorAvatar, p.authorName, 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(p.authorName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                p.imageUrl?.let {
                    AsyncImage(it, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(10.dp)))
                }
                if (p.body.isNotBlank()) Text(p.body, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
