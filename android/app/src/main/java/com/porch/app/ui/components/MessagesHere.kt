package com.porch.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.porch.app.data.AppState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The whole-screen things that show Porch's short messages themselves; the one opened last does it. */
internal object MessagePlaces {
    private val open = mutableListOf<Any>()
    fun add(place: Any) { open.remove(place); open.add(place) }
    fun remove(place: Any) { open.remove(place) }
    fun isLast(place: Any) = open.lastOrNull() === place
    /** Nothing lies over the main screen: it shows them at its bottom, as always. */
    val none get() = open.isEmpty()
}

/**
 * Porch's short messages ("Couldn't send...") for things that cover the whole screen. The main screen shows them too, but
 * underneath: a story that couldn't be shared said nothing at all (26 Dec 2026). Put it in every whole-screen dialog.
 */
@Composable
internal fun MessagesHere(on: Boolean = true) {
    val inUse = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)
    if (!on || !inUse) return
    val place = remember { Any() }
    var text by remember { mutableStateOf("") }
    var shows by remember { mutableStateOf(false) }
    DisposableEffect(place) {
        MessagePlaces.add(place)
        // closed while a message was still up ("Added to your story"): whatever is on screen now shows it on
        onDispose { MessagePlaces.remove(place); if (shows) AppState.toast(text) }
    }
    LaunchedEffect(place) {
        AppState.messages.collectLatest {
            if (!MessagePlaces.isLast(place)) return@collectLatest
            text = it; shows = true
            delay(if (it.length > 60) 6000 else 4000)
            shows = false
        }
    }
    Box(Modifier.fillMaxWidth().zIndex(20f).statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.TopCenter) {
        AnimatedVisibility(shows, enter = fadeIn() + slideInVertically { -it }, exit = fadeOut() + slideOutVertically { -it }) {
            Surface(Modifier.widthIn(max = 480.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 6.dp) {
                Text(text, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
