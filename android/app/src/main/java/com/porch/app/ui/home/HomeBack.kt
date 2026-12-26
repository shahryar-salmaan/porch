package com.porch.app.ui.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** How long the second press counts: a little longer than the note is on screen. */
internal const val LEAVE_WAIT = 2500L

/**
 * The back button on Home, as people know it from Facebook. Further down: to the top, with new posts. At the top it says
 * "Tap back again to exit", and only a second press soon after leaves Porch.
 * [here] must be false as soon as anything is open over Home, or its back button would move the feed instead.
 */
@Composable
internal fun HomeBack(here: Boolean, atTop: Boolean, onTop: () -> Unit) {
    val context = LocalContext.current
    val note = remember(context) { Toast.makeText(context, "Tap back again to exit", Toast.LENGTH_SHORT) }
    val toTop by rememberUpdatedState(onTop)
    var leaving by remember { mutableStateOf(false) }
    // scrolled on or opened something meanwhile: the first press is forgotten
    LaunchedEffect(leaving, here, atTop) {
        if (!leaving) return@LaunchedEffect
        if (here && atTop) kotlinx.coroutines.delay(LEAVE_WAIT)
        leaving = false
        note.cancel()
    }
    // while "leaving" nothing is caught here, so Android closes the app its own way
    BackHandler(enabled = here && !(atTop && leaving)) {
        if (atTop) { leaving = true; note.show() } else toTop()
    }
}
