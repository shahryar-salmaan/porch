package com.porch.app.ui.chats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.porch.app.data.ChatMember
import com.porch.app.ui.components.Avatar

/*
 * Nothing here ever takes room between two messages: "Sent" and the seen pictures live in one line at the very
 * bottom of the chat that is always there, or in the margin beside an older message. They used to have lines of
 * their own, and the whole chat hopped down and up each time one came or went.
 */

/** The line at the bottom of the chat: Sent, Delivered, or the pictures of who has read the newest message. */
internal val STATUS_LINE = 18.dp
/** Your messages end this much earlier, which with the list's own margin leaves room for a seen picture beside them. */
internal val SEEN_MARGIN = 2.dp
private val INTO_MARGIN = 9.dp
/** How long a new message, the ones above it and the seen pictures move: all together. */
internal const val CHAT_MOVE_MS = 180

/** Where each reader's little picture is on screen, so it can glide to the next message they read instead of popping up there. */
internal class SeenPlaces {
    private class Place(var at: Offset, var row: Any, var goneAt: Long?)
    private val places = HashMap<String, Place>()

    /** Where [reader]'s picture was a moment ago, or null when it wasn't on screen. */
    fun before(reader: String, row: Any, now: Long): Offset? =
        places[reader]?.takeIf { it.row !== row && (it.goneAt == null || now - it.goneAt!! < 120) }?.at

    fun put(reader: String, row: Any, at: Offset) {
        val p = places[reader]
        if (p == null) places[reader] = Place(at, row, null) else { p.at = at; p.row = row; p.goneAt = null }
    }
    /** Follows scrolling; the picture that took over isn't disturbed by the one that left. */
    fun follow(reader: String, row: Any, at: Offset) { places[reader]?.takeIf { it.row === row }?.at = at }
    fun gone(reader: String, row: Any, now: Long) { places[reader]?.takeIf { it.row === row }?.goneAt = now }
}

/** The bottom of the chat: who has read the newest message (or Sent/Delivered) on the right, the typing dots on the left. */
@Composable
internal fun ChatFoot(status: String?, readers: List<ChatMember>, places: SeenPlaces, move: Boolean, nameOf: (String?) -> String?, typing: (@Composable () -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().heightIn(min = STATUS_LINE)) {
        typing?.invoke()
        if (readers.isNotEmpty()) SeenBy(readers, places, move, nameOf = nameOf, modifier = Modifier.align(Alignment.TopEnd).padding(top = 1.dp))
        else AnimatedContent(status.orEmpty(), Modifier.align(Alignment.TopEnd), label = "status", contentAlignment = Alignment.TopEnd,
            transitionSpec = { (fadeIn(tween(120, delayMillis = 60)) togetherWith fadeOut(tween(60))) using null }) {
            Text(it, Modifier.padding(top = 1.dp, end = SEEN_MARGIN + 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The small pictures of the people who have read up to here, in the right margin. [move]: the chat is open and still, so changes glide.
 *  [beside] an older message they stand on top of each other, so they never cover it. */
@Composable
internal fun SeenBy(readers: List<ChatMember>, places: SeenPlaces, move: Boolean, modifier: Modifier = Modifier, beside: Boolean = false, nameOf: (String?) -> String?) {
    val said = modifier.offset(x = if (beside) INTO_MARGIN + 1.dp else INTO_MARGIN)
        .semantics(mergeDescendants = true) { contentDescription = "Seen by " + readers.joinToString { nameOf(it.profileId) ?: "someone" } }
    val pictures: @Composable (Int) -> Unit = { most ->
        readers.take(most).forEach { r ->
            key(r.profileId) {
                Avatar(r.profile?.avatarUrl, nameOf(r.profileId) ?: r.profile?.displayName ?: "?", if (beside) 12.dp else 14.dp,
                    Modifier.glideFrom(places, r.profileId, move).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape))
            }
        }
    }
    if (beside) Column(said, verticalArrangement = Arrangement.spacedBy((-4).dp)) { pictures(3) }
    else Row(said, horizontalArrangement = Arrangement.spacedBy(2.dp)) { pictures(6) }
}

/** A new message comes up from below, by its own height, at the same pace as the ones above it make room: they never cross. */
@Composable
internal fun Modifier.riseIn(on: Boolean): Modifier {
    val left = remember { Animatable(if (on) 1f else 0f) }
    LaunchedEffect(Unit) { if (left.value > 0f) left.animateTo(0f, tween(CHAT_MOVE_MS, easing = FastOutSlowInEasing)) }
    return graphicsLayer { translationY = size.height * left.value }
}

@Composable
private fun Modifier.glideFrom(places: SeenPlaces, reader: String, move: Boolean): Modifier {
    val row = remember { Any() }
    val left = remember { Animatable(if (move) 1f else 0f) }   // how much of the way is still to go
    var way by remember { mutableStateOf<Offset?>(null) }      // from here to where it was; null until it has a place
    var wasSeen by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { places.gone(reader, row, android.os.SystemClock.uptimeMillis()) } }
    LaunchedEffect(Unit) { if (left.value > 0f) left.animateTo(0f, tween(CHAT_MOVE_MS, easing = FastOutSlowInEasing)) }
    return this
        .onPlaced {
            if (way == null) {
                val here = it.positionInRoot()
                val from = if (move) places.before(reader, row, android.os.SystemClock.uptimeMillis()) else null
                wasSeen = from != null
                way = from?.minus(here) ?: Offset.Zero
                places.put(reader, row, here)
            }
        }
        .onGloballyPositioned { places.follow(reader, row, it.positionInRoot()) }
        .graphicsLayer {
            val w = way
            // on the way: solid. Not seen anywhere before: it fades in where it belongs.
            alpha = if (w == null) (if (move) 0f else 1f) else if (wasSeen) 1f else 1f - left.value
            if (w != null) { translationX = w.x * left.value; translationY = w.y * left.value }
        }
}
