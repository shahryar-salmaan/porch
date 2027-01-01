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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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

/** The colours that flow through the big heart and the glow, round and round. */
private val Ring = listOf(Color(0xFFFFD21F), Color(0xFFFF8A00), Color(0xFFFF3B4E), Color(0xFFF0147F), Color(0xFFC400D6), Color(0xFF7B35FF), Color(0xFFC400D6), Color(0xFFF0147F), Color(0xFFFF3B4E), Color(0xFFFF8A00))
internal fun ring(p: Float): Color {
    val at = (p - kotlin.math.floor(p)) * Ring.size
    val i = at.toInt().coerceAtMost(Ring.size - 1)
    return androidx.compose.ui.graphics.lerp(Ring[i], Ring[(i + 1) % Ring.size], at - i)
}
/** Where in the colours the heart is at [ms]. */
private fun flow(ms: Long) = (ms % FLOW_MS) / FLOW_MS.toFloat()
private const val FLOW_MS = 4200L
private const val FLIGHT_MS = 1900L
/** From here on a press is a hold. Short, so the phone answers almost at once. */
private const val HOLD_MS = 180L
/** How long the glow takes to open up again after letting go. */
private const val OPEN_MS = 420L

/** How big the heart under the finger is after [ms] of holding: 0 at first, 1 when it is full. */
internal fun heartGrown(ms: Long): Float = (ms / 2600f).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) }
/** How far the glow has climbed from the finger to the top of the screen. */
internal fun glowGrown(ms: Long): Float = (ms / 2300f).coerceIn(0f, 1f).let { it * (1.35f - 0.35f * it) }

/**
 * What the phone does under the finger while the heart grows: a tick at once, then one after another in a slow rhythm that
 * gets faster and stronger with the heart, and a steady quick one when it is full (the owner's wish, like Instagram's).
 * Never softer than 95 of 255: many phones don't move at all below that, and it seemed to start seconds late. Times are pause, tick, pause, tick…; the last two are repeated.
 */
internal fun heartBuzz(): Pair<LongArray, IntArray> {
    val times = ArrayList<Long>(); val strong = ArrayList<Int>()
    var at = 0L
    while (at < 2600) {
        val t = at / 2600f
        val pause = if (at == 0L) 0L else (210 - 176 * (1 - (1 - t) * (1 - t))).toLong(); val tick = (24 - 4 * t).toLong()
        times += pause; strong += 0; times += tick; strong += (95 + 150 * t).toInt()
        at += pause + tick
    }
    times += 30L; strong += 0; times += 20L; strong += 250
    return times.toLongArray() to strong.toIntArray()
}

/** The phone's own motor, for this one thing: the usual touch ticks can't change their strength. Off when the person turned touch vibration off. */
internal class HeartMotor(private val c: android.content.Context) {
    @Suppress("DEPRECATION") private val motor = c.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? android.os.Vibrator
    private fun play(e: android.os.VibrationEffect) {
        @Suppress("DEPRECATION")
        if (android.provider.Settings.System.getInt(c.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 33) motor?.vibrate(e, android.os.VibrationAttributes.createForUsage(android.os.VibrationAttributes.USAGE_TOUCH)) else motor?.vibrate(e)
        }
    }
    fun grow() { val (times, strong) = heartBuzz(); play(android.os.VibrationEffect.createWaveform(times, strong, times.size - 2)) }
    fun stop() { runCatching { motor?.cancel() } }
    /** Letting go: one firm knock. */
    fun fly() = play(android.os.VibrationEffect.createWaveform(longArrayOf(0, 45, 60, 25), intArrayOf(0, 255, 0, 110), -1))
}

/**
 * The hearts over a story. A tap on the heart sends a handful up; holding it makes one big heart grow under the finger
 * with little ones streaming off it, and letting go sends it up through the story.
 * Nothing is drawn, and no frame is asked for, while there are none.
 */
internal class StoryHearts {
    private class One(val born: Long, val life: Long, val x: Float, val y: Float, val side: Float, val rise: Float, val size: Float, val fill: Int, val turn: Float, val big: Boolean = false, val crowd: Boolean = false)

    private val all = ArrayList<One>()
    var now by mutableLongStateOf(0L); private set
    var moving by mutableStateOf(false); private set
    /** When holding began, in frame time; 0 when nobody holds. */
    private var heldAt = 0L
    private var lastDrop = 0L
    /** The glow after letting go: when, and how far it had climbed. */
    private var openedAt = 0L
    private var openedFrom = 0f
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
        if (wantHold && ms - lastDrop > (if (few) 260 else 150 - (80 * heartGrown(ms - heldAt)).toInt())) { lastDrop = ms; all += little(ms, dp) }
        if (!wantHold && heldAt != 0L) {
            if (letGo) {
                // a crowd goes up around the big one
                repeat(if (few) 6 else 16) {
                    all += One(ms + 120 + it * 25L, Random.nextLong(1300, 2000), Random.nextInt(-80, 81) * dp, Random.nextInt(-20, 90) * dp, Random.nextInt(-160, 161) * dp,
                        Random.nextInt(300, 700) * dp, Random.nextInt(24, 58) * dp, Random.nextInt(Fills.size), Random.nextInt(-28, 29).toFloat(), crowd = true)
                }
                all += One(ms, FLIGHT_MS, 0f, 0f, 0f, 0f, heartGrown(ms - heldAt), 0, 0f, big = true)
            }
            openedAt = ms; openedFrom = glowGrown(ms - heldAt)
            heldAt = 0L; letGo = false
        }
        all.removeAll { ms > it.born + it.life }
        now = ms
        moving = all.isNotEmpty() || wantHold || ms - openedAt < OPEN_MS
        return moving
    }

    private fun little(born: Long, dp: Float) = One(born, Random.nextLong(1300, 2100), Random.nextInt(-14, 15) * dp, 0f, Random.nextInt(-300, 50) * dp,
        Random.nextInt(420, 860) * dp, Random.nextInt(20, 46) * dp, Random.nextInt(Fills.size), Random.nextInt(-28, 29).toFloat())

    /** From the size of the button to half the screen. */
    private fun DrawScope.bigSize(g: Float) = 30 * density + (minOf(size.width, size.height * 0.6f) * 0.54f - 30 * density) * g

    fun draw(s: DrawScope) = with(s) {
        // read first, always: this is what makes the next frame be drawn (without it nothing showed until the finger was lifted)
        val now = now
        val at = button - origin
        val dp = density
        val holds = wantHold && heldAt != 0L
        val held = if (holds) grown else 0f
        if (holds) glow(at, glowGrown(now - heldAt), 0f)
        else if (openedAt != 0L && now - openedAt < OPEN_MS) glow(at, openedFrom, ((now - openedAt) / OPEN_MS.toFloat()).let { it * (0.6f + 0.4f * it) })
        val middle = Offset(size.width / 2, size.height * 0.58f)
        all.forEach { h ->
            val t = (now - h.born) / h.life.toFloat()
            if (t < 0f) return@forEach
            if (h.big) {
                val w = bigSize(h.size)
                val a = (t / 0.17f).coerceAtMost(1f).let { 1 - (1 - it) * (1 - it) }
                val b = ((t - 0.1f) / 0.9f).coerceAtLeast(0f).let { it * (0.45f + 0.55f * it) }
                bigHeart(at.x + (middle.x - at.x) * a, at.y + (middle.y - at.y) * a - (middle.y + w * 0.6f) * b, w * (1f + 0.1f * sin(a * Math.PI).toFloat()), 9f * sin(t * 10f))
            } else {
                val from = if (h.crowd) middle else at
                val up = 1 - (1 - t) * (1 - t) * (1 - t * 0.4f)
                val pop = (t / 0.12f).coerceAtMost(1f)
                heart(from.x + h.x + h.side * up + sin(t * 7f + h.turn) * 10 * dp, from.y + h.y - h.rise * up, h.size * pop, h.fill, h.turn, ((1 - t) / 0.25f).coerceAtMost(1f))
            }
        }
        if (holds) {
            // it trembles more the bigger it gets, and stays on the screen
            val w = bigSize(held) * (1f + 0.035f * held * sin(now / 40f))
            bigHeart(at.x.coerceAtMost(size.width - w * 0.4f), at.y - w * 0.12f, w, (2f + 5f * held) * sin(now / 38f))
        }
    }

    /** The heart's colours climbing from the finger to the top; [open] 0..1: it opens up again from below. */
    private fun DrawScope.glow(at: Offset, far: Float, open: Float) {
        val all = kotlin.math.hypot(maxOf(at.x, size.width - at.x), at.y) * 1.3f
        val r = all * far
        if (r < 1f) return
        // an evening sky from orange up to violet, that slides a little up and down the same colours as the heart's flow
        val slide = 0.9f * sin(flow(now) * 2 * Math.PI.toFloat())
        fun sky(i: Int, a: Float) = ring((i + slide) / Ring.size).copy(alpha = a)
        val brush = Brush.radialGradient(0f to sky(1, 0.72f), 0.22f to sky(2, 0.72f), 0.48f to sky(3, 0.7f), 0.7f to sky(4, 0.68f), 0.86f to sky(5, 0.55f), 1f to Color(0x007B35FF), center = at, radius = r)
        if (open <= 0f) { drawRect(brush); return }
        val hole = androidx.compose.ui.graphics.Path().apply { addOval(androidx.compose.ui.geometry.Rect(at, all * open)) }
        clipPath(hole, androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(brush) }
    }

    private fun DrawScope.bigHeart(x: Float, y: Float, size: Float, turn: Float) {
        val c = flow(now)
        shape(x, y, size, turn, Brush.verticalGradient(listOf(ring(c + 0.3f), ring(c + 0.2f), ring(c + 0.1f), ring(c)), 2f, 22f), 1f)
    }

    private fun DrawScope.heart(x: Float, y: Float, size: Float, fill: Int, turn: Float, alpha: Float) =
        shape(x, y, size, turn, Fills[fill].let { (top, end) -> Brush.verticalGradient(listOf(top, end), 3f, 21f) }, alpha)

    private fun DrawScope.shape(x: Float, y: Float, size: Float, turn: Float, brush: Brush, alpha: Float) {
        val k = size / 24f
        withTransform({ translate(x - size / 2, y - size / 2); rotate(turn, Offset(size / 2, size / 2)); scale(k, k, Offset.Zero) }) { drawPath(HeartPath, brush, alpha = alpha) }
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
    val context = androidx.compose.ui.platform.LocalContext.current
    val motor = remember { HeartMotor(context.applicationContext) }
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
                    val up = withTimeoutOrNull(HOLD_MS) { waitForUpOrCancellation().also { held = false } }
                    if (!held) { if (up != null) { up.consume(); press() }; return@awaitEachGesture }
                    hearts.hold(); holding(true)
                    motor.grow()
                    var sent = false
                    try {
                        while (true) {
                            val e = awaitPointerEvent()
                            e.changes.forEach { it.consume() }
                            if (e.changes.none { it.pressed }) { sent = true; break }
                        }
                    } finally {
                        motor.stop(); hearts.release(sent); holding(false)
                    }
                    motor.fly()
                    big()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val m = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }
        when (reaction) {
            null -> Icon(PorchIcons.Heart, null, m.size(28.dp), tint = Color.White)
            SUPER_HEART -> FlowHeart(m.size(31.dp))
            "❤️" -> Icon(PorchIcons.HeartFull, null, m.size(28.dp), tint = Color(0xFFFF3040))
            else -> Emoji(reaction, 30.dp, m)
        }
    }
}

/** The heart in the super heart's colours. */
@Composable
private fun FlowHeart(modifier: Modifier) = Icon(PorchIcons.HeartFull, null, modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent { drawContent(); drawRect(Brush.linearGradient(listOf(Color(0xFFFFA63D), Color(0xFFFF3D7F), Color(0xFF9B4DFF))), blendMode = BlendMode.SrcIn) }, tint = Color.White)

/** The super heart's own sign, for the notifications: the flowing heart with two sparkles, on an edge of the page's colour. */
@Composable
internal fun SuperHeart(modifier: Modifier) {
    val page = androidx.compose.material3.MaterialTheme.colorScheme.background
    Canvas(modifier) {
        val k = size.width / 30f
        fun heart(w: Float, brush: Brush) = withTransform({ translate(13.5f * k - w / 2, 16f * k - w / 2); scale(w / 24f, w / 24f, Offset.Zero) }) { drawPath(HeartPath, brush) }
        heart(28 * k, androidx.compose.ui.graphics.SolidColor(page))
        heart(22 * k, Brush.linearGradient(listOf(Color(0xFFFFA63D), Color(0xFFFF3D7F), Color(0xFF9B4DFF)), Offset(3f, 3f), Offset(21f, 21f)))
        fun sparkle(x: Float, y: Float, r: Float, c: Color) = drawPath(androidx.compose.ui.graphics.Path().apply {
            moveTo(x * k, (y - r) * k); quadraticTo(x * k, y * k, (x + r) * k, y * k); quadraticTo(x * k, y * k, x * k, (y + r) * k)
            quadraticTo(x * k, y * k, (x - r) * k, y * k); quadraticTo(x * k, y * k, x * k, (y - r) * k); close() }, c)
        sparkle(24.5f, 6.5f, 6.5f, page); sparkle(24.5f, 6.5f, 5f, Color(0xFFFFD21F))
        sparkle(4.5f, 24.5f, 4.6f, page); sparkle(4.5f, 24.5f, 3.4f, Color(0xFFFFD21F))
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
