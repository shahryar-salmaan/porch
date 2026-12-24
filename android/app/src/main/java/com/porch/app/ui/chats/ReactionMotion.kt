package com.porch.app.ui.chats

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.data.MessageReaction
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A message in the chat that is growing or shrinking bit by bit. While one is, the messages above it follow it directly:
 * the list's own slide would run behind and let bubbles overlap.
 */
class ListGrowth {
    private var count by mutableIntStateOf(0)
    val busy get() = count > 0
    suspend fun during(block: suspend () -> Unit) { count++; try { block() } finally { count-- } }
}
val LocalListGrowth = staticCompositionLocalOf { ListGrowth() }

/** The room a reaction takes under its bubble (the chip itself reaches a little over the bubble's edge). */
internal val REACTION_ROOM = 20.dp

/**
 * The reactions under a bubble, coming and going like in Messenger: the heart pops up on the bubble at once, and the bubble
 * and everything above it glide up together to make room.
 */
internal class ReactionMotion(shown: Boolean) {
    internal val room = Animatable(if (shown) 1f else 0f)
    internal val pop = Animatable(if (shown) 1f else 0f)
    /** Still drawn: there are reactions, or the last one is on its way out. */
    var drawn by mutableStateOf(shown)
        internal set
    /** What to draw while the last one leaves. */
    internal var last: List<MessageReaction> = emptyList()

    /** How far up the sender's picture goes, so it stays beside the bubble. */
    fun lift(room: Dp) = room * this.room.value

    internal suspend fun go(shown: Boolean, animate: Boolean, growth: ListGrowth) {
        val to = if (shown) 1f else 0f
        if (shown) drawn = true
        if (!animate) { room.snapTo(to); pop.snapTo(to) }
        else if (room.value != to || pop.value != to) growth.during {
            coroutineScope {
                launch { room.animateTo(to, tween(200, easing = LinearOutSlowInEasing)) }
                launch { if (shown) pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 900f)) else pop.animateTo(0f, tween(110)) }
            }
        }
        if (!shown) drawn = false
    }
}

@Composable
internal fun rememberReactionMotion(reactions: List<MessageReaction>, animate: Boolean): ReactionMotion {
    val shown = reactions.isNotEmpty()
    val motion = remember { ReactionMotion(shown) }
    if (shown) motion.last = reactions
    val growth = LocalListGrowth.current
    LaunchedEffect(shown) { motion.go(shown, animate, growth) }
    return motion
}

/** Takes only as much height as there is room so far, without cutting anything off, and pops the chip up. */
internal fun Modifier.reactionRoom(motion: ReactionMotion) = layout { measurable, limits ->
    val chip = measurable.measure(limits)
    layout(chip.width, (REACTION_ROOM.toPx() * motion.room.value).roundToInt()) { chip.place(0, 0) }
}.graphicsLayer {
    val s = motion.pop.value
    scaleX = 0.4f + 0.6f * s; scaleY = 0.4f + 0.6f * s
    alpha = (s * 2.5f).coerceIn(0f, 1f)
    transformOrigin = TransformOrigin(0.5f, 0.3f)
}
