package com.porch.app.ui.chats

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.StoryGroup
import com.porch.app.ui.home.KeepStories
import com.porch.app.ui.home.StoryPlaces
import com.porch.app.ui.home.StoryTray
import com.porch.app.ui.home.StoryViewer
import com.porch.app.ui.home.storyCircle
import kotlinx.coroutines.launch

/**
 * The story circles round people's pictures in the chats list and at the top of a chat (the owner's wish). A tap on
 * the picture opens the story, holding it does what holding the chat does. The same stories as on Home: people you follow.
 */
class ChatStories internal constructor(private val me: String?) {
    internal val places = StoryPlaces()
    internal var open by mutableStateOf<StoryGroup?>(null)
    internal fun of(other: String?): StoryGroup? = StoryTray.of(me, other)
    @Composable
    internal fun circle(g: StoryGroup, size: Dp, onHold: (() -> Unit)? = null): Modifier =
        places.of(g.profile.id).storyCircle(g, size, onHold) { open = g }
}

@Composable
internal fun rememberChatStories(onOpenProfile: (String) -> Unit): ChatStories {
    val me = AppState.me?.id
    val stories = remember(me) { ChatStories(me) }
    val scope = rememberCoroutineScope()
    KeepStories()
    stories.open?.let { g ->
        StoryViewer(listOf(g), 0, onOpenProfile, onClose = {
            stories.open = null
            if (me != null) scope.launch { StoryTray.load(me, evenIfFresh = true) }
        }, places = stories.places)
    }
    return stories
}

/**
 * A reply to a story keeps showing it, until it is over: its picture is deleted after a day (database update 144), and
 * what stayed was a large empty box. Then one small line is enough. Null while it still shows; else its words, "" when
 * it had none. [sent]: when the reply was sent. The website does the same (storyRefs.js).
 */
internal fun storyOver(ref: com.porch.app.data.StoryRef?, sent: String?, now: java.time.Instant = java.time.Instant.now()): String? {
    if (ref == null || ref.imageUrl != null) return null
    val at = com.porch.app.data.parseInstant(sent) ?: return null
    if (at.plusSeconds(86_400).isAfter(now)) return null
    return ref.text.trim().takeIf { it != "Story" }.orEmpty()   // "Story" is what the server writes when there were no words
}

@Composable
internal fun StoryOverLine(words: String, loading: Boolean, onOpen: () -> Unit) {
    val quiet = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
    val round = androidx.compose.foundation.shape.RoundedCornerShape(50)
    androidx.compose.foundation.layout.Row(
        Modifier.widthIn(max = 240.dp).clip(round).border(1.dp, androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant, round)
            .clickable(onClickLabel = "Open story", onClick = onOpen).padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        if (loading) androidx.compose.material3.CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = quiet)
        else androidx.compose.material3.Icon(com.porch.app.ui.components.PorchIcons.Clock, null, Modifier.size(14.dp), tint = quiet)
        com.porch.app.ui.components.Text(words.ifEmpty { "The story is over" }, Modifier.padding(start = 6.dp), color = quiet, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = androidx.compose.material3.MaterialTheme.typography.labelMedium)
    }
}
