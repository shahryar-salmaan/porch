package com.porch.app.ui.apps

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Ludo's drawings, all Porch's own: the board, a pawn that stands up, and a dice that really has six sides.

val LudoColors = listOf(Color(0xFFE5484D), Color(0xFF2FA866), Color(0xFFF5B000), Color(0xFF3E63DD))
val LudoColorNames = listOf("Red", "Green", "Yellow", "Blue")
private val LudoDark = listOf(Color(0xFFA81F2A), Color(0xFF14693C), Color(0xFFC07A00), Color(0xFF2340A0))
private val LudoLight = listOf(Color(0xFFFF8A85), Color(0xFF6FD79B), Color(0xFFFFD964), Color(0xFF86A4FF))
private val Table = Color(0xFFF3EBDD)
private val TileEdge = Color(0xFFD5C9B5)
private val Star = Color(0xFFCDBFA8)
/** A colour nobody plays with stands back, so you see at once who is at the table. */
private fun quiet(c: Color, plays: Boolean) = if (plays) c else lerp(c, Color(0xFFD9CFBF), 0.78f)

/** Everything on the board that never moves. [playing]: the colours at the table. */
internal fun DrawScope.ludoBoard(playing: Set<Int>, mine: Int?) {
    val c = size.width / 15f
    val g = c * 0.05f
    drawRect(Table)
    fun box(x: Float, y: Float, w: Float, h: Float, color: Color, r: Float) = drawRoundRect(color, Offset(x * c, y * c), Size(w * c, h * c), CornerRadius(r * c))
    for (place in 0..3) {
        val seat = Ludo.seatAt(place, mine); val plays = seat in playing
        val (x, y) = Ludo.yard(place).let { (a, b) -> a.toFloat() to b.toFloat() }
        val main = quiet(LudoColors[seat], plays); val deep = quiet(LudoDark[seat], plays); val light = quiet(LudoLight[seat], plays)
        // a coloured tray with a thin light edge, and a court sunk into it
        box(x + 0.1f, y + 0.1f, 5.8f, 5.8f, deep, 0.9f)
        drawRoundRect(Brush.linearGradient(listOf(light, main, main), Offset(x * c, y * c), Offset((x + 6) * c, (y + 6) * c)), Offset((x + 0.1f) * c, (y + 0.1f) * c), Size(5.8f * c, 5.64f * c), CornerRadius(0.9f * c))
        box(x + 0.85f, y + 0.82f, 4.3f, 4.3f, deep.copy(alpha = 0.55f), 0.95f)
        box(x + 0.85f, y + 0.92f, 4.3f, 4.3f, lerp(Color.White, main, if (plays) 0.13f else 0.05f), 0.95f)
        for (k in 0..3) {
            val o = Offset((x + 2f + (k % 2) * 2f) * c, (y + 2f + (k / 2) * 2f) * c)
            drawCircle(deep.copy(alpha = 0.35f), c * 0.74f, o)
            drawCircle(lerp(Color.White, main, 0.34f), c * 0.74f, o + Offset(0f, c * 0.07f))
            drawCircle(lerp(Color.White, main, 0.22f), c * 0.6f, o + Offset(0f, c * 0.07f))
        }
    }
    // the way round: tiles with a little thickness
    fun tile(col: Int, row: Int, face: Color, edge: Color) {
        drawRoundRect(edge, Offset(col * c + g, row * c + g), Size(c - 2 * g, c - 2 * g), CornerRadius(c * 0.2f))
        drawRoundRect(face, Offset(col * c + g, row * c + g), Size(c - 2 * g, c - 2 * g - c * 0.07f), CornerRadius(c * 0.2f))
    }
    Ludo.track.forEachIndexed { i, (col, row) ->
        val start = i % 13 == 0; val seat = Ludo.seatAt(i / 13, mine); val plays = seat in playing
        if (start) tile(col, row, quiet(LudoColors[seat], plays), quiet(LudoDark[seat], plays)) else tile(col, row, Color.White, TileEdge)
        if (Ludo.safe(i)) star(Offset((col + 0.5f) * c, (row + 0.48f) * c), c * 0.3f, if (start) Color.White.copy(alpha = 0.92f) else Star)
    }
    for (place in 0..3) {
        val seat = Ludo.seatAt(place, mine); val plays = seat in playing
        Ludo.homeColumn(place).forEach { (col, row) -> tile(col, row, quiet(LudoColors[seat], plays), quiet(LudoDark[seat], plays)) }
        // the little arrow where this colour turns in
        val (col, row) = when (place) { 0 -> 0 to 7; 1 -> 7 to 0; 2 -> 14 to 7; else -> 7 to 14 }
        arrow(Offset((col + 0.5f) * c, (row + 0.47f) * c), c * 0.24f, place, quiet(LudoColors[seat], plays))
    }
    // home: four sides, each a little lighter towards its edge
    val mid = Offset(7.5f * c, 7.5f * c); val a = 6.06f * c; val b = 8.94f * c
    val corners = listOf(Offset(a, a), Offset(b, a), Offset(b, b), Offset(a, b))
    listOf(3 to 0, 0 to 1, 1 to 2, 2 to 3).forEachIndexed { place, (p, q) ->
        val seat = Ludo.seatAt(place, mine); val plays = seat in playing
        val side = Path().apply { moveTo(corners[p].x, corners[p].y); lineTo(corners[q].x, corners[q].y); lineTo(mid.x, mid.y); close() }
        drawPath(side, Brush.linearGradient(listOf(quiet(LudoLight[seat], plays), quiet(LudoColors[seat], plays), quiet(LudoDark[seat], plays)), (corners[p] + corners[q]) / 2f, mid))
        drawPath(side, Color.White.copy(alpha = 0.85f), style = Stroke(c * 0.06f, join = StrokeJoin.Round))
    }
}

private fun DrawScope.star(o: Offset, r: Float, color: Color) {
    val path = Path()
    for (p in 0 until 10) {
        val a = PI / 2 + p * PI / 5; val rr = if (p % 2 == 0) r else r * 0.5f
        val x = o.x + (rr * cos(a)).toFloat(); val y = o.y - (rr * sin(a)).toFloat()
        if (p == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color); drawPath(path, color, style = Stroke(r * 0.18f, join = StrokeJoin.Round))
}

private fun DrawScope.arrow(o: Offset, r: Float, place: Int, color: Color) {
    val (dx, dy) = when (place) { 0 -> 1f to 0f; 1 -> 0f to 1f; 2 -> -1f to 0f; else -> 0f to -1f }
    val path = Path().apply {
        moveTo(o.x - dx * r * 0.5f - dy * r, o.y - dy * r * 0.5f - dx * r); lineTo(o.x + dx * r * 0.7f, o.y + dy * r * 0.7f); lineTo(o.x - dx * r * 0.5f + dy * r, o.y - dy * r * 0.5f + dx * r)
    }
    drawPath(path, color, style = Stroke(r * 0.42f, join = StrokeJoin.Round, cap = androidx.compose.ui.graphics.StrokeCap.Round))
}

/** A pawn standing on [foot], [h] high. [lift]: how far it is off the board (its shadow stays there); [squash] under 1 presses it flat as it lands. */
internal fun DrawScope.pawn(foot: Offset, h: Float, seat: Int, lift: Float = 0f, squash: Float = 1f) {
    val main = LudoColors[seat]; val deep = LudoDark[seat]; val light = LudoLight[seat]
    val far = (lift / (h * 1.2f)).coerceIn(0f, 1f)
    val sw = h * (0.74f - 0.2f * far)
    drawOval(Color.Black.copy(alpha = 0.3f - 0.14f * far), Offset(foot.x - sw / 2 + h * 0.05f, foot.y - h * 0.09f), Size(sw, h * 0.24f))
    val y0 = foot.y - lift; val x = foot.x
    val w = h * (2f - squash); val t = h * squash
    fun body(grow: Float) = Path().apply {
        val b = 0.30f * w + grow; val n = 0.115f * w + grow
        moveTo(x - b, y0 - 0.09f * t)
        cubicTo(x - b, y0 + 0.07f * t + grow, x + b, y0 + 0.07f * t + grow, x + b, y0 - 0.09f * t)
        cubicTo(x + b, y0 - 0.26f * t - grow * 0.6f, x + n * 1.25f, y0 - 0.34f * t, x + n, y0 - 0.6f * t)
        lineTo(x - n, y0 - 0.6f * t)
        cubicTo(x - n * 1.25f, y0 - 0.34f * t, x - b, y0 - 0.26f * t - grow * 0.6f, x - b, y0 - 0.09f * t)
        close()
    }
    val head = Offset(x, y0 - 0.74f * t); val r = 0.215f * h
    val neck = Size(0.38f * w, 0.1f * t); val neckAt = Offset(x - neck.width / 2, y0 - 0.6f * t)
    // a white edge all round, so it stands out on its own colour too
    val e = h * 0.055f
    drawPath(body(e), Color.White); drawCircle(Color.White, r + e, head)
    drawOval(Color.White, neckAt - Offset(e, e), Size(neck.width + 2 * e, neck.height + 2 * e))
    drawPath(body(0f), Brush.horizontalGradient(0f to main, 0.32f to light, 0.55f to main, 1f to deep, startX = x - 0.3f * w, endX = x + 0.3f * w))
    drawOval(deep, neckAt + Offset(0f, h * 0.02f), neck)
    drawOval(lerp(main, light, 0.35f), neckAt, Size(neck.width, neck.height * 0.8f))
    drawCircle(Brush.radialGradient(0f to light, 0.45f to main, 1f to deep, center = head - Offset(r * 0.32f, r * 0.38f), radius = r * 1.55f), r, head)
    drawOval(Color.White.copy(alpha = 0.8f), head - Offset(r * 0.58f, r * 0.66f), Size(r * 0.52f, r * 0.36f))
}

// ------------------------------------------------------------ the dice

/** How a dice has to be turned (round x, round y) to show [n]. Opposite sides add up to seven, like on a real one. */
internal fun diceTurn(n: Int): Pair<Float, Float> = when (n) { 1 -> 0f to 0f; 6 -> 0f to 180f; 3 -> 0f to -90f; 4 -> 0f to 90f; 2 -> 90f to 0f; else -> -90f to 0f }

private class DiceSide(val n: Int, val out: FloatArray, val u: FloatArray, val v: FloatArray)
private fun f(a: Float, b: Float, c: Float) = floatArrayOf(a, b, c)
private val Sides = listOf(
    DiceSide(1, f(0f, 0f, 1f), f(1f, 0f, 0f), f(0f, 1f, 0f)), DiceSide(6, f(0f, 0f, -1f), f(-1f, 0f, 0f), f(0f, 1f, 0f)),
    DiceSide(3, f(1f, 0f, 0f), f(0f, 0f, -1f), f(0f, 1f, 0f)), DiceSide(4, f(-1f, 0f, 0f), f(0f, 0f, 1f), f(0f, 1f, 0f)),
    DiceSide(2, f(0f, 1f, 0f), f(1f, 0f, 0f), f(0f, 0f, -1f)), DiceSide(5, f(0f, -1f, 0f), f(1f, 0f, 0f), f(0f, 0f, 1f)),
)
private val Pips: Map<Int, List<Pair<Float, Float>>> = (-0.48f to 0.48f).let { (a, b) -> mapOf(
    1 to listOf(0f to 0f), 2 to listOf(a to a, b to b), 3 to listOf(a to a, 0f to 0f, b to b), 4 to listOf(a to a, b to a, a to b, b to b),
    5 to listOf(a to a, b to a, 0f to 0f, a to b, b to b), 6 to listOf(a to a, b to a, a to 0f, b to 0f, a to b, b to b)) }

/** How a side points after turning the dice: x right, y down, z towards you. Turned round y, then x, then seen a little from the front, so two more sides show. */
private fun turned(p: FloatArray, ax: Float, ay: Float, tip: Float): FloatArray {
    fun rx(q: FloatArray, a: Float): FloatArray { val s = sin(a); val c = cos(a); return f(q[0], q[1] * c - q[2] * s, q[1] * s + q[2] * c) }
    fun ry(q: FloatArray, a: Float): FloatArray { val s = sin(a); val c = cos(a); return f(q[0] * c + q[2] * s, q[1], -q[0] * s + q[2] * c) }
    fun rz(q: FloatArray, a: Float): FloatArray { val s = sin(a); val c = cos(a); return f(q[0] * c - q[1] * s, q[0] * s + q[1] * c, q[2]) }
    val rad = (PI / 180).toFloat()
    return rx(rz(rx(ry(p, ay * rad), ax * rad), -17f * tip * rad), 27f * tip * rad)
}

/** The side you see best after turning it by these angles. */
internal fun diceFront(ax: Float, ay: Float): Int = Sides.maxBy { turned(it.out, ax, ay, 1f)[2] }.n

/** The dice, turned by [ax] and [ay] degrees. [r]: half its edge. */
internal fun DrawScope.dice(o: Offset, r: Float, ax: Float, ay: Float, one: Color) {
    fun spot(p: FloatArray): Offset { val z = 1f / (1f - p[2] * 0.1f); return Offset(o.x + p[0] * r * z, o.y + p[1] * r * z) }
    fun add(a: FloatArray, b: FloatArray, kb: Float, c: FloatArray, kc: Float, ka: Float) = f(a[0] * ka + b[0] * kb + c[0] * kc, a[1] * ka + b[1] * kb + c[1] * kc, a[2] * ka + b[2] * kb + c[2] * kc)
    val seen = Sides.map { s -> Triple(s, turned(s.out, ax, ay, 1f), turned(s.u, ax, ay, 1f) to turned(s.v, ax, ay, 1f)) }.filter { it.second[2] > 0.04f }
    fun shade(n: FloatArray) = (n[0] * -0.38f + n[1] * -0.55f + n[2] * 0.74f).coerceIn(0f, 1f)
    // the body with its rounded edges, then each side on top of it
    seen.forEach { (_, n, uv) ->
        val path = Path(); val k = 0.8f
        listOf(-k to -k, k to -k, k to k, -k to k).forEachIndexed { i, (a, b) -> spot(add(n, uv.first, a, uv.second, b, k)).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
        path.close()
        val edge = lerp(Color(0xFFB9AE9C), Color(0xFFFFFFFF), 0.55f)
        drawPath(path, edge); drawPath(path, edge, style = Stroke(r * 0.4f, join = StrokeJoin.Round))
    }
    seen.forEach { (s, n, uv) ->
        val light = shade(n); val face = lerp(Color(0xFFC9BEAC), Color.White, (light * 1.15f).coerceIn(0f, 1f))
        val path = Path(); var first = true
        // a side with round corners
        for (corner in 0..3) for (step in 0..4) {
            val a = (corner * 90 + step * 22.5f) * (PI / 180).toFloat()
            val cx = if (corner == 0 || corner == 3) 0.6f else -0.6f; val cy = if (corner < 2) 0.6f else -0.6f
            val q = spot(add(n, uv.first, cx + 0.34f * cos(a), uv.second, cy + 0.34f * sin(a), 0.99f))
            if (first) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y); first = false
        }
        path.close(); drawPath(path, face)
        Pips.getValue(s.n).forEach { (a, b) ->
            val big = if (s.n == 1) 0.27f else 0.175f
            fun dot(size: Float) = Path().apply { for (i in 0 until 12) { val t = i * (PI / 6).toFloat(); val q = spot(add(n, uv.first, a + size * cos(t), uv.second, b + size * sin(t), 1f)); if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y) }; close() }
            drawPath(dot(big), lerp(if (s.n == 1) one else Color(0xFF2A2624), Color(0xFF8C8273), (1f - light) * 0.35f))
        }
    }
}

/** Is [a] the same turn as [b], give or take full rounds? */
internal fun sameTurn(a: Float, b: Float) = abs(((a - b) % 360f + 540f) % 360f - 180f) < 0.5f
