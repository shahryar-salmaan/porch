package com.porch.app.ui.chats

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.porch.app.data.Message
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.EmptyState
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text

/** A pinned message in a few words: what was written, or what it is when there are no words. */
internal fun pinWords(m: Message): String = when {
    m.poll != null -> "Poll: ${m.body}"
    m.call != null -> if (m.call.result == "answered") "Voice call" else "Missed voice call"
    m.coins != null -> "${m.coins.amount} Porch coins" + if (m.coins.note.isNotBlank()) ": ${m.coins.note}" else ""
    m.body.isNotBlank() && com.porch.app.ui.components.sharedPostId(m.body) != null -> "Shared post"
    com.porch.app.ui.components.sharedProfileName(m.body) != null -> "@${com.porch.app.ui.components.sharedProfileName(m.body)}"
    com.porch.app.ui.components.sharedGroup(m.body) != null -> "Group link"
    m.body.isNotBlank() -> GameInvite.parse(m.body)?.text ?: NoteReply.parse(m.body)?.reply ?: m.body.trim().replace(Regex("\\s*\\n\\s*"), " ")
    m.audioUrl != null -> "Voice message"
    Stickers.isSticker(m.imageUrl) -> "Sticker"
    m.imageUrl?.endsWith(".gif", ignoreCase = true) == true -> "GIF"
    m.photoUrls.size > 1 -> "${m.photoUrls.size} photos"
    else -> "Photo"
}

/** The pin shown in the bar after tapping [now]: the one before it in the chat, then round to the newest. */
internal fun nextPin(pins: List<Message>, now: Long?): Long? =
    if (pins.isEmpty()) null else pins[(pins.indexOfFirst { it.id == now }.coerceAtLeast(0) + 1) % pins.size].id

@Composable
private fun PinPicture(m: Message, size: Dp) {
    if (m.imageUrl == null || m.expiresAt != null) return
    val url = attachmentUrl(m.imageUrl)
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (url != null) AsyncImage(url, null, contentScale = if (Stickers.isSticker(m.imageUrl)) ContentScale.Fit else ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/**
 * The pinned messages of a chat, in one line under its top bar. Tap it to go to the message shown; the bar then
 * shows the next one. The pin on the right opens the list of all of them. [pins]: newest message first.
 */
@Composable
internal fun PinnedBar(pins: List<Message>, showing: Long?, color: Color, onOpen: (Message) -> Unit, onAll: () -> Unit, accent: Color = MaterialTheme.colorScheme.primary) {
    val at = pins.indexOfFirst { it.id == showing }.coerceAtLeast(0)
    val pin = pins.getOrNull(at) ?: return
    Row(Modifier.fillMaxWidth().background(color).clickable(onClickLabel = "Go to this message") { onOpen(pin) }.heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // one piece for each pinned message (four at most): the bright one is the message shown
        Column(Modifier.height(36.dp).width(3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val pieces = pins.size.coerceAtMost(4)
            val on = if (pins.size <= 4) at else at * 4 / pins.size
            repeat(pieces) { i -> Box(Modifier.weight(1f).fillMaxWidth().background(if (i == on) accent else accent.copy(alpha = 0.28f), CircleShape)) }
        }
        Spacer(Modifier.width(12.dp))
        AnimatedContent(pin, Modifier.weight(1f).padding(vertical = 8.dp), contentKey = { it.id }, label = "pin",
            transitionSpec = { (fadeIn() + slideInVertically { it / 3 }) togetherWith fadeOut() }) { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (m.imageUrl != null) { PinPicture(m, 38.dp); Spacer(Modifier.width(10.dp)) }
                Column(Modifier.weight(1f)) {
                    Text(if (pins.size > 1) "Pinned message ${pins.indexOfFirst { it.id == m.id }.coerceAtLeast(0) + 1} of ${pins.size}" else "Pinned message",
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 1)
                    Text(pinWords(m), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        IconButton(onClick = onAll) { Icon(PorchIcons.Pin, "All pinned messages", Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Every pinned message of a chat, newest first. Tap one to go to its place in the conversation. */
@Composable
internal fun PinnedMessagesScreen(
    pins: List<Message>, meId: String, nameOf: (String?) -> String?, pictureOf: (String?) -> String?,
    onOpen: (Message) -> Unit, onUnpin: ((Message) -> Unit)?, busy: Boolean, onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(PorchIcons.Back, "Back") }
                Column(Modifier.padding(start = 4.dp)) {
                    Text("Pinned messages", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            if (pins.isEmpty()) EmptyState(PorchIcons.Pin, "No pinned messages",
                if (onUnpin != null) "Press and hold a message in the chat, then tap Pin. Everyone in the chat sees it here." else "Messages pinned in this chat show here.")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(pins, key = { it.id }) { m ->
                    Row(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(onClickLabel = "Go to this message") { onOpen(m) }.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
                        val name = if (m.senderId == meId) "You" else nameOf(m.senderId) ?: "Someone"
                        Avatar(pictureOf(m.senderId), nameOf(m.senderId) ?: "?", 36.dp, id = m.senderId)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                Text("  ${chatTimeLabel(m.createdAt)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            Text(pinWords(m), style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                            if (m.imageUrl != null) { Spacer(Modifier.height(8.dp)); PinPicture(m, 84.dp) }
                        }
                        if (onUnpin != null) IconButton(onClick = { onUnpin(m) }, enabled = !busy) {
                            Icon(PorchIcons.PinFull, "Unpin", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else Spacer(Modifier.width(10.dp))
                    }
                }
                item { Spacer(Modifier.navigationBarsPadding()) }
            }
        }
    }
}
