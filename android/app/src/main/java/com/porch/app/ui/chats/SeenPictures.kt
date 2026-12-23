package com.porch.app.ui.chats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

/** The line under your newest message: Sent, Delivered, or the pictures of who has seen it. Always as tall, so going from one to the next moves nothing. */
internal val STATUS_LINE = 18.dp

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

/** The small pictures of the people who have read up to here. [move]: the chat is open and still, so changes glide. */
@Composable
internal fun SeenBy(readers: List<ChatMember>, places: SeenPlaces, move: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), nameOf: (String?) -> String?) {
    Row(
        modifier.padding(end = 4.dp, top = STATUS_LINE - 16.dp)
            .semantics(mergeDescendants = true) { contentDescription = "Seen by " + readers.joinToString { nameOf(it.profileId) ?: "someone" } },
        horizontalArrangement = Arrangement.spacedBy(2.dp, androidx.compose.ui.Alignment.End),
    ) {
        readers.take(6).forEach { r ->
            key(r.profileId) {
                Avatar(r.profile?.avatarUrl, nameOf(r.profileId) ?: r.profile?.displayName ?: "?", 16.dp,
                    Modifier.glideFrom(places, r.profileId, move).border(1.dp, MaterialTheme.colorScheme.surface, CircleShape))
            }
        }
    }
}

@Composable
private fun Modifier.glideFrom(places: SeenPlaces, reader: String, move: Boolean): Modifier {
    val row = remember { Any() }
    val left = remember { Animatable(if (move) 1f else 0f) }   // how much of the way is still to go
    var way by remember { mutableStateOf<Offset?>(null) }      // from here to where it was; null until it has a place
    var wasSeen by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { places.gone(reader, row, android.os.SystemClock.uptimeMillis()) } }
    LaunchedEffect(Unit) { if (left.value > 0f) left.animateTo(0f, tween(240, easing = FastOutSlowInEasing)) }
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
