package com.porch.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import com.porch.app.PorchApp
import com.porch.app.data.Connectivity
import com.porch.app.data.DeviceSettings
import kotlinx.coroutines.delay

/**
 * Videos on posts that play by themselves: without sound, one at a time, only the one nearest the middle of the screen,
 * and only once you have stopped there for a moment. The website does the same (`src/lib/autoPlay.js`): change both.
 */
object AutoPlay {
    /** Where a video stands: the part you can see, and how tall it is in all. */
    data class Place(val top: Float, val bottom: Float, val tall: Float)

    /** [choice]: always, wifi or never. Data saver on mobile data always wins. */
    fun may(choice: String, mobileData: Boolean, saver: Boolean): Boolean = when (choice) {
        "always" -> !(saver && mobileData)
        "wifi" -> !mobileData
        else -> false
    }

    /** The one to play: at least 60% in sight (or filling most of the [screen]), then the nearest to the middle. */
    fun <K> pick(places: Map<K, Place>, screen: Float): K? = places.filterValues { p ->
        val seen = p.bottom - p.top
        seen > 0 && p.tall > 0 && (seen >= p.tall * 0.6f || seen >= screen * 0.6f)
    }.minByOrNull { (_, p) -> kotlin.math.abs((p.top + p.bottom) / 2 - screen / 2) }?.key

    internal val places = mutableStateMapOf<Any, Place>()
    internal var chosen by mutableStateOf<Any?>(null)
    /** A post's comments are open and the post is still in sight above them: its video goes on. */
    internal var above by mutableStateOf(false)
}

/** Whether this card's turn has come. [spot] goes on the card. */
internal class Turn(val now: Boolean, val spot: Modifier)

@Composable
internal fun autoPlayTurn(): Turn {
    val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings(autoPlay = "never"))
    val mobile by Connectivity.metered.collectAsState()
    // something lies over the feed (a story, a sheet, the phone's own panel): wait
    val inFront = LocalWindowInfo.current.isWindowFocused || AutoPlay.above
    if (!AutoPlay.may(settings.autoPlay, mobile, settings.dataSaver)) return Turn(false, Modifier)
    val me = remember { Any() }
    val screen = LocalView.current.height.toFloat()
    DisposableEffect(me) { onDispose { AutoPlay.places.remove(me); if (AutoPlay.chosen === me) AutoPlay.chosen = null } }
    val best = AutoPlay.pick(AutoPlay.places, screen) === me
    LaunchedEffect(best) {
        if (best) { delay(350); AutoPlay.chosen = me }          // rushing past starts nothing
        else if (AutoPlay.chosen === me) AutoPlay.chosen = null
    }
    return Turn(best && inFront && AutoPlay.chosen === me, Modifier.onGloballyPositioned {
        val seen = it.boundsInWindow()
        AutoPlay.places[me] = AutoPlay.Place(seen.top, if (seen.width > 0) seen.bottom else seen.top, it.size.height.toFloat())
    })
}
