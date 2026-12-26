package com.porch.app.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.porch.app.data.SlowPhone
import com.porch.app.ui.components.Emoji
import com.porch.app.ui.components.PorchIcons
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

/** The same heart as the button, so what flies up is the button's own heart. */
private val HeartPath by lazy {
    PathParser().parsePathString("M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5Z").toPath()
}
private val Fills = listOf(
    Color(0xFFFFB347) to Color(0xFFFF5A36), Color(0xFFFF6B6B) to Color(0xFFE1306C),
    Color(0xFFFF4D8D) to Color(0xFFB02CE0), Color(0xFFB45CFF) to Color(0xFF6A3DFF), Color(0xFFFF5252) to Color(0xFFFF1744),
)

/** How big the heart under the finger is after [ms] of holding: 0 at first, 1 when it is full. */
internal fun heartGrown(ms: Long): Float = (ms / 1400f).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) }

/**
 * The hearts over a story. A tap on the heart sends a handful up; holding it makes one big heart grow under the finger
 * with little ones streaming off it, and letting go sends it up through the story.
 * Nothing is drawn, and no frame is asked for, while there are none.
 */
internal class StoryHearts {
    private class One(val born: Long, val life: Long, val x: Float, val y: Float, val side: Float, val rise: Float, val size: Float, val fill: Int, val turn: Float, val big: Boolean = false)

    private val all = ArrayList<One>()
    var now by mutableLongStateOf(0L); private set
    var moving by mutableStateOf(false); private set
    /** When holding began, in frame time; 0 when nobody holds. */
    private var heldAt = 0L
    private var lastDrop = 0L
    private var wantHold by mutableStateOf(false)
    private var tap = false
    private var letGo = false
    var button = Offset.Zero
    var origin = Offset.Zero

    fun burst() { tap = true; moving = true }
    fun hold() { wantHold = true; moving = true }
    /** [send]: the big heart flies up; otherwise it is only let go of. */
    fun release(send: Boolean) { if (wantHold) { wantHold = false; letGo = send; moving = true } }

    val count get() = all.size
    val grown: Float get() = if (heldAt == 0L) 0f else heartGrown(now - heldAt)

    /** One frame at [ms]: new hearts, old ones gone. False when there is nothing left to draw. */
    fun frame(ms: Long, dp: Float): Boolean {
        val few = SlowPhone.yes
        if (tap) { tap = false; repeat(if (few) 5 else 12) { all += little(ms + it * 45L, dp) } }
        if (wantHold && heldAt == 0L) { heldAt = ms; lastDrop = ms }
        if (wantHold && ms - lastDrop > (if (few) 260 else 110)) { lastDrop = ms; all += little(ms, dp) }
        if (!wantHold && heldAt != 0L) {
            if (letGo) all += One(ms, 950, 0f, 0f, 0f, 0f, bigSize(heartGrown(ms - heldAt)) * dp, fillNow(ms), 0f, big = true)
            heldAt = 0L; letGo = false
        }
        all.removeAll { ms > it.born + it.life }
        now = ms
        moving = all.isNotEmpty() || wantHold
        return moving
    }

    private fun little(born: Long, dp: Float) = One(born, Random.nextLong(1300, 2100), Random.nextInt(-14, 15) * dp, 0f, Random.nextInt(-170, 40) * dp,
        Random.nextInt(420, 860) * dp, Random.nextInt(18, 44) * dp, Random.nextInt(Fills.size), Random.nextInt(-28, 29).toFloat())

    private fun bigSize(g: Float) = 34f + 150f * g
    private fun fillNow(ms: Long) = ((ms / 420) % Fills.size).toInt()

    fun draw(s: DrawScope) = with(s) {
        val at = button - origin
        val dp = density
        val held = if (wantHold && heldAt != 0L) grown else 0f
        if (held > 0f) drawRect(Brush.radialGradient(listOf(Color(0xFFFF3D7F).copy(alpha = 0.75f * held), Color(0xFFB02CE0).copy(alpha = 0.6f * held), Color.Transparent), at, (0.25f + 1.15f * held) * size.height))
        all.forEach { h ->
            val t = (now - h.born) / h.life.toFloat()
            if (t < 0f) return@forEach
            if (h.big) {
                val a = (t / 0.5f).coerceAtMost(1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }
                val b = ((t - 0.5f) / 0.5f).coerceAtLeast(0f).let { it * it }
                val x = at.x + (size.width / 2 - at.x) * a
                val y = at.y + (size.height * 0.42f - at.y) * a - (size.height * 0.42f + h.size) * b
                heart(x, y, h.size * (1f + 0.12f * sin(a * Math.PI).toFloat()), h.fill, 10f * sin(t * 9f), 1f)
            } else {
                val up = 1 - (1 - t) * (1 - t) * (1 - t * 0.4f)
                val pop = (t / 0.12f).coerceAtMost(1f)
                heart(at.x + h.x + h.side * up + sin(t * 7f + h.turn) * 10 * dp, at.y - h.rise * up, h.size * pop, h.fill, h.turn, ((1 - t) / 0.3f).coerceAtMost(1f))
            }
        }
        if (held > 0f) {
            val beat = 1f + 0.05f * sin(now / 60f)
            // it grows upwards, so the finger doesn't hide it and it stays on the screen
            val w = bigSize(held) * dp * beat
            heart((at.x).coerceAtMost(size.width - w * 0.42f), at.y - w * 0.25f, w, fillNow(now), 4f * sin(now / 45f), 1f)
        }
    }

    private fun DrawScope.heart(x: Float, y: Float, size: Float, fill: Int, turn: Float, alpha: Float) {
        val (top, end) = Fills[fill]
        val k = size / 24f
        withTransform({ translate(x - size / 2, y - size / 2); rotate(turn, Offset(size / 2, size / 2)); scale(k, k, Offset.Zero) }) {
            drawPath(HeartPath, Brush.verticalGradient(listOf(top, end), 3f, 21f), alpha = alpha)
        }
    }
}

/** Where the hearts are drawn: over everything in the viewer, and never in the way of a finger. */
@Composable
internal fun HeartsLayer(hearts: StoryHearts, modifier: Modifier = Modifier) {
    val dp = androidx.compose.ui.platform.LocalDensity.current.density
    if (!hearts.moving) return
    LaunchedEffect(hearts) { while (withFrameNanos { hearts.frame(it / 1_000_000, dp) }) Unit }
    Canvas(modifier.onGloballyPositioned { hearts.origin = it.boundsInWindow().topLeft }) { hearts.draw(this) }
}

/** The heart beside the message box: tap to give one or take it back, hold for a big one. Another reaction shows itself here. */
@Composable
internal fun StoryHeart(reaction: String?, hearts: StoryHearts, onTap: () -> Unit, onBig: () -> Unit, onHolding: (Boolean) -> Unit) {
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tap by rememberUpdatedState(onTap); val big by rememberUpdatedState(onBig); val holding by rememberUpdatedState(onHolding)
    fun press() { scope.launch { pop.snapTo(0.7f); pop.animateTo(1f, spring(dampingRatio = 0.35f)) }; tap() }
    Box(
        Modifier.size(48.dp)
            .onGloballyPositioned { if (it.isAttached) it.boundsInWindow().let { b -> if (!hearts.moving && b.width > 0) hearts.button = b.center } }
            .semantics {
                role = Role.Button
                contentDescription = if (reaction == null) "Like" else if (reaction == SUPER_HEART) "Take back your super heart" else "Take back $reaction"
                onClick { press(); true }
            }
            .pointerInput(hearts) {
                awaitEachGesture {
                    awaitFirstDown()
                    var held = true
                    val up = withTimeoutOrNull(280) { waitForUpOrCancellation().also { held = false } }
                    if (!held) { if (up != null) { up.consume(); press() }; return@awaitEachGesture }
                    hearts.hold(); holding(true)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    var sent = false
                    val start = System.currentTimeMillis(); var ticks = 0
                    try {
                        while (true) {
                            val e = withTimeoutOrNull(60) { awaitPointerEvent() }
                            // little ticks that come faster while it grows
                            val g = heartGrown(System.currentTimeMillis() - start)
                            if (g < 1f && (g * 14).toInt() > ticks) { ticks = (g * 14).toInt(); haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
                            if (e == null) continue
                            e.changes.forEach { it.consume() }
                            if (e.changes.none { it.pressed }) { sent = true; break }
                        }
                    } finally {
                        hearts.release(sent); holding(false)
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    big()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val m = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }
        when (reaction) {
            null -> Icon(PorchIcons.Heart, null, m.size(28.dp), tint = Color.White)
            SUPER_HEART -> Icon(PorchIcons.HeartFull, null, m.size(31.dp).graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .drawWithContent { drawContent(); drawRect(Brush.linearGradient(listOf(Color(0xFFFFA63D), Color(0xFFFF3D7F), Color(0xFF9B4DFF))), blendMode = BlendMode.SrcIn) }, tint = Color.White)
            "❤️" -> Icon(PorchIcons.HeartFull, null, m.size(28.dp), tint = Color(0xFFFF3040))
            else -> Emoji(reaction, 30.dp, m)
        }
    }
}

/** An emoji you picked rains upwards once. */
internal class EmojiBurst {
    val shown = mutableStateListOf<Pair<Int, String>>()
    private var n = 0
    fun send(e: String) { shown += (++n) to e }
}

@Composable
internal fun EmojiBurstLayer(burst: EmojiBurst, modifier: Modifier = Modifier) {
    Box(modifier) {
        burst.shown.forEach { (id, e) ->
            androidx.compose.runtime.key(id) {
                val at = remember { mutableFloatStateOf(0f) }
                val each = remember { List(if (SlowPhone.yes) 5 else 9) { listOf(Random.nextFloat(), Random.nextFloat() * 0.35f, Random.nextFloat() * 50 - 25, 0.7f + Random.nextFloat() * 0.6f) } }
                LaunchedEffect(id) {
                    androidx.compose.animation.core.animate(0f, 1f, animationSpec = androidx.compose.animation.core.tween(1700, easing = androidx.compose.animation.core.LinearEasing)) { v, _ -> at.floatValue = v }
                    burst.shown.removeAll { it.first == id }
                }
                each.forEach { (x, wait, turn, big) ->
                    Emoji(e, 44.dp, Modifier.align(Alignment.BottomCenter).graphicsLayer {
                        val t = ((at.floatValue - wait) / 0.65f).coerceIn(0f, 1f)
                        val far = 1 - (1 - t) * (1 - t)
                        translationX = (x - 0.5f) * 320.dp.toPx(); translationY = -far * 560.dp.toPx()
                        rotationZ = turn; scaleX = big * (t / 0.15f).coerceAtMost(1f); scaleY = scaleX
                        alpha = if (t <= 0f) 0f else ((1 - t) / 0.3f).coerceAtMost(1f)
                    })
                }
            }
        }
    }
}
