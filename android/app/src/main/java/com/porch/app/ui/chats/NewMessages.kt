package com.porch.app.ui.chats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatMember
import com.porch.app.data.Message
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.flow.first

/** Fewer new messages are all in sight anyway. */
internal const val NEW_LINE_FROM = 4

/** How many are new, the first one's id (null while it isn't loaded), and whether there are more than counted. */
internal data class NewHere(val count: Int, val first: Long?, val more: Boolean) {
    val words get() = if (more) "$count+ new messages" else "$count new messages"
}

/**
 * Where the new messages start when you open a chat with several of them. [messages]: oldest first. [readTo]: what you
 * had read when you opened the chat, [newest]: the newest message then. The website does the same (newMessages.js).
 */
internal fun newHere(messages: List<Message>, readTo: Long, newest: Long, me: String, allLoaded: Boolean): NewHere? {
    if (readTo <= 0) return null
    val list = messages.filter { it.id in (readTo + 1)..newest && it.senderId != me && it.kind != "system" }
    if (list.size < NEW_LINE_FROM) return null
    val whole = allLoaded || messages.any { it.id in 1..readTo }
    return NewHere(list.size, if (whole) list.first().id else null, !whole)
}

/** What was read before this chat was opened: set once, from the server's answer, just before the chat is marked as read. */
internal class SinceOpened {
    var readTo by mutableLongStateOf(0L); private set
    var newest by mutableLongStateOf(0L); private set
    var seen by mutableStateOf(false)
    private var done = false
    fun set(members: List<ChatMember>, me: String, last: Long) {
        if (done) return
        done = true
        readTo = members.firstOrNull { it.profileId == me }?.lastReadId ?: 0
        newest = last
    }
}

/** The line above the first new message. */
@Composable
internal fun NewLine() {
    val ink = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider(Modifier.weight(1f), color = ink.copy(alpha = 0.4f))
        Text("New messages", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = ink)
        HorizontalDivider(Modifier.weight(1f), color = ink.copy(alpha = 0.4f))
    }
}

/** "12 new messages" at the top while they start further up; a tap goes to the first. Gone once you have been there. [key]: that message's key in the list. */
@Composable
internal fun NewPill(new: NewHere?, key: Long?, since: SinceOpened, list: LazyListState, modifier: Modifier, onGo: (Long) -> Unit) {
    LaunchedEffect(key, since) {
        if (key == null) return@LaunchedEffect
        kotlinx.coroutines.delay(300)   // the list has been drawn with everything that came in
        snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == key } }.first { it }
        since.seen = true
    }
    AnimatedVisibility(new != null && !since.seen, modifier, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
        val words = androidx.compose.runtime.remember { new?.words.orEmpty() }
        NewPillBody(words) { since.seen = true; new?.let { onGo(it.first ?: since.readTo) } }
    }
}

@Composable
internal fun NewPillBody(words: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, shadowElevation = 4.dp) {
        Row(Modifier.padding(start = 12.dp, end = 16.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(PorchIcons.Down, null, Modifier.size(16.dp).rotate(180f), tint = MaterialTheme.colorScheme.primary)
            Text(words, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
