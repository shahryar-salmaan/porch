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
import androidx.compose.material3.ripple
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.BuildConfig

/*
 * Small pieces of motion and touch feedback used across the app, so every
 * screen feels the same: things shrink a little under your finger, numbers
 * roll instead of jumping, and a heart pops when you tap it.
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

/** A number that rolls up or down when it changes (counts of likes, comments...). */
@Composable
fun RollingCount(value: Long, modifier: Modifier = Modifier, color: Color = LocalContentColor.current) {
    val style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium)
    // plain words until it changes the first time (most counts on screen never do)
    val first = remember { longArrayOf(value, 0) }
    if (first[0] != value) first[1] = 1
    if (first[1] == 0L) { Text(compactCount(value), modifier, style = style, color = color); return }
    AnimatedContent(
        targetState = value,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(tween(220)) { if (up) it else -it } + fadeIn(tween(220))) togetherWith
                (slideOutVertically(tween(220)) { if (up) -it else it } + fadeOut(tween(160)))
        },
        modifier = modifier,
        label = "count",
    ) { n ->
        Text(compactCount(n), style = style, color = color)
    }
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

/**
 * One action under a post: an icon and its count in one soft, round touch area.
 * [pop] goes up by one each time the action is switched on, to play a small bounce.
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
    pop: Int = 0,
    icon: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val press = pressedScale(source, 0.9f)
    val bounce = remember { Animatable(1f) }
    if (pop > 0) LaunchedEffect(pop) {
        bounce.snapTo(0.6f)
        bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium))
    }
    Row(
        modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(50))
            .combinedClickable(
                interactionSource = source,
                indication = ripple(bounded = true),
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
            androidx.compose.foundation.layout.Box(Modifier.scale(press * bounce.value)) { icon() }
            if (count > 0) RollingCount(count, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
