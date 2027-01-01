package com.porch.app.ui.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.BuildConfig

/*
 * Small pieces of motion and touch feedback used across the app, so every
 * screen feels the same: things shrink a little under your finger, and a heart
 * jumps when you tap it ([ReactionHeart]).
 */

/** How much to shrink a button while it is pressed, like a real button. */
@Composable
fun pressedScale(source: MutableInteractionSource, pressed: Float = 0.92f): Float {
    val isPressed by source.collectIsPressedAsState()
    // nothing to animate until the first touch: a long list has hundreds of buttons nobody presses
    val touched = remember { booleanArrayOf(false) }
    if (isPressed) touched[0] = true
    if (!touched[0]) return 1f
    val anim = remember { Animatable(1f) }
    LaunchedEffect(isPressed) {
        anim.animateTo(if (isPressed) pressed else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
    }
    return anim.value
}

/** 1234 -> 1.2K, 2500000 -> 2.5M */
fun compactCount(n: Long): String = when {
    n < 1000 -> "$n"
    n < 1_000_000 -> trimZero(n / 1000.0) + "K"
    else -> trimZero(n / 1_000_000.0) + "M"
}
private fun trimZero(d: Double): String {
    val s = if (d < 10) String.format(java.util.Locale.US, "%.1f", d) else "${d.toLong()}"
    return s.removeSuffix(".0")
}

/** How big the heart is, [ms] after the tap: starts small, grows past its size, rests a moment and settles. The same steps are in styles.css (heart-in). */
internal val HeartSteps = listOf(0 to 0.3f, 168 to 1.24f, 218 to 1.24f, 320 to 0.94f, 420 to 1f)

/**
 * Your reaction on a post, a comment or in a notification: the empty heart, the red one, or the emoji you chose. It jumps when
 * it changes, never when a list shows it for the first time.
 */
@Composable
fun ReactionHeart(reaction: String?, size: androidx.compose.ui.unit.Dp = 22.dp, tint: Color = LocalContentColor.current, says: String? = null) {
    val grow = remember { Animatable(1f) }
    val seen = remember { arrayOf(reaction) }
    LaunchedEffect(reaction) {
        if (seen[0] == reaction) return@LaunchedEffect
        seen[0] = reaction
        if (reaction == null) { grow.snapTo(0.7f); grow.animateTo(1f, tween(200)) }
        else { grow.snapTo(HeartSteps.first().second); grow.animateTo(1f, androidx.compose.animation.core.keyframes {
            durationMillis = HeartSteps.last().first
            HeartSteps.forEach { (ms, to) -> to at ms }
        }) }
    }
    val m = Modifier.graphicsLayer { scaleX = grow.value; scaleY = grow.value }
    when (reaction) {
        null -> androidx.compose.material3.Icon(PorchIcons.Heart, says, m.size(size), tint = tint)   // always the heart: your quick reaction is for chats
        "love", "like" -> androidx.compose.material3.Icon(PorchIcons.HeartFull, says, m.size(size), tint = com.porch.app.ui.theme.LikeRed)
        else -> Emoji(com.porch.app.data.reactionEmoji(reaction), size, m)
    }
}

/**
 * One action under a post: an icon and its count in one round touch area, which is never seen: the icon shrinks under the
 * finger, and nothing lights up around it (the owner's wish, 1 Jan 2027; on newer phones the patch stayed for a second).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ActionPill(
    onClick: () -> Unit,
    label: String,
    count: Long,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    icon: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val press = pressedScale(source, 0.9f)
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(50))
            .combinedClickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                onClickLabel = label,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = longClickLabel,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides tint) {
            androidx.compose.foundation.layout.Box(Modifier.scale(press)) { icon() }
            if (count > 0) Text(compactCount(count), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A soft light that sweeps across grey placeholder shapes while something loads. */
@Composable
fun Modifier.shimmer(): Modifier {
    val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(
        -1f, 2f,
        androidx.compose.animation.core.infiniteRepeatable(tween(1200, easing = androidx.compose.animation.core.LinearEasing)),
        label = "x",
    )
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val light = MaterialTheme.colorScheme.surfaceContainerLow
    return this.then(Modifier.drawWithCache {
        val w = size.width
        val brush = androidx.compose.ui.graphics.Brush.linearGradient(
            listOf(base, light, base),
            start = androidx.compose.ui.geometry.Offset(w * x - w / 2, 0f),
            end = androidx.compose.ui.geometry.Offset(w * x + w / 2, 0f),
        )
        onDrawBehind { drawRect(brush) }
    })
}

/** Grey outline of a post, shown while the feed loads. */
@Composable
fun PostSkeleton() {
    val round = RoundedCornerShape(6.dp)
    androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.layout.Box(Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape).shimmer())
            androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
            androidx.compose.foundation.layout.Column {
                androidx.compose.foundation.layout.Box(Modifier.size(120.dp, 12.dp).clip(round).shimmer())
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                androidx.compose.foundation.layout.Box(Modifier.size(70.dp, 10.dp).clip(round).shimmer())
            }
        }
        androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().height(12.dp).clip(round).shimmer())
        androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(round).shimmer())
        androidx.compose.foundation.layout.Spacer(Modifier.size(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            repeat(3) { androidx.compose.foundation.layout.Box(Modifier.size(28.dp, 18.dp).clip(round).shimmer()) }
        }
    }
}

/** A person in a list, while the list loads: the same size as [PersonRow]. */
@Composable
fun PersonSkeleton() {
    val round = RoundedCornerShape(6.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).shimmer())
        androidx.compose.foundation.layout.Spacer(Modifier.size(12.dp))
        androidx.compose.foundation.layout.Column {
            androidx.compose.foundation.layout.Box(Modifier.size(140.dp, 12.dp).clip(round).shimmer())
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
            androidx.compose.foundation.layout.Box(Modifier.size(80.dp, 10.dp).clip(round).shimmer())
        }
    }
}
