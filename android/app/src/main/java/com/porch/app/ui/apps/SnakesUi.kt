package com.porch.app.ui.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.porch.app.data.TableGame
import com.porch.app.data.TableLast
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.roundToInt

private const val STEP_MS = 135
private const val CLIMB_MS = 720
private const val SLIDE_MS = 980
/** The strip under the board, where everyone starts, in squares. */
private const val STRIP = 0.95f

/** How long a piece is on its way after this roll. */
internal fun snakesTravel(l: TableLast?): Int = if (l == null || l.what != "roll") 0 else (l.step - l.from) * STEP_MS + (if (l.to > l.step) CLIMB_MS else if (l.to < l.step) SLIDE_MS + 120 else 0)

/** A snake's line from its head to its tail, in squares: it winds, more in the middle than at its ends. */
internal fun snakeLine(head: Int, tail: Int): List<Offset> {
    val (hx, hy) = Snakes.spot(head); val (tx, ty) = Snakes.spot(tail); val dx = tx - hx; val dy = ty - hy; val long = hypot(dx, dy)
    val waves = (long / 2.6f).roundToInt().coerceAtLeast(1); val side = if (head % 2 == 0) 1f else -1f
    return (0..60).map { i -> val t = i / 60f; val w = sin(t * waves * 2 * PI.toFloat()) * 0.36f * side * sin(t * PI.toFloat()).coerceIn(0f, 1f).let { kotlin.math.sqrt(it) }
        Offset(hx + dx * t - dy / long * w, hy + dy * t + dx / long * w) }
}

private val SnakeColors = listOf(Color(0xFF3FA65A) to Color(0xFFB9E36B), Color(0xFFD9486E) to Color(0xFFFFC2C9), Color(0xFF6B5BD6) to Color(0xFFC9BEFF), Color(0xFF1F9AA8) to Color(0xFFA9F0E4))

private fun DrawScope.board(words: TextMeasurer) {
    val c = size.width / 10; val round = CornerRadius(c * 0.42f)
    drawRoundRect(Color(0xFF8C5A34), Offset(-c * 0.09f, -c * 0.09f), Size(size.width + c * 0.18f, c * 10.24f), CornerRadius(c * 0.5f))
    val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, c * 10, round)) }
    val style = TextStyle(fontSize = (c * 0.25f).toSp(), fontWeight = FontWeight.Bold, color = Color(0xFF8A6A3E))
    drawContext.canvas.save(); drawContext.canvas.clipPath(clip)
    for (p in 1..100) { val (x, y) = Snakes.spot(p); val o = Offset((x - 0.5f) * c, (y - 0.5f) * c)
        drawRect(if (p == 100) Color(0xFFFFC53D) else if ((x.toInt() + y.toInt()) % 2 == 0) Color(0xFFFFF3D9) else Color(0xFFFFDC9A), o, Size(c + 0.6f, c + 0.6f))
        drawText(words.measure(if (p == 100) "100" else "$p", style), topLeft = o + Offset(c * 0.09f, c * 0.04f)) }
    drawContext.canvas.restore()
    val (ex, ey) = Snakes.spot(100); flag(Offset(ex * c, ey * c), c)
    Snakes.ladders.forEach { (a, b) -> ladder(Snakes.spot(a).let { Offset(it.first * c, it.second * c) }, Snakes.spot(b).let { Offset(it.first * c, it.second * c) }, c) }
    Snakes.snakes.entries.forEachIndexed { i, (h, t) -> snake(snakeLine(h, t).map { it * c }, c, SnakeColors[i % SnakeColors.size]) }
}

private fun DrawScope.flag(o: Offset, c: Float) {
    drawLine(Color(0xFF8A5A10), o + Offset(-c * 0.14f, c * 0.34f), o + Offset(-c * 0.14f, -c * 0.16f), c * 0.06f, StrokeCap.Round)
    drawPath(Path().apply { moveTo(o.x - c * 0.14f, o.y - c * 0.16f); lineTo(o.x + c * 0.26f, o.y + c * 0.0f); lineTo(o.x - c * 0.14f, o.y + c * 0.14f); close() }, Color(0xFFE5484D))
}

private fun DrawScope.ladder(a: Offset, b: Offset, c: Float) {
    val d = b - a; val long = d.getDistance(); val u = d / long; val n = Offset(-u.y, u.x) * (c * 0.19f); val from = a - u * (c * 0.18f); val to = b + u * (c * 0.18f)
    val shade = Offset(c * 0.05f, c * 0.07f)
    for (s in listOf(-1f, 1f)) drawLine(Color.Black.copy(alpha = 0.16f), from + n * s + shade, to + n * s + shade, c * 0.1f, StrokeCap.Round)
    val rungs = (long / (c * 0.42f)).toInt()
    for (i in 0..rungs) { val p = a + d * (i / rungs.toFloat()); drawLine(Color(0xFF6E4420), p - n, p + n, c * 0.1f); drawLine(Color(0xFFD9A066), p - n - Offset(0f, c * 0.012f), p + n - Offset(0f, c * 0.012f), c * 0.055f) }
    for (s in listOf(-1f, 1f)) { drawLine(Color(0xFF6E4420), from + n * s, to + n * s, c * 0.115f, StrokeCap.Round); drawLine(Color(0xFFC98B4E), from + n * s, to + n * s, c * 0.07f, StrokeCap.Round); drawLine(Color(0xFFEFC48E), from + n * s - Offset(c * 0.012f, 0f), to + n * s - Offset(c * 0.012f, 0f), c * 0.02f, StrokeCap.Round) }
}

/** For the game's tile: one ladder, one snake. */
internal fun DrawScope.snakesArt(o: Offset, h: Float) {
    val c = h * 0.34f
    ladder(o + Offset(h * 0.18f, h * 0.36f), o + Offset(h * 0.42f, -h * 0.34f), c)
    val a = o + Offset(-h * 0.1f, -h * 0.3f); val b = o + Offset(-h * 0.42f, h * 0.36f); val d = b - a; val n = Offset(-d.y, d.x)
    snake((0..60).map { i -> val t = i / 60f; a + d * t + n * (sin(t * 2 * PI.toFloat() * 1.25f) * 0.2f) }, c, SnakeColors[0])
}

private fun DrawScope.snake(l: List<Offset>, c: Float, color: Pair<Color, Color>) {
    val (main, light) = color; val dark = Color(main.red * 0.55f, main.green * 0.55f, main.blue * 0.55f)
    fun wide(i: Int) = c * (0.1f + 0.2f * sin(((1f - i / 60f) * 0.86f + 0.08f) * PI.toFloat() * 0.62f))
    fun body(more: Float, color: Color, by: Offset = Offset.Zero) { for (i in 0 until l.size - 1) drawLine(color, l[i] + by, l[i + 1] + by, wide(i) * (if (i > 50) (62 - i) / 12f else 1f) + more, StrokeCap.Round) }
    body(c * 0.05f, Color.Black.copy(alpha = 0.13f).compositeOn(), Offset(c * 0.05f, c * 0.08f))
    body(c * 0.06f, dark); body(0f, main)
    // spots along its back
    for (i in 6..52 step 5) drawCircle(light, wide(i) * 0.24f, l[i])
    val head = l[0]; val way = l[0] - l[4]; val turn = atan2(way.y, way.x) * 180f / PI.toFloat()
    rotate(turn, head) {
        val r = c * 0.2f
        // tongue, head, eyes
        drawLine(Color(0xFFD81E3A), head + Offset(r * 1.2f, 0f), head + Offset(r * 1.9f, 0f), c * 0.035f); drawLine(Color(0xFFD81E3A), head + Offset(r * 1.85f, 0f), head + Offset(r * 2.2f, -r * 0.28f), c * 0.03f, StrokeCap.Round); drawLine(Color(0xFFD81E3A), head + Offset(r * 1.85f, 0f), head + Offset(r * 2.2f, r * 0.28f), c * 0.03f, StrokeCap.Round)
        drawOval(dark, head + Offset(-r * 1.15f, -r * 1.05f), Size(r * 2.6f, r * 2.1f)); drawOval(Brush.verticalGradient(listOf(light, main), head.y - r * 1.6f, head.y + r * 0.6f), head + Offset(-r, -r * 0.9f), Size(r * 2.3f, r * 1.8f))
        for (s in listOf(-1f, 1f)) { drawCircle(Color.White, r * 0.36f, head + Offset(r * 0.35f, s * r * 0.5f)); drawCircle(Color(0xFF1B1B1F), r * 0.19f, head + Offset(r * 0.47f, s * r * 0.5f)) }
    }
}
/** One flat grey for a shadow made of many short lines: see-through ones would show every joint. */
private fun Color.compositeOn() = Color(0xFFD8BC84)

/** The board with everyone's piece. A piece walks square by square, climbs the ladder or slides down along the snake. */
@Composable
internal fun SnakesBoard(places: List<Int>, out: Set<Int>, last: TableLast?, turn: Int?) {
    val words = rememberTextMeasurer(128)
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(10f / (10f + STRIP))) {
        val cell = maxWidth / 10
        Canvas(Modifier.fillMaxSize()) { board(words) }
        places.forEachIndexed { i, p -> if (i !in out) SnakesPiece(i, p, last, cell, places.count { it == p && p > 0 }.let { n -> if (n < 2) 0f else (places.take(i).count { it == p } - (n - 1) / 2f) * 0.3f }, i == turn) }
    }
}

@Composable
private fun SnakesPiece(seat: Int, place: Int, last: TableLast?, cell: androidx.compose.ui.unit.Dp, beside: Float, mine: Boolean) {
    fun at(p: Int) = if (p == 0) Offset(0.75f + seat * 0.85f, 10f + STRIP * 0.56f) else Snakes.spot(p).let { Offset(it.first, it.second) }
    val shown = remember { intArrayOf(place) }
    val pos = remember { Animatable(at(place), Offset.VectorConverter) }; val up = remember { Animatable(0f) }; val spin = remember { Animatable(0f) }
    LaunchedEffect(place, last) {
        val from = shown[0]; if (from == place) return@LaunchedEffect
        shown[0] = place
        if (last == null || last.by != seat || last.to != place || last.from != from) { pos.animateTo(at(place), tween(420)); return@LaunchedEffect }
        for (p in from + 1..last.step) {
            GameSounds.play(GameSound.Hop, 1f + 0.05f * (p - from))
            kotlinx.coroutines.coroutineScope {
                launch { pos.animateTo(at(p), tween(STEP_MS, easing = LinearEasing)) }
                up.animateTo(0.42f, tween(STEP_MS / 2)); up.animateTo(0f, tween(STEP_MS / 2))
            }
        }
        if (place > last.step) {
            GameSounds.play(GameSound.Home); pos.animateTo(at(place), tween(CLIMB_MS, easing = FastOutSlowInEasing))
        } else if (place < last.step) {
            GameSounds.play(GameSound.Back)
            val line = snakeLine(last.step, place); val t = Animatable(0f)
            kotlinx.coroutines.coroutineScope {
                launch { spin.animateTo(360f, tween(SLIDE_MS, easing = FastOutSlowInEasing)); spin.snapTo(0f) }
                t.animateTo(1f, tween(SLIDE_MS, easing = FastOutSlowInEasing)) { val k = (value * 60).coerceIn(0f, 60f); val a = line[k.toInt()]; val b = line[(k.toInt() + 1).coerceAtMost(60)]; launch { pos.snapTo(a + (b - a) * (k % 1f)) } }
            }
            pos.snapTo(at(place))
        }
    }
    val box = cell * 1.9f
    Canvas(Modifier.zIndex(if (mine) 2f else 1f).offset { val c = cell.toPx(); val b = box.toPx(); IntOffset(((pos.value.x + beside) * c - b / 2).roundToInt(), (pos.value.y * c - b * 0.72f).roundToInt()) }
        .size(box).semantics { contentDescription = "${LudoColorNames[seat]} piece on ${if (place == 0) "start" else "$place"}" }) {
        val foot = Offset(size.width / 2, size.height * 0.84f); val c = cell.toPx()
        if (spin.value == 0f) pawn(foot, c * 1.12f, seat, up.value * c) else rotate(spin.value, foot - Offset(0f, c * 0.5f)) { pawn(foot, c * 1.12f, seat, 0f) }
    }
}

/** The whole table: what is happening, the others, the board, and you with your dice. [me]: your place in the list. */
@Composable
internal fun SnakesTable(g: TableGame, infos: List<LudoSeatInfo>, me: Int, headline: String, dice: Int?, rolling: Boolean, canRoll: Boolean, onRoll: () -> Unit) {
    val rolled = remember(g.id) { mutableStateMapOf<Int, Int>() }
    val turn = g.turn.takeIf { g.status == "playing" }
    LaunchedEffect(turn, dice, rolling) { if (turn != null && dice != null && !rolling) rolled[turn] = dice }
    Column(Modifier.fillMaxWidth()) {
        GameHeadline(headline)
        @Composable fun RowScope.Seat(i: Int, end: Boolean) { val active = i == turn
            PlayerCard(i, infos[i], active, 0, (if (active) dice else null) ?: rolled[i], rolling, canRoll, end, onRoll, Modifier.weight(if (active) 1.45f else 1f),
                under = { val p = g.places!![i]; Text(if (p == 0) "Start" else "Square $p", style = MaterialTheme.typography.labelMedium, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) }) }
        // you are always at the bottom left
        val others = g.players.indices.filter { it != me }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) { others.take(2).forEachIndexed { k, i -> Seat(i, k == 1 || others.size == 1) } }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth()) { SnakesBoard(g.places.orEmpty(), g.players.indices.filter { g.players[it] in g.outPlayers }.toSet(), g.last, turn) }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) { Seat(me, false); others.getOrNull(2)?.let { Seat(it, true) } }
    }
}
