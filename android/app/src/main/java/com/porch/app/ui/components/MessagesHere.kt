package com.porch.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.porch.app.data.AppState

/** Room for a chat's message box under a short message. */
internal val ABOVE_BOX = 80.dp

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
 * [above]: at the bottom instead, this far up (in a chat: above the message box, not over the person's name).
 */
@Composable
internal fun MessagesHere(on: Boolean = true, above: androidx.compose.ui.unit.Dp? = null) {
    val inUse = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)
    if (!on || !inUse) return
    val place = remember { Any() }
    val at = remember { MessageShown() }
    DisposableEffect(place) {
        MessagePlaces.add(place)
        // closed while a message was still up ("Added to your story"): whatever is on screen now shows it on
        onDispose { MessagePlaces.remove(place); if (at.shows) at.now?.let { if (it.label.isEmpty()) AppState.toast(it.text) else AppState.toast(it.text, it.label, it.onAction) } }
    }
    LaunchedEffect(place) { at.listen { MessagePlaces.isLast(place) } }
    Box(if (above == null) Modifier.fillMaxWidth().zIndex(20f).statusBarsPadding()
        else Modifier.fillMaxSize().zIndex(20f).navigationBarsPadding().imePadding().padding(bottom = above),
        contentAlignment = if (above == null) Alignment.TopCenter else Alignment.BottomCenter) { MessageMoves(at, fromTop = above == null) }
}
