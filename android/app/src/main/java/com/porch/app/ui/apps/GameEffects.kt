package com.porch.app.ui.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.porch.app.data.SlowPhone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Small bits flying away from [o] with a ring round them. [t]: 0 at the start, 1 when it is over. */
internal fun DrawScope.burst(o: Offset, reach: Float, color: Color, t: Float, bits: Int = 10) {
    if (t <= 0f || t >= 1f) return
    val out = 1f - (1f - t) * (1f - t) * (1f - t); val fade = (1f - t) * (1f - t * 0.3f)
    drawCircle(color.copy(alpha = 0.55f * fade), reach * (0.25f + 0.65f * out), o, style = Stroke(reach * 0.14f * (1f - t)))
    for (i in 0 until bits) {
        val a = (2 * PI * i / bits + 0.3).toFloat(); val far = reach * (0.3f + (0.55f + 0.25f * (i % 3)) * out)
        drawCircle(if (i % 2 == 0) color.copy(alpha = fade) else Color.White.copy(alpha = fade), reach * (0.11f - 0.02f * (i % 3)) * (1f - 0.6f * t), o + Offset(far * cos(a), far * sin(a) + reach * 0.35f * t * t))
    }
}

/** A win you were there for: paper falls over the whole screen once. [GameEndSounds] counts it up. */
internal object GameShow { var wins by mutableIntStateOf(0) }

private class Paper(val x: Float, val late: Float, val fall: Float, val sway: Float, val turn: Float, val size: Float, val color: Color)
private val PaperColors = LudoColors + listOf(Color(0xFFFF8FB8), Color(0xFF6FD3E8))

/** The falling paper. It only draws: taps go through to the game. */
@Composable
internal fun WinShower() {
    val seen = remember { intArrayOf(GameShow.wins) }
    val at = remember { Animatable(1f) }
    val paper = remember(GameShow.wins) {
        val r = Random(GameShow.wins)
        List(if (SlowPhone.yes) 30 else 80) { Paper(r.nextFloat(), r.nextFloat() * 0.35f, 0.75f + r.nextFloat() * 0.6f, r.nextFloat() * 2f - 1f, r.nextFloat() * 1080f - 540f, 0.7f + r.nextFloat() * 0.7f, PaperColors.random(r)) }
    }
    LaunchedEffect(GameShow.wins) {
        if (GameShow.wins == seen[0]) return@LaunchedEffect
        seen[0] = GameShow.wins
        at.snapTo(0f); at.animateTo(1f, tween(3200, easing = LinearEasing))
    }
    Canvas(Modifier.fillMaxSize()) { paperFalls(paper.size, at.value) { i -> paper[i] } }
}

private fun DrawScope.paperFalls(n: Int, t: Float, one: (Int) -> Paper) {
    if (t >= 1f) return
    val w = size.width * 0.022f
    for (i in 0 until n) {
        val p = one(i); val own = ((t - p.late) / (1f - p.late)).coerceIn(0f, 1f)
        if (own <= 0f) continue
        val y = -0.05f + 1.25f * own * p.fall; val x = p.x + 0.05f * p.sway * sin(own * 9f)
        val o = Offset(x * size.width, y * size.height)
        val flat = 0.25f + 0.75f * kotlin.math.abs(cos(own * 12f + i))
        rotate(p.turn * own, o) { drawRect(p.color.copy(alpha = ((1f - own) * 4f).coerceIn(0f, 1f)), o - Offset(w * p.size / 2, w * p.size * flat), Size(w * p.size, w * 2f * p.size * flat)) }
    }
}
