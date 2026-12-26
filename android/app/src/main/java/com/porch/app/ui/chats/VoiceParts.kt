package com.porch.app.ui.chats

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.SlowPhone
import com.porch.app.data.attempt
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.LikeRed
import com.porch.app.ui.theme.Space
import com.porch.app.ui.theme.UnreadBlue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BAR = 3.dp
private val GAP = 2.5.dp

private fun DrawScope.bar(x: Float, level: Float, width: Float, color: Color) {
    val h = (size.height * level).coerceAtLeast(width)
    drawRoundRect(color, Offset(x, (size.height - h) / 2), Size(width, h), CornerRadius(width / 2))
}

/** A voice clip: play or pause, its wave (drag it to move), the time and, once started, the speed. Longer clips are a little wider. */
@Composable
fun VoicePlayer(
    ref: String, ms: Long, color: Color, wave: String? = null, id: Long = 0, onLongPress: (() -> Unit)? = null, onTwice: (() -> Unit)? = null,
    /** Not listened to yet: a blue dot. */
    unheard: Boolean = false,
    /** False: nothing is saved on this phone, and it stops when it leaves the screen (the owner's investigation). */
    keep: Boolean = true,
    width: androidx.compose.ui.unit.Dp? = null,
) {
    val on = VoicePlayback.ref == ref
    val playing = on && VoicePlayback.playing
    val loading = on && VoicePlayback.loading
    var drag by remember(ref) { mutableStateOf<Float?>(null) }
    LaunchedEffect(playing) { while (playing) { VoicePlayback.tick(); delay(if (SlowPhone.yes) 120 else 33) } }
    if (!keep) DisposableEffect(ref) { onDispose { if (VoicePlayback.ref == ref) VoicePlayback.stop() } }
    // asks the player each time, not "on": the time below keeps the first answer it got, and stood at 0:00 (26 Dec 2026)
    fun part() = drag ?: if (VoicePlayback.ref == ref && VoicePlayback.duration > 0) (VoicePlayback.position / VoicePlayback.duration.toFloat()).coerceIn(0f, 1f) else 0f
    val hold by rememberUpdatedState(onLongPress)
    val two by rememberUpdatedState(onTwice)
    val time by remember(ref, ms) { derivedStateOf {
        val total = if (VoicePlayback.ref == ref && VoicePlayback.duration > 0) VoicePlayback.duration else ms
        if (VoicePlayback.ref == ref && !VoicePlayback.loading) voiceTime((part() * total).toLong()) else if (total > 0) voiceTime(total) else "–"
    } }
    Row(Modifier.width(width ?: (196 + 74 * (ms / 40_000f).coerceIn(0f, 1f)).dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).combinedClickable(role = Role.Button,
                onLongClick = onLongPress, onLongClickLabel = if (onLongPress != null) "More options" else null) { VoicePlayback.toggle(ref, keep, id) },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(40.dp).background(color.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                if (loading) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = "Loading voice message" }, color = color, strokeWidth = 2.dp)
                else Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause voice message" else "Play voice message", tint = color, modifier = Modifier.size(23.dp))
            }
        }
        Spacer(Modifier.width(Space.sm))
        Canvas(
            Modifier.weight(1f).height(30.dp)
                .semantics {
                    contentDescription = "Voice message position"
                    if (on) { progressBarRangeInfo = ProgressBarRangeInfo(part(), 0f..1f); setProgress { VoicePlayback.seek(it); true } }
                }
                .pointerInput(ref) {
                    detectTapGestures(onDoubleTap = if (onTwice != null) ({ two?.invoke() }) else null, onLongPress = { hold?.invoke() }) { if (VoicePlayback.ref == ref) VoicePlayback.seek(it.x / size.width) else VoicePlayback.toggle(ref, keep, id) }
                }
                // Only once it has started: before that, a swipe here answers the message, like anywhere on it.
                .then(if (!on) Modifier else Modifier.pointerInput(ref) {
                    detectHorizontalDragGestures(
                        onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
                        onDragEnd = { drag?.let { VoicePlayback.seek(it) }; drag = null },
                        onDragCancel = { drag = null },
                    ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
                }),
        ) {
            val w = BAR.toPx(); val step = w + GAP.toPx()
            val bars = waveBars(wave, ((size.width + GAP.toPx()) / step).toInt().coerceAtLeast(1))
            val end = part() * size.width
            bars.forEachIndexed { i, level ->
                val x = i * step
                bar(x, 0.12f + 0.88f * level, w, if (!on || x + w / 2 <= end) color else color.copy(alpha = 0.38f))
            }
            if (on && !VoicePlayback.loading) drawCircle(color, 5.dp.toPx(), Offset(end.coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), center.y))
        }
        // as wide as the longest speed, "1.5×", also with bigger letters
        Column(Modifier.padding(start = Space.xs).width(44.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 1.5f)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(time, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
            if (on) {
                val s = VoicePlayback.speed
                Text(VoicePlayback.label(s), style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
                    modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.16f)).clickable(onClickLabel = "Change speed") { VoicePlayback.nextSpeed() }
                        .padding(horizontal = 7.dp, vertical = 1.dp).semantics { contentDescription = "Playback speed ${VoicePlayback.label(s)}" })
            } else if (unheard) Box(Modifier.size(7.dp).background(UnreadBlue, CircleShape).semantics { contentDescription = "Not listened to yet" })
        }
    }
}

/** Holding the microphone: talk, let go to send, slide left to throw it away. */
internal class HoldToTalk(val start: () -> Boolean, val move: (Float) -> Unit, val end: (Released) -> Unit)
internal enum class Released { Send, Cancel, KeepRecording }

/** How far to slide to throw a recording away. */
private val CANCEL_AT = 110.dp

/** The microphone in the message box: tap to record with free hands, or hold to talk. */
@Composable
internal fun MicButton(onTap: () -> Unit, hold: HoldToTalk?) {
    val tap by rememberUpdatedState(onTap)
    val talk by rememberUpdatedState(hold)
    val far = with(LocalDensity.current) { CANCEL_AT.toPx() }
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.size(width = 42.dp, height = 48.dp).clip(CircleShape)
            .semantics { role = Role.Button; contentDescription = "Record a voice message"; onClick { tap(); true } }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    val quick = try { withTimeout(260) { waitForUpOrCancellation() ?: return@withTimeout false; true } } catch (_: PointerEventTimeoutCancellationException) { null }
                    if (quick == false) return@awaitEachGesture
                    val h = talk
                    if (quick == true || h == null) { tap(); return@awaitEachGesture }
                    if (!h.start()) return@awaitEachGesture
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    var x = 0f
                    var how = Released.KeepRecording   // the finger is taken from us (a call, a dialog): nothing is lost
                    try {
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull() ?: break
                            x += c.positionChange().x
                            c.consume()
                            if (!c.pressed) { how = if (x < -far) Released.Cancel else Released.Send; break }
                            h.move((x / -far).coerceIn(0f, 1f))
                        }
                    } finally { h.end(how) }
                }
            },
        contentAlignment = Alignment.Center,
    ) { Icon(PorchIcons.Mic, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurface) }
}

/**
 * The message box while recording. [held]: null when hands are free, otherwise how close the finger is to throwing it away (0 to 1).
 * Paused: listen to it, carry on, or send.
 */
@Composable
internal fun VoiceBar(
    recording: Boolean, paused: Boolean, ms: Long, levels: List<Float>, held: Float?, color: Color, sendColors: IconButtonColors, modifier: Modifier = Modifier,
    review: String? = null, onPause: () -> Unit = {}, onCarryOn: () -> Unit = {}, onReview: () -> Unit = {}, onDiscard: () -> Unit = {}, onSend: () -> Unit = {},
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(modifier.padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        if (held == null) IconButton(onDiscard, Modifier.size(48.dp)) { Icon(PorchIcons.Trash, "Delete recording", Modifier.size(22.dp)) } else Spacer(Modifier.width(Space.sm))
        Row(Modifier.weight(1f).height(48.dp).clip(CircleShape).background(color).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (held != null) RecordingDot(Modifier.padding(start = 12.dp, end = 8.dp))
            else if (!paused) RoundButton(Icons.Filled.Pause, "Pause recording", ink, onPause)
            if (paused && review != null) {
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                    VoicePlayer(review, ms, ink, remember(levels.size) { waveOf(levels.toList()) }, width = maxWidth)
                }
            } else {
                if (paused) RoundButton(Icons.Filled.PlayArrow, "Listen to it", ink, onReview)
                LiveWave(levels, ink, Modifier.weight(1f).padding(horizontal = 8.dp).height(28.dp).graphicsLayer { alpha = (1f - 2.2f * (held ?: 0f)).coerceAtLeast(0f) })
                if (held != null) Text(if (held >= 1f) "Let go to delete" else "‹ Slide to cancel", style = MaterialTheme.typography.labelMedium,
                    color = if (held >= 1f) LikeRed else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(end = 8.dp).offset(x = (-28 * held).dp))
                Text(voiceTime(ms), style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(end = 12.dp))
            }
            if (paused) RoundButton(PorchIcons.Mic, "Carry on recording", LikeRed, onCarryOn)
        }
        Spacer(Modifier.width(Space.xs))
        // While holding, letting go sends it: the button only shows where it goes.
        FilledIconButton(onClick = onSend, modifier = Modifier.size(48.dp), enabled = held == null || held < 1f, colors = sendColors) { Icon(PorchIcons.Send, "Send voice message", Modifier.size(20.dp)) }
    }
}

@Composable
private fun RoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(21.dp), tint = color)
    }

@Composable
private fun RecordingDot(modifier: Modifier) {
    val a by rememberInfiniteTransition(label = "rec").animateFloat(1f, 0.25f, infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse), label = "rec")
    Box(modifier.size(10.dp).graphicsLayer { alpha = a }.background(LikeRed, CircleShape))
}

/** The voice as it comes in: the newest on the right, moving left. */
@Composable
private fun LiveWave(levels: List<Float>, color: Color, modifier: Modifier) = Canvas(modifier) {
    val w = BAR.toPx(); val step = w + GAP.toPx()
    val room = (size.width / step).toInt()
    val last = levels.size
    for (i in 0 until room) {
        val level = levels.getOrNull(last - 1 - i)
        // where nothing was said yet: small dots
        bar(size.width - w - i * step, if (level == null) 0f else 0.1f + 0.9f * liveHeight(level), w, if (level == null) color.copy(alpha = 0.25f) else color)
    }
}

/** Ears hear loudness differently from what the microphone measures: soft talking should still move the bars. */
internal fun liveHeight(level: Float): Float = Math.pow((level * 2.2f).coerceIn(0f, 1f).toDouble(), 0.55).toFloat()

/** [VoiceBar] for a recording that is going on. */
@Composable
internal fun RecordingBar(recorder: VoiceRecorder, held: Float?, color: Color, sendColors: IconButtonColors, onSend: () -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var review by remember { mutableStateOf<String?>(null) }
    val view = LocalView.current
    DisposableEffect(view) { view.keepScreenOn = true; onDispose { view.keepScreenOn = false } }
    LaunchedEffect(recorder.paused) { if (!recorder.paused) { review = null; while (true) { recorder.listen(); delay(70) } } }
    // Going to another app keeps what was said, ready to send or carry on.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) { recorder.pause() }
    androidx.activity.compose.BackHandler(!recorder.paused) { recorder.pause() }
    VoiceBar(true, recorder.paused, recorder.ms, recorder.levels, held, color, sendColors, modifier, review,
        onPause = recorder::pause, onCarryOn = recorder::carryOn, onDiscard = { VoicePlayback.stop(); recorder.discard() }, onSend = onSend,
        onReview = { scope.launch {
            attempt { recorder.soFar() }.onSuccess { f -> if (f != null && recorder.paused) { review = f.absolutePath; VoicePlayback.toggle(f.absolutePath) } }
                .onFailure { AppState.toast("Couldn't play this voice message.") }
        } })
}
