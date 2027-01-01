package com.porch.app.ui.chats

import com.porch.app.ui.components.PorchIcons
import androidx.compose.material3.IconButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.porch.app.ui.components.wornBubble
import com.porch.app.ui.components.wornWords
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.porch.app.data.Message
import com.porch.app.data.MessageReaction
import com.porch.app.data.reactionEmoji
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.RichText
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/*
 * Message bubbles, Messenger style: messages from the same person close
 * together share one rounded block, times only show up between gaps, and
 * you can swipe a message towards the middle to reply to it: theirs to the right, your own to the left.
 */

private fun instant(iso: String?): Instant? = com.porch.app.data.parseInstant(iso)

/** Two messages belong to one group when the same person sent them within 5 minutes. */
fun sameGroup(a: Message?, b: Message?): Boolean {
    if (a == null || b == null || a.kind == "system" || b.kind == "system" || a.senderId != b.senderId) return false
    val ta = instant(a.createdAt) ?: return false
    val tb = instant(b.createdAt) ?: return false
    return Duration.between(ta, tb).abs().toMinutes() < 5
}

/** Show a time line above a message after a gap of 20 minutes or a new day. */
fun needsTimeLine(prev: Message?, m: Message): Boolean {
    if (prev == null) return true
    val a = instant(prev.createdAt) ?: return false
    val b = instant(m.createdAt) ?: return false
    val zone = ZoneId.systemDefault()
    return Duration.between(a, b).toMinutes() >= 20 || a.atZone(zone).toLocalDate() != b.atZone(zone).toLocalDate()
}

/** "Today 3:40 PM", "Yesterday 9:02 AM", "Mon 8:15 PM", "12 Mar 2025, 4:00 PM". */
fun chatTimeLabel(iso: String?): String {
    val t = instant(iso) ?: return ""
    val zone = ZoneId.systemDefault()
    val d = t.atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val clock = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(zone).format(t)
    return when {
        d == today -> "Today $clock"
        d == today.minusDays(1) -> "Yesterday $clock"
        d.isAfter(today.minusDays(7)) -> DateTimeFormatter.ofPattern("EEE").withZone(zone).format(t) + " $clock"
        d.year == today.year -> DateTimeFormatter.ofPattern("d MMM").withZone(zone).format(t) + ", $clock"
        else -> DateTimeFormatter.ofPattern("d MMM yyyy").withZone(zone).format(t) + ", $clock"
    }
}

@Composable
fun ChatTimeLine(iso: String?) {
    Text(
        chatTimeLabel(iso),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = Space.lg, bottom = Space.sm),
    )
}

/** True for short messages made only of emoji (they're shown big, without a bubble). */
fun onlyEmoji(s: String): Boolean {
    val t = s.trim()
    if (t.isEmpty() || t.codePointCount(0, t.length) > 8) return false
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        val type = Character.getType(cp)
        val emojiLike = type == Character.OTHER_SYMBOL.toInt() || type == Character.SURROGATE.toInt() ||
            cp == 0x200D || cp in 0xFE00..0xFE0F || cp in 0x1F3FB..0x1F3FF || Character.isWhitespace(cp)
        if (!emojiLike) return false
        i += Character.charCount(cp)
    }
    return true
}

/**
 * One message. [first]/[last] say where it sits in its group, which shapes
 * its corners and decides whether the sender's picture and name show.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    msg: Message,
    mine: Boolean,
    first: Boolean,
    last: Boolean,
    senderName: String?,
    senderAvatar: String?,
    showAvatar: Boolean,
    quoted: Message?,
    quotedName: String?,
    reactions: List<MessageReaction>,
    onLongPress: () -> Unit,
    onDoubleTap: () -> Unit = {},
    onReply: () -> Unit,
    onOpenReactions: () -> Unit,
    onOpenSender: () -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onDiscard: () -> Unit = {},
    avatarName: String? = null,
    onOpenPost: (Long) -> Unit = {},
    /** Tap the quote of a reply: jump to the message it answers. */
    onOpenQuote: (() -> Unit)? = null,
    /** Send this sticker too (from the bigger view of a sticker). */
    onSendSticker: ((String) -> Unit)? = null,
    /** Draws the poll of a message that has one; gets what press-and-hold does. */
    pollCard: (@Composable (Modifier, () -> Unit) -> Unit)? = null,
    /** In a group: who got the coins of this message. */
    coinsTo: String? = null,
    /** Reactions that come and go now move; the ones there when the chat opens are simply there. */
    moveReactions: Boolean = true,
) {
    // A reply to someone's note: the note is shown as a small quote above, the reply as the message.
    val note = if (msg.deletedAt == null && msg.imageUrl == null && msg.audioUrl == null) NoteReply.parse(msg.body) else null
    val m = msg.copy(body = note?.reply ?: com.porch.app.data.Videos.words(msg))
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val limit = with(density) { 72.dp.toPx() }
    val drag = remember { com.porch.app.ui.components.Pulled() }   // how far towards the middle, never below 0
    val way = if (mine) -1 else 1
    var armed by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var sticker by remember { mutableStateOf<String?>(null) }
    val deleted = m.deletedAt != null
    val reactionMotion = rememberReactionMotion(if (deleted) emptyList() else reactions, moveReactions)

    val big = 20.dp
    val small = 5.dp
    // corners on the sender's side tighten where the group continues
    val shape = if (mine) RoundedCornerShape(big, if (first) big else small, if (last) big else small, big)
    else RoundedCornerShape(if (first) big else small, big, big, if (last) big else small)

    // Words usually arrive in a blink: look sent at once, like Messenger, and only say "Sending…" when it takes a while.
    val asSticker = Stickers.isSticker(m.imageUrl)
    var slow by remember(m.sending) { mutableStateOf(m.sending && !asSticker && m.video == null && (m.imageUrl != null || m.audioUrl != null)) }
    androidx.compose.runtime.LaunchedEffect(m.sending) { if (m.sending && !slow) { kotlinx.coroutines.delay(if (asSticker) 4_000 else 1_200); slow = true } }
    val fade by androidx.compose.animation.core.animateFloatAsState(if (m.sending && slow && m.video == null) 0.55f else 1f, label = "sending")
    Column(
        modifier.fillMaxWidth().padding(top = if (first) 6.dp else 1.dp)
            .graphicsLayer { alpha = fade }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Reply") { onReply(); true },
                    CustomAccessibilityAction("More options") { onLongPress(); true },
                )
            },
    ) {
        if (senderName != null && first && !mine) {
            Text(senderName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 48.dp, bottom = 2.dp).clickable(onClick = onOpenSender))
        }
        Box(Modifier.fillMaxWidth()) {
            // the reply arrow that appears while swiping
            Icon(
                PorchIcons.Reply, null,
                Modifier.align(if (mine) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 8.dp).size(22.dp)
                    .graphicsLayer { val progress = (drag.value / limit).coerceIn(0f, 1f); alpha = progress; scaleX = 0.6f + 0.4f * progress; scaleY = 0.6f + 0.4f * progress },
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth()
                    .offset { IntOffset(drag.value.roundToInt() * way, 0) }
                    .pointerInput(m.id, deleted, way) {
                        if (deleted) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (armed) onReply()
                                armed = false
                                drag.glide(scope, 0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                            },
                            onDragCancel = { armed = false; drag.glide(scope, 0f) },
                        ) { change, amount ->
                            val next = (drag.value + amount * way * 0.55f).coerceIn(0f, limit * 1.15f)
                            if (next > 0f) change.consume()
                            drag.put(next)
                            if (!armed && next >= limit) { armed = true; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                            if (armed && next < limit * 0.8f) armed = false
                        }
                    },
                horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                verticalAlignment = Alignment.Bottom,
            ) {
                if (!mine) {
                    Box(Modifier.width(36.dp)) {
                        if (showAvatar && last) Box(Modifier.offset { IntOffset(0, -reactionMotion.lift(REACTION_ROOM).roundToPx()) }.clickable(onClick = onOpenSender)) { Avatar(senderAvatar, avatarName ?: senderName ?: "?", 28.dp, id = m.senderId) }
                    }
                    Spacer(Modifier.width(6.dp))
                }
                Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.widthIn(max = 290.dp)) {
                    if (m.forwarded && !deleted) Row(Modifier.padding(horizontal = 4.dp).padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(PorchIcons.Forward, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Forwarded", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (quoted != null) QuotedLine(quoted, quotedName, mine, onOpenQuote)
                    if (note != null) NoteLine(note.note, mine)
                    if (m.storyRef != null && !deleted) StoryLine(m.storyRef, mine, onlyEmoji(m.body), onOpenProfile, m.body == com.porch.app.ui.home.SUPER_HEART, storyOver(m.storyRef, m.createdAt))
                    val hasPhoto = !deleted && msg.imageUrl != null
                    val emojiOnly = !deleted && !hasPhoto && msg.audioUrl == null && onlyEmoji(m.body)
                    // double tap: your quick reaction (again to take it back), like Instagram, on every kind of message
                    val twice = { if (!deleted) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onDoubleTap() } }
                    val click = Modifier.combinedClickable(
                        // no grey flash over the bubble on every tap; the phone's little buzz says it was felt
                        interactionSource = null, indication = null,
                        onClick = { showTime = !showTime },
                        onDoubleClick = twice,
                        onLongClick = { if (!deleted) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() } },
                        onLongClickLabel = "More options",
                    )
                    val sharedPost = if (!deleted && quoted == null && !hasPhoto && msg.audioUrl == null) com.porch.app.ui.components.sharedPostId(m.body) else null
                    val sharedProfile = if (!deleted && quoted == null && !hasPhoto && msg.audioUrl == null) com.porch.app.ui.components.sharedProfileName(m.body) else null
                    val sharedGroup = if (!deleted && quoted == null && !hasPhoto && msg.audioUrl == null) remember(m.body) { com.porch.app.ui.components.sharedGroup(m.body) } else null
                    val invite = if (!deleted && !hasPhoto && msg.audioUrl == null) GameInvite.parse(m.body) else null
                    if (msg.poll != null && !deleted && pollCard != null) {
                        pollCard(click) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() }
                    } else if (msg.call != null && !deleted) {
                        com.porch.app.calls.CallLine(msg.call, mine, chatTimeLabel(m.createdAt), click)
                    } else if (msg.coins != null && !deleted) {
                        CoinCard(msg.coins, mine, coinsTo, click)
                    } else if (invite != null) {
                        // a game invitation: a card with a button that opens the game
                        val context = androidx.compose.ui.platform.LocalContext.current
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.widthIn(max = 260.dp).then(click)) {
                            Column(Modifier.padding(14.dp)) {
                                Text(invite.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text(if (mine) "You go first. They'll get your move." else "Tap Play to open the board.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                                androidx.compose.material3.Button(onClick = {
                                    com.porch.app.ui.PendingLink.open(context, android.net.Uri.parse(if (invite.id != null) "porch://game/${invite.id}" else "porch://apps/games"))
                                }, modifier = Modifier.padding(top = 10.dp).fillMaxWidth()) { Text(if (invite.id != null) "Play" else "Open Games") }
                            }
                        }
                    } else if (sharedPost != null) {
                        // a shared post: its preview card, no bubble around it
                        Box(Modifier.combinedClickable(
                            onClick = { onOpenPost(sharedPost) }, onDoubleClick = twice,
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() },
                        )) { com.porch.app.ui.components.SharedPostCard(sharedPost) }
                    } else if (sharedProfile != null) {
                        Box(Modifier.clip(RoundedCornerShape(18.dp)).combinedClickable(
                            onClickLabel = "Open profile", onClick = { onOpenProfile(sharedProfile) }, onDoubleClick = twice,
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() },
                        )) { com.porch.app.ui.components.SharedProfileCard(sharedProfile, onOpenProfile) }
                    } else if (sharedGroup != null) {
                        com.porch.app.ui.components.GroupLinkCard(sharedGroup, Modifier.width(252.dp).clip(RoundedCornerShape(18.dp)).then(click), here = m.chatId)
                    } else if (emojiOnly) {
                        // one to three emoji, big like Messenger (fewer = bigger)
                        val glyphs = remember(m.body) { com.porch.app.ui.components.EmojiImages.graphemes(m.body.trim()).filter { it.isNotBlank() } }
                        val each = when (glyphs.size) { 1 -> 56.dp; 2 -> 46.dp; 3 -> 40.dp; else -> 32.dp }
                        if (glyphs.size <= 8) Row(Modifier.clip(RoundedCornerShape(12.dp)).then(click).padding(2.dp)) {
                            glyphs.forEach { com.porch.app.ui.components.Emoji(it, each) }
                        } else Text(m.body.trim(), fontSize = 40.sp, lineHeight = 48.sp, modifier = Modifier.clip(RoundedCornerShape(12.dp)).then(click).padding(2.dp))
                    } else if (hasPhoto && m.body.isBlank() && msg.audioUrl == null && msg.additionalImageUrls.isEmpty() && Stickers.isSticker(msg.imageUrl)) {
                        // a sticker: no bubble, a fixed size
                        coil3.compose.AsyncImage(Stickers.shown(msg.imageUrl!!), "Sticker", contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier.popSent(msg.sending).size(150.dp).clip(RoundedCornerShape(12.dp)).combinedClickable(
                                interactionSource = null, indication = null,
                                // tap: see it bigger, send it too, or make it a favourite
                                onClick = { if (msg.id > 0) sticker = Stickers.nameOf(msg.imageUrl!!) else showTime = !showTime },
                                onDoubleClick = twice,
                                onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() },
                                onLongClickLabel = "More options"))
                        sticker?.let { s ->
                            com.porch.app.data.AppState.me?.id?.let { me ->
                                StickerPreview(me, s, onDismiss = { sticker = null }, onSend = onSendSticker?.let { send -> { sticker = null; send(it) } })
                            }
                        }
                    } else if (hasPhoto && m.body.isBlank() && msg.audioUrl == null) {
                        MessagePhotos(msg.photoUrls, 300.dp, Modifier.clip(shape), video = msg.video, shape = shape, going = msg.takeIf { it.id < 0 }, onStop = onDiscard,
                            onOpen = { viewing = it },
                            onTwice = twice, onOptions = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() })
                    } else Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                        // Photo with a caption: the photo stands on its own (no coloured frame round it),
                        // and the words follow in their own bubble, like Messenger. A voice note keeps both inside.
                        val photoInBubble = hasPhoto && msg.audioUrl != null
                        if (hasPhoto && !photoInBubble) {
                            MessagePhotos(msg.photoUrls, 300.dp, Modifier.padding(bottom = 3.dp).clip(RoundedCornerShape(18.dp)), video = msg.video, going = msg.takeIf { it.id < 0 }, onStop = onDiscard,
                                onOpen = { viewing = it },
                                onTwice = twice, onOptions = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() })
                        }
                        val link = remember(m.body, hasPhoto, deleted) { if (deleted || hasPhoto) null else com.porch.app.data.LinkPreviews.firstLink(m.body) }
                        val onlyLink = link != null && msg.audioUrl == null && com.porch.app.data.LinkPreviews.isOnlyLink(m.body)
                        val chatTheme = LocalChatTheme.current
                        // their bubble from the shop, or yours; a link is a card with colours of its own
                        val worn = if (deleted || onlyLink) null else com.porch.app.ui.components.bubbleOf(m.senderId, first || LocalBubbleEnds.current.above, last || LocalBubbleEnds.current.below)
                        val themed = mine && !deleted && chatTheme != null && worn == null
                        Surface(
                            color = when {
                                deleted || themed || worn != null -> Color.Transparent
                                mine -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = when {
                                deleted -> MaterialTheme.colorScheme.onSurfaceVariant
                                worn != null -> worn.words
                                themed -> Color.White
                                mine -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            border = if (deleted) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                            shape = if (worn != null) com.porch.app.ui.components.WornBubbleShape else shape,
                            modifier = (if (worn != null) Modifier.wornBubble(worn).clip(com.porch.app.ui.components.WornBubbleShape) else Modifier.clip(shape))
                                .then(if (themed) Modifier.background(chatTheme!!.brush) else Modifier)
                                .then(click),
                        ) {
                            Column(
                                (if (onlyLink) Modifier.padding(4.dp) else if (worn != null) Modifier.wornWords(worn, centre = msg.audioUrl != null) else Modifier.padding(horizontal = 13.dp, vertical = 8.dp))
                                    .then(if (photoInBubble) Modifier.width(ChatPhotoWidth) else Modifier),
                                // a short word in a bubble that can't get smaller stands in its middle
                                horizontalAlignment = if (worn != null && link == null && !photoInBubble) Alignment.CenterHorizontally else Alignment.Start,
                            ) {
                                if (deleted) {
                                    Text("Message deleted", style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic))
                                } else {
                                    if (photoInBubble) {
                                        MessagePhotos(msg.photoUrls, 260.dp,
                                            Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)),
                                            onOpen = { viewing = it },
                                            onTwice = twice, onOptions = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() }, fill = true)
                                    }
                                    if (msg.audioUrl != null) VoicePlayer(
                                        msg.audioUrl, (m.audioMs ?: 0).toLong(), LocalContentColor.current, m.audioWave, m.id, unheard = !mine && VoiceFiles.isNew(msg),
                                        onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() }, onTwice = twice,
                                    )
                                    // A message that is only a link is its card; otherwise the words, then the card.
                                    if (m.body.isNotBlank() && !onlyLink) com.porch.app.ui.components.HugLines { onLayout ->
                                        RichText(m.body, onMention = onOpenProfile, onTextLayout = onLayout, linkColor = LocalContentColor.current, mentionColor = LocalContentColor.current, chat = true, onPostLink = onOpenPost,
                                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 21.sp), shortLinks = true)
                                    }
                                    if (link != null) com.porch.app.ui.components.ChatLinkCard(link, LocalContentColor.current,
                                        onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onLongPress() }, onTwice = twice,
                                        modifier = Modifier.padding(top = if (onlyLink) 0.dp else 7.dp, bottom = if (onlyLink) 0.dp else 3.dp))
                                }
                            }
                        }
                    }
                    // Only reserve room when a reaction is actually visible.
                    if (reactionMotion.drawn || (!deleted && reactions.isNotEmpty())) {
                        Box(Modifier.reactionRoom(reactionMotion)) { ReactionChip(reactionMotion.last, onOpenReactions) }
                    }
                }
            }
        }
        viewing?.let { ref ->
            // only what was sent together: "1 of 2" (every photo of the chat is on its info page)
            val list = msg.photoUrls
            com.porch.app.ui.components.PhotoViewer(list, list.indexOf(ref), onDismiss = { viewing = null }, link = { attachmentUrl(it) })
        }
        // time on tap, and "Edited" ("Sent" and the seen pictures: see ChatFoot)
        // Didn't go: say so, with Retry and Delete, like Messenger.
        if (m.failed) Row(
            Modifier.fillMaxWidth().padding(top = 3.dp, end = 4.dp),
            horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(PorchIcons.Alert, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
            Text(" Not sent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            Text("Retry", style = MaterialTheme.typography.labelSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable(onClick = onRetry).padding(horizontal = 8.dp, vertical = 12.dp))
            Text("Delete", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable(onClick = onDiscard).padding(horizontal = 8.dp, vertical = 12.dp))
        }
        val extra = listOfNotNull(
            when {
                m.failed -> null // The failure row already explains the status.
                m.waiting -> "Waiting for internet · sends by itself"
                m.sending && slow && m.video == null -> "Sending…"
                else -> null
            },
            if (showTime) chatTimeLabel(m.createdAt) else null,
            if (m.editedAt != null && !deleted) "Edited" else null,
        )
        if (last && !deleted && !m.failed) m.expiresAtMillis?.let { LeftLine(it, mine) }
        val growth = LocalListGrowth.current
        val opened = remember { booleanArrayOf(false) }
        androidx.compose.runtime.LaunchedEffect(extra.isNotEmpty()) {
            if (opened[0]) growth.during { kotlinx.coroutines.delay(240) } else opened[0] = true
        }
        com.porch.app.ui.components.GrowIn(extra.takeIf { it.isNotEmpty() }) { lines ->
            StatusText(lines.joinToString(" · "), mine)
        }
    }
}

@Composable
private fun StatusText(words: String, mine: Boolean) = Text(
    words, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = if (mine) TextAlign.End else TextAlign.Start,
    modifier = Modifier.fillMaxWidth().padding(start = if (mine) 0.dp else 48.dp, end = 4.dp, top = 2.dp),
)

/** "Replied to your story" with a small portrait picture of the story, above the reply (like Instagram). */
@Composable
private fun StoryLine(ref: com.porch.app.data.StoryRef, mine: Boolean, reaction: Boolean, onOpenProfile: (String) -> Unit, big: Boolean = false, over: String? = null) {
    // Tapping the picture opens the story itself, while it is still up (or always, for your own).
    var open by remember { mutableStateOf<Pair<com.porch.app.data.StoryGroup, Long>?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun openStory() {
        val me = com.porch.app.data.AppState.me ?: return
        val id = ref.id ?: return com.porch.app.data.AppState.toast("This story isn't available anymore")
        if (loading) return
        loading = true
        scope.launch {
            runCatching { com.porch.app.data.Repo.storyFromReply(me.id, id) }
                .onSuccess { if (it != null) open = it else com.porch.app.data.AppState.toast("This story isn't available anymore") }
                .onFailure { com.porch.app.data.AppState.toast(com.porch.app.data.Errors.message(it)) }
            loading = false
        }
    }
    open?.let { (group, id) ->
        com.porch.app.ui.home.StoryViewer(listOf(group), 0, onOpenProfile, onClose = { open = null }, startStory = id)
    }
    Column(Modifier.padding(bottom = 4.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Text(
            when {
                big -> if (mine) "You gave their story a super heart" else "Gave your story a super heart"
                reaction && mine -> "You reacted to their story"
                reaction -> "Reacted to your story"
                mine -> "You replied to their story"
                else -> "Replied to your story"
            },
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        if (over != null) { StoryOverLine(over, loading) { openStory() }; return@Column }
        val bg = runCatching { Color(android.graphics.Color.parseColor(ref.bg ?: "#333333")) }.getOrDefault(Color.DarkGray)
        Box(
            Modifier.size(width = 92.dp, height = 150.dp).clip(RoundedCornerShape(14.dp))
                .background(if (ref.imageUrl != null) MaterialTheme.colorScheme.surfaceContainerHigh else bg)
                .then(Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)))
                .clickable(onClickLabel = "Open story") { openStory() },
            contentAlignment = Alignment.Center,
        ) {
            if (ref.imageUrl != null) coil3.compose.AsyncImage(ref.imageUrl, "Story", contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.matchParentSize())
            else Text(ref.text, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium,
                maxLines = 6, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.padding(8.dp))
            if (loading) androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
        }
    }
}

/** "Replied to your note" with the note in a soft pill, above the reply (like Instagram). */
@Composable
private fun NoteLine(note: String, mine: Boolean) {
    Column(Modifier.padding(bottom = 3.dp), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Text(if (mine) "You replied to their note" else "Replied to your note",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(16.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(note, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

/** "Replying to Nadia: see you there" shown above a reply, with a bar on the side. */
@Composable
private fun QuotedLine(q: Message, name: String?, mine: Boolean, onOpen: (() -> Unit)?) {
    val deleted = q.deletedAt != null
    val text = when {
        deleted -> "Message deleted"
        com.porch.app.ui.components.sharedPostId(q.body) != null -> "Shared a post"
        com.porch.app.ui.components.sharedProfileName(q.body) != null -> "@${com.porch.app.ui.components.sharedProfileName(q.body)}"
        com.porch.app.ui.components.sharedGroup(q.body) != null -> "Group link"
        q.body.isNotBlank() -> com.porch.app.data.MentionNames.plain(q.body, chat = true)
        q.audioUrl != null -> "Voice message"
        q.photoUrls.size > 1 -> "${q.photoUrls.size} photos"
        Stickers.isSticker(q.imageUrl) -> "Sticker"
        else -> "Photo"
    }
    // a small picture of the quoted photo, like WhatsApp
    val thumb = if (!deleted) attachmentUrl(q.imageUrl) else null
    Row(
        Modifier.padding(bottom = 2.dp).height(IntrinsicSize.Min).alpha(0.85f)
            .then(if (onOpen != null && !deleted) Modifier.clip(RoundedCornerShape(3.dp))
                .clickable(onClickLabel = "Go to the original message", role = androidx.compose.ui.semantics.Role.Button, onClick = onOpen) else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!mine) Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
        Column(Modifier.weight(1f, fill = false), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
            Text("Replied to ${name ?: "a message"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    if (q.imageUrl != null && !deleted) {
                        Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                            if (thumb != null) AsyncImage(chatPhotoModel(thumb), null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    com.porch.app.ui.components.EmojiText(text, maxLines = 2, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (mine) Box(Modifier.width(3.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp)))
    }
}

/** Little round chip under a bubble: the reactions and how many. */
@Composable
private fun ReactionChip(list: List<MessageReaction>, onClick: () -> Unit) {
    Row(
        Modifier.offset(y = (-6).dp).padding(horizontal = 6.dp)
            .background(MaterialTheme.colorScheme.background, RoundedCornerShape(50)).padding(2.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = "View message reactions", role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = if (list.size == 1) "1 reaction" else "${list.size} reactions" }
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        list.groupBy { it.emoji }.toList().sortedByDescending { it.second.size }.take(3)
            .forEach { (e, _) -> com.porch.app.ui.components.Emoji(reactionEmoji(e), 16.dp) }
        if (list.size > 1) Text(" ${list.size}", style = MaterialTheme.typography.labelSmall)
    }
}

/** What you can do with a message you're holding: react, reply, copy, edit, delete or report. */
@Composable
fun MessageSheet(
    m: Message, mine: Boolean, myEmoji: String?,
    onDismiss: () -> Unit, onReact: (String) -> Unit, onMore: () -> Unit, onReply: () -> Unit, onCopy: () -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit, onReport: () -> Unit,
    pinned: Boolean = false, onPin: (() -> Unit)? = null,
    inlineAboveKeyboard: Boolean = false,
    onForward: (() -> Unit)? = null,
    /** Opened with "More" from the reactions on the message: only the list of things to do. */
    actionsOnly: Boolean = false,
    /** The owner takes it away for everyone (migration 131); inside the read-only view also "their own". */
    onRemove: (() -> Unit)? = null,
    /** Pick this one and others, to do something with all of them. */
    onSelect: (() -> Unit)? = null,
    /** When it was sent and who has seen it. */
    onInfo: (() -> Unit)? = null,
) {
    val state = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val sheetProfileId = remember(m.id) { com.porch.app.data.AppState.me?.id }
    fun close(then: () -> Unit) {
        if (inlineAboveKeyboard) {
            onDismiss()
            then()
        } else {
            scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); then() }
        }
    }
    val content: @Composable () -> Unit = {
        // the message itself, so you see what you're acting on
        if (!actionsOnly && m.body.isNotBlank()) Text(
            m.body, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.xl, vertical = Space.sm),
        )
        // Your reactions, the one you used if it isn't among them, then + for every emoji.
        val set = com.porch.app.data.MyReactions.messageSet
        val row = if (myEmoji == null || set.any { it.first == myEmoji }) set else set + (myEmoji to com.porch.app.data.reactionEmoji(myEmoji))
        if (!actionsOnly) androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm)) {
            val cell = minOf(52.dp, maxWidth / (row.size + 1))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                row.forEachIndexed { i, (key, emoji) ->
                    val appear = remember { Animatable(0f) }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        kotlinx.coroutines.delay(40L * i)
                        appear.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow))
                    }
                    Box(
                        Modifier.size(cell).graphicsLayer { scaleX = appear.value; scaleY = appear.value }
                            .clip(CircleShape)
                            .background(if (myEmoji == key) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                            .clickable { close { onReact(key) } }
                            .semantics { this.contentDescription = com.porch.app.data.reactionName(key) },
                        contentAlignment = Alignment.Center,
                    ) { com.porch.app.ui.components.Emoji(emoji, cell * 0.66f) }
                }
                Box(
                    Modifier.size(cell).padding(cell * 0.1f).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { close(onMore) },
                    contentAlignment = Alignment.Center,
                ) { Icon(PorchIcons.Plus, "More emojis", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        Spacer(Modifier.height(Space.sm))
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(horizontal = Space.lg)) {
            Column {
                // What already stood in the bar isn't said again here: a short list, whole above the keyboard too.
                val inBar = actionsOnly && !com.porch.app.data.ViewAs.on
                if (!inBar) SheetAction(PorchIcons.Reply, "Reply") { close(onReply) }
                if (onPin != null) SheetAction(PorchIcons.Pin, if (pinned) "Unpin message" else "Pin message") { close(onPin) }
                val link = remember(m.body) { com.porch.app.data.LinkPreviews.firstLink(m.body) }
                val onlyLink = link != null && com.porch.app.data.LinkPreviews.isOnlyLink(m.body)
                if (link != null) {
                    val uri = androidx.compose.ui.platform.LocalUriHandler.current
                    SheetAction(PorchIcons.Globe, "Open link") { close { runCatching { uri.openUri(link) } } }
                }
                if (!inBar && m.body.isNotBlank()) SheetAction(PorchIcons.Copy, if (onlyLink) "Copy link" else "Copy text") { close(onCopy) }
                if (!inBar && onForward != null && m.canBeForwarded()) SheetAction(PorchIcons.Forward, "Forward") { close(onForward) }
                if (onSelect != null && canBePicked(m)) SheetAction(PorchIcons.SquareCheck, "Select messages") { close(onSelect) }
                if (onInfo != null) SheetAction(PorchIcons.Info, "Message info") { close(onInfo) }
                // Add a photo or sticker to your stickers
                val porchSticker = m.imageUrl?.let { Stickers.isSticker(it) && Stickers.isPorch(Stickers.nameOf(it)) } == true
                if (m.imageUrl != null && m.video == null && m.additionalImageUrls.isEmpty() && !porchSticker) {
                    var adding by remember(m.id) { mutableStateOf(false) }
                    val sticker = Stickers.isSticker(m.imageUrl)
                    SheetAction(PorchIcons.React,
                        if (adding) "Adding…" else if (sticker) "Save sticker" else "Make it a sticker", enabled = !adding) {
                        val profileId = sheetProfileId ?: return@SheetAction
                        adding = true
                        scope.launch {
                            com.porch.app.data.attempt { Stickers.saveFromChat(profileId, m.imageUrl!!) }
                                .onSuccess { com.porch.app.data.AppState.toast("Added to your stickers"); close {} }
                                .onFailure { com.porch.app.data.AppState.toast(stickerError(it)) }
                            adding = false
                        }
                    }
                }
                // Save a photo straight from here (also in the photo viewer)
                m.video?.let { SaveVideoRow(it) { close {} } }
                m.imageUrl?.takeIf { m.video == null && !Stickers.isSticker(it) }?.let { ref ->
                    val context = androidx.compose.ui.platform.LocalContext.current
                    var saving by remember(ref) { mutableStateOf(false) }
                    SheetAction(PorchIcons.Download,
                        if (saving) "Saving photo…" else if (m.photoUrls.size > 1) "Save first photo" else "Save photo", enabled = !saving) {
                        if (android.os.Build.VERSION.SDK_INT < 29 && androidx.core.content.ContextCompat.checkSelfPermission(context,
                                android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            com.porch.app.data.AppState.toast("Open the photo and tap Save to allow storage.")
                        } else if (!saving) {
                            val profileId = sheetProfileId
                            if (profileId != null && com.porch.app.data.AppState.me?.id == profileId) {
                                saving = true
                                scope.launch {
                                    var saved = false
                                    try {
                                        if (com.porch.app.data.AppState.me?.id != profileId) return@launch
                                        val url = chatPhotoDownloadUrl(ref, com.porch.app.data.Repo::chatLink)
                                        if (com.porch.app.data.AppState.me?.id != profileId) return@launch
                                        withContext(Dispatchers.IO) { com.porch.app.ui.components.savePhoto(context, url) }
                                        if (com.porch.app.data.AppState.me?.id != profileId) return@launch
                                        saved = true
                                        com.porch.app.data.AppState.toast("Saved to your photos")
                                        close {}
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        if (com.porch.app.data.AppState.me?.id == profileId) {
                                            com.porch.app.data.AppState.toast("Couldn't save the photo. Please try again.")
                                        }
                                    } finally {
                                        if (!saved) saving = false
                                    }
                                }
                            }
                        }
                    }
                }
                if (!inBar && mine && onRemove == null && !m.forwarded && m.body.isNotBlank() && m.poll == null && m.coins == null && m.call == null) SheetAction(PorchIcons.Edit, "Edit") { close(onEdit) }
                if (inBar && (mine || onRemove != null)) Unit
                else if (onRemove != null) SheetAction(PorchIcons.Trash, "Remove for everyone", danger = true) { close(onRemove) }
                else if (mine) SheetAction(PorchIcons.Trash, "Unsend", danger = true) { close(onDelete) }
                if (!mine) SheetAction(PorchIcons.Flag, "Report", danger = true) { close(onReport) }
            }
        }
        Spacer(Modifier.height(Space.xl))
    }
    if (inlineAboveKeyboard) com.porch.app.ui.components.KeyboardSafeChatPanel(onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState())) { content() }
    } else com.porch.app.ui.components.ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) { content() }
}

/** A video is saved as a video: this used to offer "Save photo" and kept only its cover. */
@Composable
private fun SaveVideoRow(video: com.porch.app.data.VideoRef, onPressed: () -> Unit) {
    if (!com.porch.app.ui.components.VideoSave.can(video)) return
    val save = com.porch.app.ui.components.rememberVideoSave(video)
    val going = video.name in com.porch.app.ui.components.VideoSave.far
    SheetAction(PorchIcons.Download, if (going) "Saving video…" else "Save video", enabled = !going) {
        save()
        if (android.os.Build.VERSION.SDK_INT >= 29) onPressed()   // before that the phone may ask first, and this has to hear the answer
    }
}

@Composable
fun SheetAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, danger: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = Space.lg, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = color, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
    }
}

/**
 * How a reply to a note is written in a message: a first line naming the note, then the reply.
 * Older versions wrote `Re your note "…": …`; both are understood.
 */
object NoteReply {
    class Parts(val note: String, val reply: String)
    private val NEW = Regex("^Replied to your note: \u201c([\\s\\S]*?)\u201d\n([\\s\\S]+)$")
    private val OLD = Regex("^Re your note \"([\\s\\S]*?)\": ([\\s\\S]+)$")

    fun write(note: String, reply: String) = "Replied to your note: \u201c${note.trim()}\u201d\n${reply.trim()}"

    fun parse(body: String?): Parts? {
        if (body == null) return null
        val g = (NEW.matchEntire(body) ?: OLD.matchEntire(body))?.groupValues ?: return null
        return Parts(g[1], g[2])
    }
}

/**
 * Each chat photo's shape (width ÷ height), remembered on the phone, so a photo takes its
 * real size from the first frame instead of popping open and pushing the chat around.
 */
object PhotoShapes {
    private val known = java.util.concurrent.ConcurrentHashMap<String, Float>()
    private val prefs get() = runCatching { com.porch.app.PorchApp.instance.getSharedPreferences("porch_photo_shapes", 0) }.getOrNull()
    private fun key(url: String) = url.substringBefore('?').hashCode().toString()

    fun of(url: String): Float? = known[url] ?: prefs?.getFloat(key(url), 0f)?.takeIf { it > 0f }?.also { known[url] = it }

    fun remember(url: String, ratio: Float) {
        if (ratio <= 0f || ratio.isNaN() || known[url] == ratio) return
        known[url] = ratio
        prefs?.edit()?.putFloat(key(url), ratio)?.apply()
    }
}

/** A video you sent that is still being made small or sent: its cover with a circle that fills up. */
@Composable
internal fun SendingVideo(m: Message, video: com.porch.app.data.VideoRef, onStop: () -> Unit, picture: @Composable () -> Unit) = Box(contentAlignment = Alignment.Center) {
    val far = com.porch.app.data.Outbox.far[m.id] ?: 0f
    picture()
    if (m.sending) com.porch.app.ui.components.SendingSign(far, onStop)
    val words = com.porch.app.data.Videos.clock(video.seconds) + if (m.sending) "  ·  ${(far * 100).toInt()}%" else ""
    Text(words, color = Color.White, fontSize = 12.sp, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape).padding(horizontal = 9.dp, vertical = 4.dp))
}

// Keep a captioned bubble's content width aligned with its photo.
private val ChatPhotoWidth = 228.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessagePhotos(
    photos: List<String>,
    maxHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier,
    onOpen: (String) -> Unit,
    onTwice: () -> Unit,
    onOptions: () -> Unit,
    fill: Boolean = false,
    video: com.porch.app.data.VideoRef? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(18.dp),
    going: Message? = null,   // a video still on its way
    onStop: () -> Unit = {},
) {
    if (video != null && going != null) return SendingVideo(going, video, onStop) { ChatPhoto(photos.first(), maxHeight, modifier, shapeKey = photos.first()) }
    if (video != null) {
        val url = attachmentUrl(photos.first())
        com.porch.app.ui.components.VideoCard(video, cover = url, shape = shape) { open ->
            ChatPhoto(url, maxHeight, modifier.combinedClickable(onClick = open, onDoubleClick = onTwice, onLongClick = onOptions, onLongClickLabel = "More options"), shapeKey = photos.first())
        }
        return
    }
    if (photos.size == 1) {
        val url = attachmentUrl(photos.first())
        ChatPhoto(url, maxHeight, modifier.combinedClickable(
            onClick = { if (url != null) onOpen(photos.first()) }, onDoubleClick = onTwice, onLongClick = onOptions, onLongClickLabel = "More options",
        ), shapeKey = photos.first(), fill = fill)
        return
    }
    Column(modifier.width(ChatPhotoWidth), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        photos.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                pair.forEachIndexed { column, ref ->
                    androidx.compose.runtime.key(ref) {
                        val url = attachmentUrl(ref)
                        AsyncImage(
                            chatPhotoModel(url, ref), "Photo ${row * 2 + column + 1}", contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).height(108.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .combinedClickable(
                                    onClick = { if (url != null) onOpen(ref) }, onDoubleClick = onTwice, onLongClick = onOptions,
                                    onClickLabel = "View photo", onLongClickLabel = "More options",
                                ),
                        )
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Unlike a feed entrance, a photo remount on scroll should not replay a fade. */
@Composable
private fun chatPhotoModel(url: String?, ref: String? = null): ImageRequest? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context, url, ref) {
        // No private link yet: show the copy saved on the phone, if there is one.
        val data = url ?: ref?.takeIf { it.startsWith("chat-media/") }?.let { ChatPhotoCache.SAVED_ONLY + it } ?: return@remember null
        ImageRequest.Builder(context).data(data).crossfade(false)
            .placeholderMemoryCacheKey(ChatPhotoCache.key(data, com.porch.app.data.AppState.me?.id))
            .apply { if (url == null) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }
            .build()
    }
}

/** How big a photo of this shape (width / height) is in a chat: a tall one is narrower, never with empty bars beside it. */
internal fun chatPhotoSize(ratio: Float, maxHeight: Float, fill: Boolean = false, width: Float = 228f): Pair<Float, Float> {
    val shape = ratio.coerceIn(if (fill) width / maxHeight else 0.4f, 2.6f)   // beyond that a little is cut off; the whole photo opens on a tap
    return if (width / shape <= maxHeight) width to width / shape else maxHeight * shape to maxHeight
}

/** One photo in a chat, in its own shape. [fill]: always the full width, for a bubble that holds something else too. */
@Composable
fun ChatPhoto(url: String?, maxHeight: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, shapeKey: String? = url, fill: Boolean = false) {
    // Square only until the photo is here, then its real shape: no grey bars, nothing cut off.
    // The chat is laid out from the bottom, so the newer messages below stay where they are.
    var ratio by remember(shapeKey) { mutableStateOf(shapeKey?.let(PhotoShapes::of) ?: 1f) }
    val (wide, high) = chatPhotoSize(ratio, maxHeight.value, fill, ChatPhotoWidth.value)
    val frame = modifier.width(wide.dp).aspectRatio(wide / high)
        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    // Keep the photo bubble on screen even while the private URL is being fetched.
    var loaded by remember(shapeKey) { mutableStateOf(false) }
    var failed by remember(shapeKey) { mutableStateOf(false) }
    var tries by remember(shapeKey) { mutableStateOf(0) }
    Box(frame, contentAlignment = Alignment.Center) {
    androidx.compose.runtime.key(tries) { AsyncImage(
        chatPhotoModel(url, shapeKey), "Photo", contentScale = ContentScale.Crop,
        onError = { if (url != null && !loaded) failed = true },
        onSuccess = { s ->
            loaded = true; failed = false
            val size = s.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) {
                val r = size.width / size.height
                ratio = r
                shapeKey?.let { PhotoShapes.remember(it, r) }
            }
        },
        modifier = Modifier.matchParentSize(),
    ) }
    if (failed) IconButton(onClick = { failed = false; tries++ }) {
        Icon(PorchIcons.Refresh, "Photo didn't load. Try again", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }   // while it loads only its quiet place: a turning circle on every photo was annoying (the owner's wish, 1 Jan 2027)
    }
}

/** "🎮 Let's play Tic-tac-toe! [game:<id>]" (update 072), or an older invitation without the game in it. */
data class GameInvite(val text: String, val id: String?) {
    companion object {
        private val withId = Regex("""^((?:🎮|🎲)[^\n]*?)\s*\[game:([0-9a-f-]{36})\]\s*$""")
        fun parse(body: String?): GameInvite? {
            val b = body?.trim() ?: return null
            if (!b.startsWith("🎮") && !b.startsWith("🎲")) return null
            withId.matchEntire(b)?.let { return GameInvite(it.groupValues[1].trim(), it.groupValues[2]) }
            if (b.endsWith("Open Apps → Games to make your move.")) return GameInvite(b.removeSuffix("Open Apps → Games to make your move.").trim(), null)
            return null
        }
    }
}

/** Porch coins sent in this chat: how many, who got them (in a group) and the note. */
@Composable
private fun CoinCard(coins: com.porch.app.data.ChatCoins, mine: Boolean, to: String?, click: Modifier) {
    val gold = com.porch.app.ui.apps.CoinGold
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, gold.copy(alpha = 0.45f)), modifier = Modifier.widthIn(min = 170.dp, max = 260.dp).clip(RoundedCornerShape(20.dp)).then(click)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.porch.app.ui.apps.CoinMark(40.dp)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(if (to != null) (if (mine) "You sent $to" else "Sent $to") else if (mine) "You sent" else "Sent you", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(coins.amount)} ${if (coins.amount == 1L) "coin" else "coins"}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            if (coins.note.isNotBlank()) Text(coins.note, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
