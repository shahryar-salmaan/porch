package com.porch.app.ui.chats

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private const val NOTE_MAX = 60

/**
 * The row at the top of Chats, like the website: your note, then friends' notes,
 * then friends who are around right now. Nobody else, even with a note for "everyone".
 */
private data class StripSnapshot(val id: String, val notes: List<Note>, val friends: Set<String>, val at: Long)
private var recentStrip: StripSnapshot? = null
internal fun forgetStrip() { recentStrip = null }

@Composable
fun NotesStrip(me: Profile, chats: List<ChatSummary>, active: Map<String, String>, reload: Int, onOpenChat: (String) -> Unit) {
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
        runCatching { Repo.friendLists() }.onSuccess { list -> friends = list.filter { it.relation == "friends" }.map { it.id }.toSet() }
        runCatching { Repo.notes() }.onSuccess {
            notes = it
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
            StripItem(me.avatarUrl, me.displayName, "Your note", mine?.body ?: "Add a note", faint = mine == null, online = false) { editing = true }
        }
        items(others, key = { "n" + it.profileId }) { n ->
            val p = n.profile!!
            StripItem(p.avatarUrl, p.displayName, p.displayName.substringBefore(' '), n.body, faint = false,
                online = active[p.id].let { s -> s == "online" || s == "playing" }) { viewing = n }
        }
        items(awake, key = { "a" + it.id }) { c ->
            StripItem(c.picture, c.title, c.title.substringBefore(' '), null, faint = false, online = true) { onOpenChat(c.id) }
        }
    }

    if (editing) MyNoteDialog(me, mine, onDone = { editing = false; tick++ })
    viewing?.let { n -> FriendNoteDialog(me, n, onOpenChat, onDismiss = { viewing = null }) }
}

@Composable
private fun StripItem(avatar: String?, name: String, label: String, note: String?, faint: Boolean, online: Boolean, onClick: () -> Unit) {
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
                Text(
                    note, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    fontSize = 11.sp, lineHeight = 13.sp,
                    color = if (faint) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MyNoteDialog(me: Profile, note: Note?, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf(note?.body ?: "") }
    var audience by remember { mutableStateOf(note?.audience ?: if (me.isPage) "everyone" else "friends") }
    var busy by remember { mutableStateOf(false) }
    PorchDialog(
        onDismissRequest = onDone,
        title = { Text("Your note") },
        text = {
            Column {
                Text("A short line friends see above your picture. It disappears after 24 hours.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.sm))
                OutlinedTextField(body, { body = it.take(NOTE_MAX) }, singleLine = true, placeholder = { Text("What's on your mind?") },
                    supportingText = { Text("${NOTE_MAX - body.length}") }, modifier = Modifier.fillMaxWidth())
                if (!me.isPage) Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    FilterChip(audience == "friends", { audience = "friends" }, label = { Text("Friends") })
                    FilterChip(audience == "everyone", { audience = "everyone" }, label = { Text("Everyone") })
                }
            }
        },
        confirmButton = {
            DialogConfirm(enabled = !busy && body.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    runCatching { Repo.saveNote(me.id, body, audience) }
                        .onSuccess { onDone() }.onFailure { busy = false; AppState.toast(Errors.message(it)) }
                }
            }) { Text("Share") }
        },
        dismissButton = { DialogCancel(onClick = onDone) { Text("Cancel") } },
        extraButton = {
                if (note != null) TextButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        runCatching { Repo.deleteNote(me.id) }
                            .onSuccess { onDone() }.onFailure { busy = false; AppState.toast(Errors.message(it)) }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FriendNoteDialog(me: Profile, note: Note, onOpenChat: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val p = note.profile ?: return
    var reply by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun open(first: String?) {
        busy = true
        scope.launch {
            runCatching {
                val id = Repo.startDirectChat(p.id)
                if (first != null) Repo.sendMessage(id, me.id, first)
                id
            }.onSuccess { onDismiss(); onOpenChat(it) }
                .onFailure { busy = false; AppState.toast(Errors.message(it)) }
        }
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = { if (!busy) onDismiss() }, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.avatarUrl, p.displayName, 36.dp)
                Spacer(Modifier.width(10.dp))
                Text(p.displayName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton(enabled = !busy, onClick = { open(null) }) { Text("Message") }
            }
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.size(220.dp).background(Brush.radialGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.32f), Color.Transparent))))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.widthIn(max = 260.dp)) {
                        Text(note.body, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Avatar(p.avatarUrl, p.displayName, 100.dp)
                }
            }
            Spacer(Modifier.height(12.dp))
            LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("❤️", "😂", "😮", "👏", "🔥")) { emoji ->
                    TextButton(enabled = !busy, onClick = { open(NoteReply.write(note.body, emoji)) },
                        modifier = Modifier.size(52.dp)) { Text(emoji, fontSize = 26.sp) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(reply, { reply = it.take(500) }, singleLine = true,
                    enabled = !busy, shape = RoundedCornerShape(28.dp),
                    placeholder = { Text("Reply to ${p.displayName.substringBefore(' ')}") },
                    modifier = Modifier.weight(1f))
                TextButton(enabled = !busy && reply.isNotBlank(), onClick = { open(NoteReply.write(note.body, reply)) }) { Text("Send") }
            }
        }
    }
}
