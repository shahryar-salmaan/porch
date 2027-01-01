package com.porch.app.ui.apps

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlin.math.cos
import kotlin.math.sin

/**
 * Buy, then "Yes, buy": two buttons that stay where they are, only their words change (before, a third one pushed
 * everything up and down). Holding the first for a moment buys at once. The watcher never takes a touch or pays by
 * itself: only a finished press buys, never a timer.
 */
@Composable
internal fun ShopPurchase(price: Long, busy: Boolean, enough: Boolean, buy: () -> Unit, give: () -> Unit) {
    var review by remember { mutableStateOf(false) }
    var asked by remember { mutableLongStateOf(0L) }
    var holding by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val fill = animateFloatAsState(if (holding) 1f else 0f, tween(if (holding) 700 else 90, easing = LinearEasing), label = "hold")
    val watch = Modifier.pointerInput(price, busy, enough, review) {
        if (busy || !enough || review || price == 0L) return@pointerInput
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                ready = false
                holding = true
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val p = event.changes.firstOrNull { it.id == down.id }
                    if (p == null || event.changes.size > 1 || p.position.x !in 0f..size.width.toFloat() || p.position.y !in 0f..size.height.toFloat()) break
                    if (!p.pressed) {
                        ready = p.uptimeMillis - down.uptimeMillis >= 700L
                        awaitPointerEvent(PointerEventPass.Final)
                        break
                    }
                    if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                }
                holding = false
                ready = false
            }
        } finally {
            holding = false
            ready = false
        }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(50))) {
        DialogConfirm({
            val now = android.os.SystemClock.uptimeMillis()
            when {
                busy -> Unit
                price == 0L || ready -> buy()
                !review -> { review = true; asked = now }
                now - asked > 350 -> buy()   // a quick double tap isn't a yes
            }
        }, Modifier.fillMaxWidth().then(watch), enabled = enough) {
            AnimatedContent(if (busy) 2 else if (review) 1 else 0, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, contentAlignment = Alignment.Center, label = "buy") { step ->
                if (step == 2) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                    Text("Buying…")
                } else Text(if (price == 0L) "Get it free" else (if (step == 1) "Yes, buy" else "Buy") + " for ${coins(price)} coins")
            }
        }
        if (holding) Box(Modifier.matchParentSize().graphicsLayer {
            transformOrigin = TransformOrigin(0f, .5f)
            scaleX = fill.value
        }.background(MaterialTheme.colorScheme.onPrimary.copy(alpha = .16f)))
    }
    val asking = review && !busy
    DialogCancel({ if (asking) review = false else give() }, Modifier.fillMaxWidth(), enabled = !busy && (asking || enough)) { Text(if (asking) "Not now" else "Give to a friend") }
}

/** What you look at, with a little jump and light around it the moment it becomes yours. */
@Composable
internal fun JustBought(yes: Boolean, what: @Composable () -> Unit) {
    val jump = remember { Animatable(1f) }
    val light = remember { Animatable(0f) }
    LaunchedEffect(yes) {
        if (!yes) return@LaunchedEffect
        jump.snapTo(0.94f)
        jump.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 320f))
    }
    LaunchedEffect(yes) { if (yes) light.animateTo(1f, tween(900, easing = LinearOutSlowInEasing)) }
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer { scaleX = jump.value; scaleY = jump.value }) { what() }
        if (yes) Canvas(Modifier.matchParentSize()) {
            val t = light.value
            if (t < 1f) repeat(22) { i ->
                val way = i * 2.399963f   // the golden angle: spread evenly, never in rows
                val far = 0.55f + (i % 5) * 0.12f
                val at = Offset(center.x + cos(way) * size.width * 0.5f * far * t, center.y + sin(way) * size.height * 0.62f * far * t + 14.dp.toPx() * t * t)
                drawCircle(sparks[i % sparks.size], (if (i % 3 == 0) 4.dp else 2.5.dp).toPx() * (1f - t * 0.6f), at, alpha = (1f - t).coerceIn(0f, 1f))
            }
        }
    }
}
private val sparks = listOf(CoinGold, Color(0xFFFFE08A), Color(0xFF7CC4FF), Color(0xFFFF9EC4))

/** In the buttons' place once it is paid. The coins count down to what is left. */
@Composable
internal fun ColumnScope.BoughtWords(title: String, about: String, left: Long, onDone: () -> Unit) {
    Row(Modifier.padding(top = Space.sm).semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(28.dp).background(WalletGreen, CircleShape), contentAlignment = Alignment.Center) { Icon(PorchIcons.Check, null, Modifier.size(18.dp), tint = Color.White) }
        Text(title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
    Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    val shown by androidx.compose.animation.core.animateIntAsState(left.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), tween(700), label = "coins left")
    Row(Modifier.padding(vertical = Space.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CoinMark(20.dp); Text("${coins(shown.toLong())} left", fontWeight = FontWeight.SemiBold)
    }
    DialogConfirm(onDone, Modifier.fillMaxWidth()) { Text("Done") }
}
