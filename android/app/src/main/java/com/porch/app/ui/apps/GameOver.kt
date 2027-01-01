package com.porch.app.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay

/** Someone on the end screen. [phone]: a robot in place of a picture. */
internal class EndSeat(val name: String, val picture: String?, val phone: Boolean = false)

/**
 * How a game ended (the owner's wish, 2 Jan 2027: it just stood there before). [won] is null in a draw; [seats] has the winner first.
 * [coins]: what you won (+) or lost (−), null without a Coin match.
 */
internal class GameEnd(val won: Boolean?, val title: String, val line: String, val seats: List<EndSeat>, val coins: Long? = null)

/** The words for the end of a game between two. */
internal fun endOf(you: EndSeat, them: EndSeat, won: Boolean?, gaveUp: Boolean, coins: Long? = null): GameEnd = GameEnd(won,
    if (won == null) "It's a draw" else if (won) "You won!" else "${them.name} won",
    when { won == null -> "Nobody won this time."; gaveUp -> if (won) "${them.name} gave up." else "You gave up."; won -> "Well played."; else -> "So close. Play again?" },
    if (won == false) listOf(them, you) else listOf(you, them), coins)

/** Opens by itself when a game ends while you watch, [wait] after the last move; a finished game you open later doesn't show it. */
@Composable
internal fun GameOver(end: GameEnd?, again: String, onAgain: () -> Unit, wait: Int = 900, busy: Boolean = false, other: String? = null, onOther: () -> Unit = {}) {
    var going by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val last = remember { arrayOf<GameEnd?>(null) }
    if (end != null) last[0] = end
    LaunchedEffect(end == null) {
        if (end == null) { going = true; open = false } else if (going) { going = false; delay(wait.toLong()); open = true }
    }
    BackHandler(open) { open = false }
    AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "See the board") { open = false })
    }
    Box(Modifier.fillMaxSize().padding(Space.xl), contentAlignment = Alignment.Center) {
        AnimatedVisibility(open, enter = fadeIn() + scaleIn(spring(0.62f, Spring.StiffnessMediumLow), 0.7f), exit = fadeOut() + scaleOut(targetScale = 0.92f)) {
            last[0]?.let { GameOverCard(it, again, busy, { onAgain() }, other, onOther) { open = false } }
        }
    }
}

@Composable
internal fun GameOverCard(end: GameEnd, again: String, busy: Boolean, onAgain: () -> Unit, other: String?, onOther: () -> Unit, onClose: () -> Unit) {
    val glow = when (end.won) { true -> Color(0xFFFFC53D); false -> Color(0xFF7D8CA8); null -> Color(0xFF4FB3A5) }
    Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) {}) {
        Column(Modifier.background(Brush.verticalGradient(0f to glow.copy(alpha = 0.34f), 0.55f to Color.Transparent)).padding(Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                end.seats.forEachIndexed { i, s -> Seat(s, if (end.won == null) 72.dp else if (i == 0) 92.dp else 52.dp, crown = end.won != null && i == 0, glow) }
            }
            Text(end.title, Modifier.padding(top = Space.lg), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(end.line, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (end.coins != null && end.coins != 0L) Row(Modifier.padding(top = Space.lg).clip(CircleShape).background(CoinGold.copy(alpha = 0.2f)).padding(start = 8.dp, end = Space.lg, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CoinMark(28.dp)
                Text((if (end.coins > 0) "+" else "−") + coins(kotlin.math.abs(end.coins)) + " coins", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(Space.xl))
            ProfileButton(again, onAgain, Modifier.fillMaxWidth(), primary = true, enabled = !busy)
            Spacer(Modifier.height(Space.sm))
            if (other != null) { ProfileButton(other, onOther, Modifier.fillMaxWidth(), primary = false); Spacer(Modifier.height(Space.sm)) }
            Text("See the board", Modifier.clip(CircleShape).clickable(onClick = onClose).padding(horizontal = Space.lg, vertical = 12.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Seat(s: EndSeat, size: Dp, crown: Boolean, glow: Color) = Box(contentAlignment = Alignment.TopCenter) {
    Box(Modifier.padding(top = if (crown) 26.dp else 0.dp).size(size).then(if (crown) Modifier.border(4.dp, glow, CircleShape).padding(7.dp) else Modifier.graphicsLayer { alpha = 0.8f }), contentAlignment = Alignment.Center) {
        val inner = if (crown) size - 14.dp else size
        if (s.phone) Box(Modifier.size(inner).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) { Icon(PorchIcons.Bot, s.name, Modifier.size(inner * 0.55f)) }
        else Avatar(s.picture, s.name, inner)
    }
    if (crown) Canvas(Modifier.size(50.dp, 36.dp)) { crown() }
}

private fun DrawScope.crown() {
    val w = size.width; val h = size.height
    val path = Path().apply { moveTo(w * 0.14f, h * 0.9f); lineTo(w * 0.06f, h * 0.3f); lineTo(w * 0.31f, h * 0.55f); lineTo(w * 0.5f, h * 0.12f); lineTo(w * 0.69f, h * 0.55f); lineTo(w * 0.94f, h * 0.3f); lineTo(w * 0.86f, h * 0.9f); close() }
    drawPath(path, Color(0xFFB87400), style = Stroke(w * 0.1f, join = StrokeJoin.Round))
    drawPath(path, Brush.verticalGradient(listOf(Color(0xFFFFE28A), Color(0xFFF5A800)))); drawPath(path, Brush.verticalGradient(listOf(Color(0xFFFFE28A), Color(0xFFF5A800))), style = Stroke(w * 0.04f, join = StrokeJoin.Round))
    for ((x, y) in listOf(0.06f to 0.28f, 0.5f to 0.1f, 0.94f to 0.28f)) drawCircle(Color(0xFFFFD75E), w * 0.055f, Offset(w * x, h * y))
    drawCircle(Color(0xFFE5484D), w * 0.06f, Offset(w * 0.5f, h * 0.68f))
}
