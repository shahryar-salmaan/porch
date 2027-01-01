package com.porch.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.Videos

/** What a finger on the bar holds. */
internal enum class Held { Start, End, Line }

/** Which part a finger at [x] takes: a handle when it is near one (the nearer one), otherwise the line. */
internal fun heldAt(x: Float, start: Float, end: Float, reach: Float): Held {
    // the outer side of a handle always belongs to it; inside, a short part leaves room for the line in its middle
    val inside = minOf(reach, (end - start) / 3)
    return when {
        x <= start + inside && x >= start - reach * 1.5f -> Held.Start
        x >= end - inside && x <= end + reach * 1.5f -> Held.End
        else -> Held.Line
    }
}

/** "0:07.4": to the tenth, for cutting. */
internal fun fineClock(ms: Long): String = "${ms / 60_000}:${(ms / 1000 % 60).toString().padStart(2, '0')}.${ms / 100 % 10}"

/**
 * The pictures of the whole video, with the part you keep in a frame. Drag its ends to cut, or anywhere else to look at
 * that moment: [onPeek] gets the moment under the finger, and null when it is let go.
 * [cover]: the line chooses the cover instead, inside the part you keep.
 */
@Composable
internal fun TrimBar(whole: Long, cut: Cut, strip: List<Bitmap?>, at: Long, cover: Boolean, onCut: (Cut) -> Unit, onPeek: (Long?) -> Unit, modifier: Modifier = Modifier) {
    val now by rememberUpdatedState(cut); val change by rememberUpdatedState(onCut); val peek by rememberUpdatedState(onPeek)
    val touch = LocalHapticFeedback.current
    var held by remember { mutableStateOf<Held?>(null) }
    val line = if (cover) cut.cover else at
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 30.dp)) {
        val side = 14.dp   // the handles stand outside the first and last picture
        val wide = constraints.maxWidth.toFloat()
        Box(Modifier.fillMaxWidth().height(60.dp).semantics { contentDescription = if (cover) "Choose the cover" else "Trim the video" }.pointerInput(whole, cover) {
            val edge = side.toPx(); val room = size.width - 2 * edge
            fun x(ms: Long) = edge + room * ms / whole
            fun time(x: Float) = ((x - edge) / room * whole).toLong().coerceIn(0, whole)
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                val what = if (cover) Held.Line else heldAt(down.position.x, x(now.from), x(now.to), 26.dp.toPx())
                held = what; touch.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                // a handle doesn't jump to the finger: it moves as far as the finger does
                val away = when (what) { Held.Start -> x(now.from) - down.position.x; Held.End -> x(now.to) - down.position.x; Held.Line -> 0f }
                var stuck = false
                fun follow(px: Float) {
                    val t = time(px + away)
                    when (what) {
                        Held.Line -> { val m = t.coerceIn(now.from, now.to); if (cover) change(now.copy(cover = m)); peek(m) }
                        else -> {
                            val new = if (what == Held.Start) now.moved(t, now.to, whole) else now.moved(now.from, t, whole)
                            // a small knock when the longest is reached and the other end starts to come along
                            val full = new.ms >= Cut.MOST && whole > Cut.MOST
                            if (full && !stuck) touch.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            stuck = full; change(new); peek(if (what == Held.Start) new.from else new.to)
                        }
                    }
                }
                follow(down.position.x)
                try { drag(down.id) { it.consume(); follow(it.position.x) } } finally { held = null; peek(null) }
            }
        }) {
            Row(Modifier.fillMaxSize().padding(horizontal = side, vertical = 3.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.12f))) {
                strip.forEach { b -> Box(Modifier.weight(1f).fillMaxHeight()) { if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            }
            Canvas(Modifier.fillMaxSize()) {
                val edge = side.toPx(); val room = size.width - 2 * edge; val rim = 3.dp.toPx()
                val a = edge + room * cut.from / whole; val b = edge + room * cut.to / whole
                val dim = Color.Black.copy(alpha = 0.62f)
                if (a > edge) drawRect(dim, Offset(edge, rim), Size(a - edge, size.height - 2 * rim))
                if (b < edge + room) drawRect(dim, Offset(b, rim), Size(edge + room - b, size.height - 2 * rim))
                val frame = if (cover) Color.White.copy(alpha = 0.35f) else Color.White
                if (cover) drawRoundRect(frame, Offset(a - rim / 2, rim / 2), Size(b - a + rim, size.height - rim), CornerRadius(6.dp.toPx()), Stroke(rim))
                else {
                    drawRect(frame, Offset(a, 0f), Size(b - a, rim)); drawRect(frame, Offset(a, size.height - rim), Size(b - a, rim))
                    for ((left, h) in listOf(a - edge to Held.Start, b to Held.End)) {
                        val round = CornerRadius(7.dp.toPx())
                        drawPath(androidx.compose.ui.graphics.Path().apply {
                            val box = androidx.compose.ui.geometry.Rect(left, 0f, left + edge, size.height)
                            addRoundRect(if (h == Held.Start) androidx.compose.ui.geometry.RoundRect(box, topLeft = round, bottomLeft = round) else androidx.compose.ui.geometry.RoundRect(box, topRight = round, bottomRight = round))
                        }, frame)
                        val grip = 20.dp.toPx(); val thin = 2.5.dp.toPx()
                        drawRoundRect(Color.Black.copy(alpha = 0.55f), Offset(left + (edge - thin) / 2, (size.height - grip) / 2), Size(thin, grip), CornerRadius(thin))
                    }
                }
                // the moment you see
                if (held != Held.Start && held != Held.End) {
                    val m = edge + room * line.coerceIn(cut.from, cut.to) / whole; val t = (if (cover) 5 else 3).dp.toPx()
                    drawRoundRect(Color.Black.copy(alpha = 0.4f), Offset(m - t / 2 - 1.dp.toPx(), -4.dp.toPx()), Size(t + 2.dp.toPx(), size.height + 8.dp.toPx()), CornerRadius(t))
                    drawRoundRect(Color.White, Offset(m - t / 2, -4.dp.toPx()), Size(t, size.height + 8.dp.toPx()), CornerRadius(t))
                }
            }
        }
        // the time under the finger, above it
        held?.let { h ->
            val ms = when (h) { Held.Start -> cut.from; Held.End -> cut.to; Held.Line -> line }
            var own by remember { mutableIntStateOf(0) }
            Box(Modifier.align(Alignment.TopStart).offset {
                val edge = side.toPx(); val x = edge + (wide - 2 * edge) * ms / whole
                IntOffset((x - own / 2f).coerceIn(0f, (wide - own).coerceAtLeast(0f)).toInt(), -(30.dp.roundToPx()))
            }.onSizeChanged { own = it.width }.background(Color.White, CircleShape).padding(horizontal = 9.dp, vertical = 2.dp)) {
                Text(fineClock(ms), color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** "0:12 – 1:05", under the bar. */
internal fun cutWords(cut: Cut): String = "${Videos.clock((cut.from / 1000).toInt())} – ${Videos.clock(((cut.to + 500) / 1000).toInt())}"
