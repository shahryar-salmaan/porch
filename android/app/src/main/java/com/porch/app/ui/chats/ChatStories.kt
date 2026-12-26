package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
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
