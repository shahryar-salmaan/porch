package com.porch.app.ui.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import kotlin.math.sqrt

// Tic-tac-toe and four in a row, redrawn (2 Jan 2027): marks are drawn by a hand, discs fall behind the board.

internal val XColor = Color(0xFF4C74F0)
internal val OColor = Color(0xFFEF5A5F)
private val XDeep = Color(0xFF2C4FC9)
private val ODeep = Color(0xFFC9343F)
private val DiscX = Color(0xFFFFC53D)
private val DiscXDeep = Color(0xFFD98E00)
private val DiscXLight = Color(0xFFFFE38A)
private val DiscO = Color(0xFFEF5350)
private val DiscODeep = Color(0xFFB3262E)
private val DiscOLight = Color(0xFFFF9A94)

/** What was put on the board since the last look, or null (the board you open, or a new game). */
internal fun justPut(before: String?, after: String): Int? =
    if (before == null || before.length != after.length) null else after.indices.filter { before[it] != after[it] }.singleOrNull()?.takeIf { before[it] == '.' }

/** A cross or a ring round [o], drawn as far as [t] (0..1): a cross is two strokes, one after the other. */
internal fun DrawScope.mark(x: Boolean, o: Offset, r: Float, t: Float, alpha: Float = 1f, plain: Color? = null) {
    val w = r * 0.42f
    val ink = Brush.linearGradient(if (plain != null) listOf(plain, plain) else if (x) listOf(lerp(XColor, Color.White, 0.18f), XDeep) else listOf(lerp(OColor, Color.White, 0.18f), ODeep), o - Offset(r, r), o + Offset(r, r))
    if (x) {
        fun line(a: Offset, b: Offset, p: Float) { if (p > 0f) drawLine(ink, a, a + (b - a) * p, w, StrokeCap.Round, alpha = alpha) }
        val d = r * 0.8f
        line(o + Offset(-d, -d), o + Offset(d, d), (t / 0.48f).coerceIn(0f, 1f)); line(o + Offset(d, -d), o + Offset(-d, d), ((t - 0.52f) / 0.48f).coerceIn(0f, 1f))
    } else if (t > 0f) drawArc(ink, -100f, 360f * t, false, o - Offset(r * 0.86f, r * 0.86f), Size(r * 1.72f, r * 1.72f), alpha, Stroke(w, cap = StrokeCap.Round))
}

@Composable
internal fun TicTacToeBoard(board: String, onMove: ((Int) -> Unit)?, win: List<Int>?, small: Boolean) {
    val shown = remember { arrayOf<String?>(null) }
    val new = remember(board) { justPut(shown[0], board).also { shown[0] = board } }
    val hand = remember(board) { Animatable(if (new == null || small) 1f else 0f) }
    val line = remember { Animatable(if (win == null) 0f else 1f) }
    LaunchedEffect(board) { if (hand.value < 1f) hand.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
    LaunchedEffect(win != null) { if (win == null) line.snapTo(0f) else if (line.value < 1f) { delay(260); line.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) } }
    val card = MaterialTheme.colorScheme.surfaceContainer; val rule = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.fillMaxWidth(if (small) 1f else 0.94f).aspectRatio(1f)) {
        Canvas(Modifier.fillMaxSize()) {
            if (!small) drawRoundRect(card, cornerRadius = CornerRadius(size.width * 0.09f))
            val edge = if (small) 0f else size.width * 0.05f; val c = (size.width - 2 * edge) / 3
            for (i in 1..2) { val p = edge + c * i; val a = edge + c * 0.1f; val b = size.width - edge - c * 0.1f; val w = size.width * 0.022f
                drawLine(rule, Offset(p, a), Offset(p, b), w, StrokeCap.Round); drawLine(rule, Offset(a, p), Offset(b, p), w, StrokeCap.Round) }
            fun mid(i: Int) = Offset(edge + c * (i % 3 + 0.5f), edge + c * (i / 3 + 0.5f))
            board.forEachIndexed { i, ch -> if (ch != '.') mark(ch == 'x', mid(i), c * 0.29f, if (i == new) hand.value else 1f, alpha = if (win != null && i !in win) 1f - 0.68f * line.value else 1f) }
            if (win != null && line.value > 0f) {
                // one thin stroke through the three, so the marks themselves are still seen
                val a = mid(win.first()); val b = mid(win.last()); val past = (b - a) * 0.17f; val from = a - past; val to = b + past
                val color = if (board[win.first()] == 'x') XDeep else ODeep
                drawLine(Color.White, from, from + (to - from) * line.value, c * 0.075f, StrokeCap.Round); drawLine(color, from, from + (to - from) * line.value, c * 0.04f, StrokeCap.Round)
            }
        }
        // a picture of the board takes no taps: they belong to the card it stands on
        if (!small) Column(Modifier.fillMaxSize()) {
            for (r in 0 until 3) Row(Modifier.weight(1f)) {
                for (k in 0 until 3) { val i = r * 3 + k; val ch = board[i]
                    Box(Modifier.weight(1f).fillMaxSize().semantics { contentDescription = "Row ${r + 1}, column ${k + 1}" + when (ch) { 'x' -> ", cross"; 'o' -> ", ring"; else -> "" } }
                        .then(if (onMove == null) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, null, enabled = ch == '.', onClickLabel = "Play row ${r + 1}, column ${k + 1}") { onMove(i) })) }
            }
        }
    }
}

/** How long a disc falls before it lands in [row]: further down takes longer, like a real one. */
internal fun fallMs(row: Int) = (165 * sqrt(row + 1.3)).toInt()
private val Falling = Easing { it * it }

/** One disc, with a ring pressed into it. */
internal fun DrawScope.disc(x: Boolean, o: Offset, r: Float, alpha: Float = 1f) {
    val main = if (x) DiscX else DiscO; val deep = if (x) DiscXDeep else DiscODeep; val light = if (x) DiscXLight else DiscOLight
    drawCircle(deep, r, o, alpha)
    drawCircle(Brush.linearGradient(listOf(light, main), o - Offset(r, r), o + Offset(r * 0.6f, r * 0.6f)), r * 0.93f, o, alpha)
    drawCircle(deep, r * 0.66f, o, alpha * 0.5f); drawCircle(Brush.linearGradient(listOf(main, light), o - Offset(r, r) * 0.6f, o + Offset(r, r) * 0.6f), r * 0.6f, o + Offset(0f, r * 0.03f), alpha)
}

@Composable
internal fun FourBoard(board: String, onMove: ((Int) -> Unit)?, last: Int?, win: List<Int>?, small: Boolean) {
    val shown = remember { arrayOf<String?>(null) }
    val new = remember(board) { justPut(shown[0], board).also { shown[0] = board } }
    val drop = remember(board) { Animatable(if (new == null || small) 0f else 1f) }       // 1: above the board, 0: in its place
    val lit = remember { Animatable(if (win == null) 0f else 1f) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(board) {
        if (new == null || drop.value == 0f) return@LaunchedEffect
        val row = new / 7; val one = 1f / (row + 1.3f)
        drop.animateTo(0f, tween(fallMs(row), easing = Falling)); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (row > 0) { drop.animateTo(0.3f * one, tween(85, easing = LinearOutSlowInEasing)); drop.animateTo(0f, tween(85, easing = Falling)) }
        drop.animateTo(0.08f * one, tween(45)); drop.animateTo(0f, tween(45))
    }
    LaunchedEffect(win != null) { if (win == null) lit.snapTo(0f) else if (lit.value < 1f) { delay(620); lit.animateTo(1f, tween(500, easing = LinearEasing)) } }
    var aim by remember(board) { mutableStateOf<Int?>(null) }
    val mine = board.count { it == 'x' } == board.count { it == 'o' }
    Box(Modifier.fillMaxWidth().aspectRatio(if (small) 7f / 6f else 7f / 6.25f)) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = size.width * 0.022f; val c = (size.width - 2 * pad) / 7; val r = c * 0.41f; val tall = pad * 2 + c * 6
            fun mid(i: Int) = Offset(pad + c * (i % 7 + 0.5f), pad + c * (i / 7 + 0.5f))
            val round = CornerRadius(size.width * 0.06f)
            if (!small) drawRoundRect(Color(0xFF1C2F80), Offset(0f, c * 0.2f), Size(size.width, tall - c * 0.02f), round)   // how thick it is
            drawRoundRect(Color(0xFF16245C), Offset(pad / 2, pad / 2), Size(size.width - pad, tall - pad), round)
            aim?.let { col -> GameLogic.landing("four", board, col)?.let { i -> drawRect(Color.White.copy(alpha = 0.10f), Offset(pad + c * col, pad), Size(c, c * 6)); disc(mine, mid(i), r, 0.45f) } }
            board.forEachIndexed { i, ch -> if (ch != '.') {
                val o = mid(i); val high = if (i == new) (i / 7 + 1.3f) * c * drop.value else 0f
                disc(ch == 'x', o - Offset(0f, high), r * 1.06f)
                if (win != null && i !in win) drawCircle(Color(0xFF16245C).copy(alpha = 0.62f * lit.value), r * 1.06f, o)
            } }
            // the board stands in front of the discs, with its holes cut out
            val front = Path().apply {
                fillType = PathFillType.EvenOdd
                addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(0f, 0f, size.width, tall), round))
                for (i in 0 until 42) mid(i).let { addOval(Rect(it, r)) }
            }
            drawPath(front, Brush.verticalGradient(listOf(Color(0xFF4E74EE), Color(0xFF3350C4)), endY = tall))
            if (!small) for (i in 0 until 42) mid(i).let { o ->
                drawCircle(Color(0xFF22389A), r, o, style = Stroke(c * 0.05f)); drawArc(Color.White.copy(alpha = 0.28f), 20f, 140f, false, o - Offset(r, r) * 1.04f, Size(r, r) * 2.08f, style = Stroke(c * 0.035f, cap = StrokeCap.Round)) }
            if (last != null && !small && win == null && drop.value == 0f) drawCircle(Color.White.copy(alpha = 0.95f), c * 0.09f, mid(last))
            win?.forEachIndexed { n, i ->
                val t = (lit.value * 2.2f - n * 0.3f).coerceIn(0f, 1f)
                if (t > 0f) { drawCircle(Color.White.copy(alpha = t), r * (1.25f - 0.2f * t), mid(i), style = Stroke(c * 0.09f)) }
            }
        }
        if (!small) Row(Modifier.fillMaxSize()) {
            for (col in 0 until 7) {
                val touch = remember { MutableInteractionSource() }; val pressed by touch.collectIsPressedAsState()
                LaunchedEffect(pressed) { if (pressed) aim = col else if (aim == col) aim = null }
                Box(Modifier.weight(1f).fillMaxSize().semantics { contentDescription = "Column ${col + 1}" }
                    .then(if (onMove == null) Modifier else Modifier.clickable(touch, null, onClickLabel = "Drop in column ${col + 1}") { onMove(col) }))
            }
        }
    }
}
