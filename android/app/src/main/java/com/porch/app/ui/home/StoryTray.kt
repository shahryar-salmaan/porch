package com.porch.app.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.data.AppState
import com.porch.app.data.Repo
import com.porch.app.data.StoryGroup
import com.porch.app.data.attempt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The stories in your row on Home, shared with the chats: the circle round someone's picture there comes from what
 * was loaded anyway. Asked again only when it is a few minutes old, or after you watched one.
 */
internal object StoryTray {
    private const val FRESH_MS = 3 * 60_000L
    private var kept by mutableStateOf<Pair<String, List<StoryGroup>>?>(null)
    private var at = 0L
    private val turn = Mutex()   // two screens asking together: the second finds what the first got

    fun keep(me: String, groups: List<StoryGroup>, now: Long = System.currentTimeMillis()) { kept = me to groups; at = now }
    /** What was loaded for this profile, or null. */
    fun all(me: String?): List<StoryGroup>? = kept?.takeIf { it.first == me }?.second
    /** Someone's stories. Never your own: a chat with yourself has no circle. */
    fun of(me: String?, other: String?): StoryGroup? = if (other == null || other == me) null else all(me)?.firstOrNull { it.profile.id == other }
    fun stale(me: String, now: Long = System.currentTimeMillis()) = kept?.first != me || now - at !in 0..FRESH_MS

    suspend fun load(me: String, evenIfFresh: Boolean = false) {
        turn.withLock { if (evenIfFresh || stale(me)) attempt { Repo.storyGroups(me) }.onSuccess { keep(me, it) } }
    }
}

/** Coming to a screen with chats: the circles are asked for again when they are old. */
@Composable
internal fun KeepStories() {
    val me = AppState.me?.id ?: return
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(me, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { StoryTray.load(me) }
    }
}

/** The story circle round a picture of [size], drawn outside it: the picture keeps its size and nothing beside it moves. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.storyCircle(g: StoryGroup?, size: Dp, onHold: (() -> Unit)? = null, onOpen: () -> Unit): Modifier {
    if (g == null) return this
    val brush = when { g.unseenClose -> SolidColor(CloseRing); g.unseen -> UnseenRing; else -> SolidColor(MaterialTheme.colorScheme.outlineVariant) }
    val thick = if (!g.unseen) 1.5.dp else if (size < 44.dp) 2.dp else 2.5.dp
    val gap = if (size < 44.dp) 1.5.dp else 2.dp
    return drawBehind { drawCircle(brush, radius = this.size.minDimension / 2 + gap.toPx() + thick.toPx() / 2, style = Stroke(thick.toPx())) }
        .combinedClickable(interactionSource = null, indication = ripple(bounded = false, radius = size / 2 + 4.dp), onClickLabel = "Open ${g.profile.displayName}'s story",
            onLongClick = onHold, onClick = onOpen)
}
