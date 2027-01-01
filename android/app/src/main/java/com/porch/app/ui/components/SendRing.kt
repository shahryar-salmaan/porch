package com.porch.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.BackSend
import com.porch.app.data.BackSends
import com.porch.app.ui.theme.Space

/** A ring that fills up as something is sent, and turns so you see it is going on. Only drawing changes: nothing is laid out again. */
@Composable
fun Modifier.sendRing(far: Float, color: Color, track: Color, thick: Dp = 3.dp): Modifier {
    val turn = rememberInfiniteTransition(label = "sending").animateFloat(0f, 360f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "turn")
    val shown = animateFloatAsState(far.coerceIn(0f, 1f), tween(350), label = "far")
    return drawBehind {
        val w = thick.toPx(); val s = Stroke(w, cap = StrokeCap.Round)
        val at = androidx.compose.ui.geometry.Offset(w / 2, w / 2); val big = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, at, big, style = Stroke(w))
        drawArc(color, turn.value - 90f, maxOf(24f, shown.value * 360f), false, at, big, style = s)
    }
}

/** The turning circle over a video that is on its way; tapping it stops it. */
@Composable
fun SendingSign(far: Float, onCancel: () -> Unit) = Box(
    Modifier.size(56.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)).clickable(onClickLabel = "Stop sending", onClick = onCancel).padding(5.dp)
        .sendRing(far, Color.White, Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center,
) { Icon(PorchIcons.Close, "Stop sending", Modifier.size(20.dp), tint = Color.White) }

/** On Home: a post with a video that is still on its way, or didn't go. */
@Composable
fun PostOnItsWay() {
    val b = BackSends.of(BackSend.POST, AppState.me?.id)
    GrowIn(b) { p -> PostOnItsWayRow(p.far, p.problem, p::again, p::drop) }
}

@Composable
internal fun PostOnItsWayRow(far: Float, problem: String?, onAgain: () -> Unit, onDrop: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = Space.lg, end = Space.sm, top = Space.sm, bottom = Space.sm), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (problem != null) "Your post wasn't shared" else "Sharing your post… ${(far * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            if (problem != null) Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LinearProgressIndicator(progress = { far }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        if (problem != null) TextButton(onAgain) { Text("Try again") }
        TextButton(onDrop) { Text(if (problem != null) "Delete" else "Cancel") }
    }
