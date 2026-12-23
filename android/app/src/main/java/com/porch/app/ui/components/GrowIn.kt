package com.porch.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * A line or box that comes and goes between others: it only grows and shrinks in height, so nothing slides sideways.
 * Shown while [value] isn't null. While closing it still draws the last value, so the words don't vanish first.
 */
@Composable
fun <T : Any> GrowIn(value: T?, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    val last = remember { arrayOfNulls<Any>(1) }
    if (value != null) last[0] = value
    AnimatedVisibility(
        value != null, modifier,
        enter = expandVertically(tween(200, easing = FastOutSlowInEasing), expandFrom = Alignment.Top) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top) + fadeOut(tween(120)),
    ) {
        @Suppress("UNCHECKED_CAST")
        (last[0] as T?)?.let { content(it) }
    }
}

/** The same, for something that is only on or off. */
@Composable
fun GrowIn(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    GrowIn(if (visible) Unit else null, modifier) { content() }
