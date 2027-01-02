package com.porch.app.ui.chats

import com.porch.app.ui.components.DialogConfirm
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.alpha
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchIcons
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.ChatSummary
import com.porch.app.data.Errors
import com.porch.app.data.Note
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.ui.components.ActiveDot
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.pictureTap
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private const val NOTE_MAX = 60

/**
 * The row at the top of Chats, like the website: your note, then friends' notes,
 * then friends who are around right now. Nobody else, even with a note for "everyone", only bots you follow or made.
 */
private data class StripSnapshot(val id: String, val notes: List<Note>, val friends: Set<String>, val at: Long)
private var recentStrip: StripSnapshot? = null
internal fun forgetStrip() { recentStrip = null }

@Composable
fun NotesStrip(me: Profile, chats: List<ChatSummary>, active: Map<String, String>, reload: Int, onOpenChat: (String) -> Unit, onOpenProfile: (String) -> Unit = {}) {
    // Shown at once, however old; asked again below when it is more than a minute old.
    val cached = remember(me.id) { recentStrip?.takeIf { it.id == me.id } }
    var notes by remember(me.id) { mutableStateOf(cached?.notes.orEmpty()) }
    var tick by remember { mutableStateOf(0) }
    var friends by remember(me.id) { mutableStateOf(cached?.friends) }
    var asked by remember(me.id) { mutableStateOf(0) }
    LaunchedEffect(me.id, reload, tick) {
        // The list reloads with every message; friends and notes don't change that often.
        if (tick == asked && recentStrip.let { it != null && it.id == me.id && android.os.SystemClock.elapsedRealtime() - it.at < 60_000 }) return@LaunchedEffect
        asked = tick
        val (bots, rest) = com.porch.app.data.together({ attempt { Repo.botNotes() }.getOrDefault(emptyList()) },
            { com.porch.app.data.together({ attempt { Repo.friendLists() } }, { attempt { Repo.notes() } }) })
        rest.first.onSuccess { list -> friends = list.filter { it.relation == "friends" }.map { it.id }.toSet() + bots.map { it.profileId } }
        rest.second.onSuccess {
            notes = (it + bots).distinctBy { n -> n.profileId }
            friends?.let { ids -> recentStrip = StripSnapshot(me.id, notes, ids, android.os.SystemClock.elapsedRealtime()) }
        }
    }
    var editing by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Note?>(null) }

    val mine = notes.firstOrNull { it.profileId == me.id }
    val isFriend = { id: String? -> id != null && friends?.contains(id) == true }
    val others = notes.filter { it.profileId != me.id && it.profile != null && isFriend(it.profileId) }
    val noted = others.map { it.profileId }.toSet()
    val awake = chats.filter { it.kind == "direct" && isFriend(it.otherId) && it.otherId !in noted && active[it.otherId].let { s -> s == "online" || s == "playing" } }

    LazyRow(
        contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        item(key = "me") {
            StripItem(me.avatarUrl, me.displayName, "Your note", mine?.let(::noteWords) ?: "Add a note", faint = mine == null, online = false, song = mine?.song) { editing = true }
        }
        items(others, key = { "n" + it.profileId }) { n ->
            val p = n.profile!!
            StripItem(p.avatarUrl, p.displayName, p.displayName.substringBefore(' '), noteWords(n), faint = false, song = n.song,
                online = active[p.id].let { s -> s == "online" || s == "playing" }) { viewing = n }
        }
        items(awake, key = { "a" + it.id }) { c ->
            StripItem(c.picture, c.title, c.title.substringBefore(' '), null, faint = false, online = true) { onOpenChat(c.id) }
        }
    }

    if (editing) MyNoteDialog(me, mine, onDone = { editing = false; tick++ })
    viewing?.let { n -> FriendNoteDialog(me, n, onOpenChat, onOpenProfile, onDismiss = { viewing = null }) }
}

@Composable
private fun StripItem(avatar: String?, name: String, label: String, note: String?, faint: Boolean, online: Boolean, song: com.porch.app.data.Song? = null, onClick: () -> Unit) {
    Column(
        Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.TopCenter) {
            Box(Modifier.padding(top = 22.dp)) {
                Avatar(avatar, name, 58.dp)
                if (online) ActiveDot("online", 16.dp, Modifier.align(Alignment.BottomEnd).offset((-1).dp, (-1).dp))
            }
            // the note, in a little speech bubble over the picture
            if (note != null) Surface(
                shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp,
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.widthIn(max = 76.dp),
            ) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (song != null) Icon(PorchIcons.Music, "With a song", Modifier.padding(end = 3.dp).size(11.dp), tint = MaterialTheme.colorScheme.onSurface)
                    Text(
                        note, maxLines = if (song != null) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        fontSize = 11.sp, lineHeight = 13.sp,
                        color = if (faint) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A note's words; with only a song, its title. */
internal fun noteWords(n: Note) = if (com.porch.app.data.Songs.only(n.body, n.song)) n.song!!.title else n.body

/** "3h ago" for a note, or how long is left of your own. */
private fun hoursLeft(expiresAt: String): String? = runCatching {
    val min = java.time.Duration.between(java.time.Instant.now(), java.time.OffsetDateTime.parse(expiresAt).toInstant()).toMinutes()
    when { min <= 0 -> null; min < 60 -> "Disappears in ${min}m"; else -> "Disappears in ${min / 60}h" }
}.getOrNull()

/** The note as a speech bubble with two small dots leading to the picture under it. */
@Composable
private fun NoteBubble(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val color = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = RoundedCornerShape(26.dp), color = color, modifier = Modifier.widthIn(min = 120.dp, max = 300.dp)) {
            Box(Modifier.padding(horizontal = 22.dp, vertical = 16.dp), contentAlignment = Alignment.Center) { content() }
        }
        Box(Modifier.offset(x = (-16).dp, y = (-5).dp).size(14.dp).background(color, CircleShape))
        Box(Modifier.offset(x = (-7).dp, y = (-3).dp).size(7.dp).background(color, CircleShape))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteSheet(busy: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.imePadding().verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
private fun MyNoteDialog(me: Profile, note: Note?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf(note?.takeIf { !com.porch.app.data.Songs.only(it.body, it.song) }?.body ?: "") }
    var song by remember { mutableStateOf(note?.song) }
    var picking by remember { mutableStateOf(false) }
    var audience by remember { mutableStateOf(note?.audience ?: if (me.isPage) "everyone" else "friends") }
    var busy by remember { mutableStateOf(false) }
    fun run(done: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { attempt { block() }.onSuccess { AppState.toast(done); onDone() }.onFailure { busy = false; AppState.toast(Errors.message(it)) } }
    }
    NoteSheet(busy, onDone) {
        MyNoteBody(me, note, body, { body = it.replace('\n', ' ').take(NOTE_MAX) }, audience, { audience = it }, busy,
            onShare = { run("Note shared") { Repo.saveNote(me.id, body, audience, song) } }, onDelete = { run("Note deleted") { if (com.porch.app.data.ViewAs.on) Repo.ownerRemoveNote(me.id) else Repo.deleteNote(me.id) } }, song = song, onSong = { if (it) picking = true else song = null })
    }
    if (picking) com.porch.app.ui.components.SongPicker(onPick = { song = it }, onDismiss = { picking = false })
}

/** You write right inside the bubble, over your own picture: what you see is what friends see. */
@Composable
internal fun MyNoteBody(me: Profile, note: Note?, body: String, onBody: (String) -> Unit, audience: String, onAudience: (String) -> Unit, busy: Boolean, onShare: () -> Unit, onDelete: () -> Unit, song: com.porch.app.data.Song? = null, onSong: (Boolean) -> Unit = {}) {
    val style = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.xl).padding(bottom = Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Your note", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Text(note?.let { hoursLeft(it.expiresAt) } ?: "Friends see it above your picture for 24 hours", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.xl))
        NoteBubble {
            androidx.compose.foundation.text.BasicTextField(body, onBody, enabled = !busy, textStyle = style, maxLines = 4,
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.Center) {
                        if (body.isEmpty()) Text("What's on your mind?", style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    }
                })
        }
        Avatar(me.avatarUrl, me.displayName, 96.dp, id = me.id)
        Text("${body.length}/$NOTE_MAX", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.sm))
        if (song != null) com.porch.app.ui.components.SongCard(song, "mynote/${song.id}", Modifier.padding(top = Space.md)) { onSong(false) }
        else Row(Modifier.padding(top = Space.md).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(enabled = !busy) { onSong(true) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PorchIcons.Music, null, Modifier.size(16.dp))
            Text("Add a song", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
        if (!me.isPage) Row(Modifier.fillMaxWidth().padding(top = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            listOf(Triple("friends", "Friends", PorchIcons.People), Triple("everyone", "Everyone", PorchIcons.Globe)).forEach { (key, name, icon) ->
                val on = key == audience
                val ink = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
                Row(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) { onAudience(key) }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, Modifier.size(16.dp), tint = ink)
                    Spacer(Modifier.width(6.dp))
                    Text(name, style = MaterialTheme.typography.labelLarge, color = ink)
                }
            }
        }
        DialogConfirm(onShare, Modifier.fillMaxWidth().padding(top = Space.md), enabled = !busy && (body.isNotBlank() || song != null) && (note == null || body.trim() != note.body && !(body.isBlank() && com.porch.app.data.Songs.only(note.body, note.song)) || audience != note.audience || song?.id != note.song?.id)) {
            Text(if (note == null) "Share note" else "Save changes")
        }
        if (note != null) TextButton(onClick = onDelete, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Delete note", color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun FriendNoteDialog(me: Profile, note: Note, onOpenChat: (String) -> Unit, onOpenProfile: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val p = note.profile ?: return
    var reply by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // The owner can take a note away for everyone (131).
    val mayRemove = com.porch.app.data.ViewAs.on || AppState.me?.staffRole == "owner"
    var removing by remember { mutableStateOf(false) }
    if (removing) com.porch.app.ui.components.ConfirmDialog("Remove this note?", "It goes away for everyone. ${p.displayName} is told that Porch removed it, and it's logged.", "Remove", danger = true,
        onConfirm = {
            busy = true
            scope.launch { attempt { Repo.ownerRemoveNote(p.id) }.onSuccess { AppState.toast("Note removed"); AppState.bumpChats(); onDismiss() }.onFailure { busy = false; AppState.toast(Errors.message(it)) } }
        }, onDismiss = { removing = false })
    // A reaction or reply is sent from here and you stay where you were; "Message" opens the chat.
    fun go(first: String?) {
        if (busy) return
        busy = true
        scope.launch {
            attempt {
                val id = ChatCache.withPerson(me.id, PickedPerson(p.id, p.displayName, p.avatarUrl, p.username, p.verified))
                if (first != null) Repo.sendMessage(id, me.id, NoteReply.write(note.body, first))
                id
            }.onSuccess { id ->
                onDismiss()
                if (first == null) onOpenChat(id) else { AppState.bumpChats(); AppState.toast("Sent to ${p.displayName.substringBefore(' ')}", "Open chat") { onOpenChat(id) } }
            }.onFailure { busy = false; AppState.toast(Errors.message(it)) }
        }
    }
    NoteSheet(busy, onDismiss) { FriendNoteBody(p, note, reply, { reply = it.take(500) }, busy, onReact = { go(it) }, onSend = { go(reply) }, onMessage = { go(null) }, onProfile = { onDismiss(); onOpenProfile(p.username) }, onRemove = if (mayRemove) ({ removing = true }) else null) }
}

@Composable
internal fun FriendNoteBody(p: Profile, note: Note, reply: String, onReply: (String) -> Unit, busy: Boolean, onReact: (String) -> Unit, onSend: () -> Unit, onMessage: () -> Unit, onProfile: () -> Unit = {}, onRemove: (() -> Unit)? = null) {
    val first = p.displayName.substringBefore(' ')
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(Space.sm))
        NoteBubble { Text(noteWords(note), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 27.sp), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }
        // the picture opens the chat (the owner's wish); the small sign on it says so
        Box(Modifier.pictureTap(104.dp, "Open chat with $first") { if (!busy) onMessage() }) {
            Avatar(p.avatarUrl, p.displayName, 104.dp, id = p.id)
            Box(Modifier.align(Alignment.BottomEnd).size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Message, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.surface)
            }
        }
        Spacer(Modifier.height(Space.md))
        com.porch.app.ui.components.NameLine(p.displayName, p.verified, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), of = p.id)
        val ago = com.porch.app.ui.components.timeAgo(note.createdAt)
        Text(listOf("@${p.username}", ago).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        note.song?.let { com.porch.app.ui.components.SongCard(it, "note/${p.id}", Modifier.padding(top = Space.md)) }
        Spacer(Modifier.height(Space.xl))
        Row(Modifier.fillMaxWidth().alpha(if (busy) 0.5f else 1f), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("❤️", "😂", "😮", "😢", "👏", "🔥").forEach { emoji ->
                Box(Modifier.size(50.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(enabled = !busy, onClickLabel = "React with $emoji") { onReact(emoji) }, contentAlignment = Alignment.Center) { Text(emoji, fontSize = 24.sp) }
            }
        }
        Spacer(Modifier.height(Space.md))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.text.BasicTextField(reply, onReply, Modifier.weight(1f).padding(vertical = 16.dp), enabled = !busy, maxLines = 4,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences),
                decorationBox = { inner -> Box { if (reply.isEmpty()) Text("Reply to $first", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } })
            val on = reply.isNotBlank() && !busy
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent).clickable(enabled = on, onClick = onSend), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Send, "Send reply", Modifier.size(20.dp), tint = if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            com.porch.app.ui.components.ProfileButton("Open chat", onMessage, Modifier.weight(1f), enabled = !busy, icon = PorchIcons.Message)
            com.porch.app.ui.components.ProfileButton("View profile", onProfile, Modifier.weight(1f), enabled = !busy, icon = PorchIcons.Person)
        }
        if (onRemove != null) TextButton(enabled = !busy, onClick = onRemove) { Text("Remove note", color = MaterialTheme.colorScheme.error) }
    }
}
