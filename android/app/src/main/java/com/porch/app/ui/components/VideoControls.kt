package com.porch.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.Videos

// digits of one width, so the time doesn't shake while it counts
private val TIME = TextStyle(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
private val BUBBLE = 64.dp

/**
 * What stands under a video on the whole screen: a thin line to slide on, and below it the time and the sound.
 * While a finger slides, the line gets thicker and the time of that moment stands above the finger.
 */
@Composable
internal fun VideoControls(at: () -> Float, seconds: Int, held: Boolean, quiet: Boolean, modifier: Modifier = Modifier, onSlide: (Float) -> Unit, onDone: () -> Unit, onSound: () -> Unit) {
    val time = androidx.compose.material3.LocalTextStyle.current.merge(TIME)
    val now by remember(seconds) { derivedStateOf { Videos.clock((at().coerceIn(0f, 1f) * seconds).toInt()) } }
    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
        .navigationBarsPadding().padding(start = 20.dp, end = 12.dp, top = 28.dp, bottom = 10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(end = 8.dp)) {
            val wide = maxWidth
            Box(Modifier.height(34.dp)) {
                if (held) Box(Modifier.offset(x = (wide * at().coerceIn(0f, 1f) - BUBBLE / 2).coerceIn(0.dp, wide - BUBBLE)).width(BUBBLE).background(Color.White, CircleShape).padding(vertical = 5.dp), contentAlignment = Alignment.Center) {
                    Text(now, style = time.copy(color = Color.Black, fontSize = 15.sp), textAlign = TextAlign.Center, maxLines = 1)
                }
            }
            SlideLine(at, held, Modifier.padding(top = 34.dp), onSlide, onDone)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(now, style = time, maxLines = 1)
            Text("  /  ${Videos.clock(seconds)}", style = time.copy(color = Color.White.copy(alpha = 0.6f), fontWeight = FontWeight.Normal), maxLines = 1)
            Spacer(Modifier.weight(1f))
            RoundButton(if (quiet) PorchIcons.Mute else PorchIcons.Sound, if (quiet) "Sound on" else "Sound off", onClick = onSound)
        }
    }
}

/** The line: thin, easy to hit (the whole strip around it takes the finger), and a tap jumps there at once. */
@Composable
private fun SlideLine(at: () -> Float, held: Boolean, modifier: Modifier, onSlide: (Float) -> Unit, onDone: () -> Unit) {
    val slide by rememberUpdatedState(onSlide); val done by rememberUpdatedState(onDone)
    val thick by animateFloatAsState(if (held) 7f else 4f, label = "line"); val dot by animateFloatAsState(if (held) 9f else 6.5f, label = "dot")
    Canvas(modifier.fillMaxWidth().height(32.dp)
        .semantics { contentDescription = "Place in the video"; progressBarRangeInfo = ProgressBarRangeInfo(at().coerceIn(0f, 1f), 0f..1f); setProgress { slide(it.coerceIn(0f, 1f)); done(); true } }
        .pointerInput(Unit) {
            awaitEachGesture {
                fun go(x: Float) = slide((x / size.width).coerceIn(0f, 1f))
                val down = awaitFirstDown(); down.consume(); go(down.position.x)
                try { drag(down.id) { it.consume(); go(it.position.x) } } finally { done() }
            }
        }) {
        val y = size.height / 2; val x = size.width * at().coerceIn(0f, 1f)
        drawLine(Color.White.copy(alpha = 0.32f), Offset(0f, y), Offset(size.width, y), thick.dp.toPx(), StrokeCap.Round)
        if (x > 0f) drawLine(Color.White, Offset(0f, y), Offset(x, y), thick.dp.toPx(), StrokeCap.Round)
        drawCircle(Color.White, dot.dp.toPx(), Offset(x, y))
    }
}

/** A white sign in a dark circle: seen on bright pictures too. [far]: a ring that fills while something is on its way. */
@Composable
internal fun RoundButton(icon: ImageVector, words: String, modifier: Modifier = Modifier, far: Float? = null, onClick: () -> Unit) =
    Box(modifier.size(48.dp).clip(CircleShape).clickable(enabled = far == null, onClickLabel = words, onClick = onClick).padding(4.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape), contentAlignment = Alignment.Center) {
        if (far != null) CircularProgressIndicator({ far.coerceIn(0.03f, 1f) }, Modifier.fillMaxSize().padding(3.dp).semantics { contentDescription = "Saving" }, color = Color.White, trackColor = Color.White.copy(alpha = 0.25f), strokeWidth = 2.5.dp)
        Icon(icon, if (far == null) words else null, Modifier.size(if (far == null) 22.dp else 16.dp), tint = Color.White)
    }
