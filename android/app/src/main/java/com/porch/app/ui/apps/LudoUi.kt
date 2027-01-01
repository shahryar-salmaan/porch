package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.key
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Backend
import com.porch.app.data.Errors
import com.porch.app.data.LudoGame
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.theme.Space
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

// ---------------------------------------------------------------------------------------------
// Ludo, redrawn (091). One idea runs through it: you should always know whose turn it is and what
// to do. Each player has a card in their own corner; the dice sits on the card of the player whose
// turn it is; the pieces you can move bounce and glow, and the others fade back; pieces hop square
// by square so you can follow every move; one line at the top says what is happening.
// ---------------------------------------------------------------------------------------------

/** A player at the table: shown on their corner card. */
data class LudoSeatInfo(val name: String, val avatarUrl: String? = null, val out: Boolean = false, val isMe: Boolean = false, val phone: Boolean = false,
                        /** The name behind the picture, when the card says "You". */ val fullName: String = name)

/** The squares a piece passes through going from [from] to [to], for the hop animation. */
private fun ludoPath(place: Int, k: Int, from: Int, to: Int): List<Pair<Float, Float>> = when {
    to == -1 || from == to -> listOf(Ludo.spot(place, k, to))                 // sent home, or no move: straight there
    from == -1 -> listOf(Ludo.spot(place, k, 0))                              // out of the yard onto its start square
    to > from -> ((from + 1)..to).map { Ludo.spot(place, k, it) }
    else -> listOf(Ludo.spot(place, k, to))
}

/** How long one hop takes. */
internal const val HOP_MS = 145

/** How long the piece that moved is on its way, so what it lands on waits for it; null when nobody walked. */
internal fun walkTime(before: List<Int>?, after: List<Int>): Int? {
    if (before == null || before.size != after.size) return null
    val i = after.indices.firstOrNull { after[it] > before[it] } ?: return null
    return if (before[i] == -1) 320 else (after[i] - before[i]) * HOP_MS
}

/** Several pieces on one square stand close together, each a little smaller. Where the [n]th of [of] stands, and how big it is. */
internal fun standing(n: Int, of: Int): Triple<Float, Float, Float> = when {
    of <= 1 -> Triple(0f, 0f, 1f)
    of == 2 -> Triple(if (n == 0) -0.21f else 0.21f, 0f, 0.84f)
    of == 3 -> Triple(floatArrayOf(-0.24f, 0.24f, 0f)[n], if (n == 2) 0.17f else -0.13f, 0.74f)
    else -> Triple(if (n % 2 == 0) -0.23f else 0.23f, -0.2f + 0.3f * (n / 2), 0.66f)
}

private class Boom(val x: Float, val y: Float, val color: Color, val big: Boolean) { val t = Animatable(0f) }

/**
 * The board. [movable] are the pieces (player * 4 + k) you may move now: they bounce in a ring of light,
 * and the rest of your pieces fade back. A tap anywhere near a movable piece calls [onPick].
 * [mine]: your colour, which sits at the bottom left, nearest to you; the others keep their order around the table.
 * [turn]: the colour whose turn it is; its corner glows.
 */
@Composable
fun LudoBoard(seats: List<Int>, pieces: List<Int>, movable: Set<Int>, mine: Int? = null, turn: Int? = null, onPick: (player: Int, piece: Int) -> Unit) {
    val choosing = movable.isNotEmpty()
    val bounce = if (choosing) rememberInfiniteTransition(label = "bounce").animateFloat(0f, 1f,
        infiniteRepeatable(tween(430, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bounce") else null
    val shown = remember { arrayOf<List<Int>?>(null) }
    val before = remember(pieces) { shown[0].also { shown[0] = pieces } }
    val walk = remember(pieces) { walkTime(before, pieces) }
    val booms = remember { androidx.compose.runtime.mutableStateListOf<Boom>() }
    LaunchedEffect(pieces) { whatHappened(seats, before, pieces, mine, walk) { b -> booms += b; launch { b.t.animateTo(1f, tween(if (b.big) 900 else 560, easing = androidx.compose.animation.core.LinearEasing)); booms -= b } } }
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val cell: Dp = maxWidth / 15
        val round = RoundedCornerShape(cell * 1.05f)
        Canvas(Modifier.fillMaxSize().shadow(10.dp, round).clip(round)) { ludoBoard(seats.toSet(), mine) }
        if (turn != null) TurnGlow(Ludo.yard(Ludo.placeOf(turn, mine)), cell)
        if (choosing && bounce != null) Canvas(Modifier.fillMaxSize()) { rings(seats, pieces, movable, mine, bounce.value) }
        Box(Modifier.fillMaxSize().then(if (!choosing) Modifier else Modifier.pointerInput(movable, pieces, mine) {
            detectTapGestures { o -> nearestPiece(seats, pieces, movable, mine, o.x / size.width * 15f, o.y / size.height * 15f)?.let { onPick(it / 4, it % 4) } }
        })) {
            // who stands where: pieces of every colour on one square share it
            val squares = HashMap<Pair<Int, Int>, MutableList<Int>>()
            for (i in pieces.indices) if (pieces[i] in 0 until Ludo.HOME) spotOf(seats, pieces, i, mine).let { (x, y) -> squares.getOrPut((x * 10).toInt() to (y * 10).toInt()) { mutableListOf() } += i }
            for (i in pieces.indices) {
                val seat = seats[i / 4]; val place = Ludo.placeOf(seat, mine); val k = i % 4
                val (x, y) = Ludo.spot(place, k, pieces[i])
                val here = squares[(x * 10).toInt() to (y * 10).toInt()].takeIf { pieces[i] in 0 until Ludo.HOME }
                // by colour, not by player: with 4 players changed to 2, the second one is Yellow, and Yellow stood in Green's yard
                key(seat * 4 + k, place) {
                    LudoPiece(seat, place, k, pieces[i], standing(here?.indexOf(i) ?: 0, here?.size ?: 1), cell, canMove = i in movable,
                        faded = choosing && movable.size > 1 && i / 4 == movable.first() / 4 && i !in movable, hold = walk ?: 0,
                        bounce = bounce, label = "${LudoColorNames[seat]} piece ${k + 1}") { onPick(i / 4, k) }
                }
            }
        }
        if (booms.isNotEmpty()) Canvas(Modifier.fillMaxSize()) {
            val c = size.width / 15f
            booms.forEach { burst(Offset(it.x * c, it.y * c), c * if (it.big) 3.2f else 1.7f, it.color, it.t.value, if (it.big) 18 else 10) }
        }
    }
}

private fun spotOf(seats: List<Int>, pieces: List<Int>, i: Int, mine: Int?) = Ludo.spot(Ludo.placeOf(seats[i / 4], mine), i % 4, pieces[i])

/** The piece you meant with a tap at ([x], [y]) in squares: the nearest one you can move, if it is near at all. */
internal fun nearestPiece(seats: List<Int>, pieces: List<Int>, movable: Set<Int>, mine: Int?, x: Float, y: Float): Int? {
    fun far(i: Int) = spotOf(seats, pieces, i, mine).let { (a, b) -> kotlin.math.hypot(a - x, b - 0.25f - y) }
    return movable.minByOrNull(::far)?.takeIf { far(it) < 1.5f }
}

/** A piece that was hit, or one that came home: bits fly where it happened, once the walking piece is there. */
private suspend fun whatHappened(seats: List<Int>, before: List<Int>?, after: List<Int>, mine: Int?, walk: Int?, add: (Boom) -> Unit) {
    if (before == null || walk == null) return
    val hit = after.indices.filter { before[it] >= 0 && after[it] == -1 }
    val home = after.indices.filter { before[it] != Ludo.HOME && after[it] == Ludo.HOME }
    if (hit.isEmpty() && home.isEmpty()) return
    delay(walk.toLong())
    hit.forEach { i -> spotOf(seats, before, i, mine).let { (x, y) -> add(Boom(x, y, LudoColors[seats[i / 4]], false)) } }
    home.forEach { i -> add(Boom(7.5f, 7.5f, LudoColors[seats[i / 4]], true)) }
}

/** A ring of light on the board under every piece you can move. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.rings(seats: List<Int>, pieces: List<Int>, movable: Set<Int>, mine: Int?, t: Float) {
    val c = size.width / 15f
    movable.forEach { i ->
        val (x, y) = spotOf(seats, pieces, i, mine); val o = Offset(x * c, (y + 0.22f) * c)
        val r = c * (if (pieces[i] == -1) 0.78f else 0.56f) * (1f + 0.12f * t); val color = LudoColors[seats[i / 4]]
        drawCircle(Color.White, r + c * 0.1f, o); drawCircle(color.copy(alpha = 0.28f + 0.3f * t), r, o); drawCircle(color, r, o, style = Stroke(c * 0.12f))
    }
}

/** The corner of whose turn it is has a light edge that breathes (still on slow phones). */
@Composable
private fun TurnGlow(yard: Pair<Int, Int>, cell: Dp) {
    val t = if (com.porch.app.data.SlowPhone.yes) null else rememberInfiniteTransition(label = "turn").animateFloat(0.35f, 1f,
        infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "turn")
    Canvas(Modifier.offset(cell * yard.first, cell * yard.second).size(cell * 6)) {
        val c = size.width / 6f
        drawRoundRect(Color.White.copy(alpha = t?.value ?: 0.9f), Offset(0.28f * c, 0.28f * c), Size(5.44f * c, 5.3f * c), CornerRadius(0.78f * c), style = Stroke(c * 0.16f))
    }
}

@Composable
private fun LudoPiece(seat: Int, place: Int, k: Int, pos: Int, stand: Triple<Float, Float, Float>, cell: Dp, canMove: Boolean, faded: Boolean, hold: Int,
                      bounce: androidx.compose.runtime.State<Float>?, label: String, onTap: () -> Unit) {
    val start = Ludo.spot(place, k, pos)
    val at = remember { Animatable(Offset(start.first + stand.first, start.second + stand.second), Offset.VectorConverter) }
    val lift = remember { Animatable(0f) }
    val squash = remember { Animatable(1f) }
    val spin = remember { Animatable(0f) }
    var last by remember { mutableStateOf(pos) }
    var flying by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(pos, stand) {
        val from = last; last = pos
        val steps = ludoPath(place, k, from, pos)
        suspend fun land() { squash.snapTo(0.8f); squash.animateTo(1f, spring(0.45f, Spring.StiffnessMedium)) }
        val end = Offset(steps.last().first + stand.first, steps.last().second + stand.second)
        when {
            from == pos -> at.animateTo(end, tween(200))
            // hit: it waits for the other piece, then flies home in a high curve
            pos == -1 -> try {
                flying = true
                if (hold > 0) { delay(hold.toLong()); haptics.performHapticFeedback(HapticFeedbackType.LongPress); GameSounds.play(GameSound.Back) }
                launch { lift.animateTo(2.6f, tween(260, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); lift.animateTo(0f, tween(260, easing = androidx.compose.animation.core.FastOutLinearInEasing)); land() }
                launch { spin.snapTo(0f); spin.animateTo(if (at.value.x > end.x) -360f else 360f, tween(520)); spin.snapTo(0f) }
                at.animateTo(end, tween(520, easing = androidx.compose.animation.core.LinearEasing))
            } finally { flying = false }
            // out of the yard with one jump
            from == -1 -> {
                GameSounds.play(GameSound.Out)
                launch { lift.animateTo(1.3f, tween(160, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); lift.animateTo(0f, tween(160, easing = androidx.compose.animation.core.FastOutLinearInEasing)); land() }
                at.animateTo(end, tween(320, easing = androidx.compose.animation.core.LinearEasing))
            }
            else -> steps.forEachIndexed { i, (sx, sy) ->
                val final = i == steps.lastIndex
                launch { lift.animateTo(0.5f, tween(HOP_MS / 2, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); lift.animateTo(0f, tween(HOP_MS / 2, easing = androidx.compose.animation.core.FastOutLinearInEasing)) }
                at.animateTo(if (final) end else Offset(sx, sy), tween(HOP_MS, easing = androidx.compose.animation.core.LinearEasing))
                // every step sounds a little higher than the one before
                if (final && pos == Ludo.HOME) { GameSounds.play(GameSound.Home); haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
                else GameSounds.play(GameSound.Hop, 1f + 0.07f * (i % 6))
                launch { land() }
            }
        }
    }
    val tall by animateDpAsState(cell * (if (pos == -1) 1.72f else if (pos == Ludo.HOME) 0.92f else 1.4f) * stand.third, label = "size")
    Canvas(
        Modifier.zIndex((if (flying) 40f else if (canMove) 1f else 0f) + start.second + stand.second)
            .offset { androidx.compose.ui.unit.IntOffset(((at.value.x - 1f) * cell.toPx()).roundToInt(), ((at.value.y - 1f) * cell.toPx()).roundToInt()) }.size(cell * 2)
            .graphicsLayer { alpha = if (faded) 0.5f else 1f }
            .semantics { contentDescription = label + if (canMove) ", can move" else ""; if (canMove) onClick { onTap(); true } },
    ) {
        val c = size.width / 2; val h = tall.toPx()
        val up = lift.value * c + if (canMove) (bounce?.value ?: 0f) * c * 0.22f else 0f
        val foot = Offset(c, c + h * 0.24f)
        if (spin.value == 0f) pawn(foot, h, seat, up, squash.value)
        else rotate(spin.value, foot - Offset(0f, up + h * 0.4f)) { pawn(foot, h, seat, up, 1f) }
    }
}

/** The dice: it jumps and tumbles on all its sides while rolling, then lands on [value]. */
@Composable
fun LudoDice(value: Int?, color: Color, enabled: Boolean, rolling: Boolean, size: Dp = 64.dp, onRoll: () -> Unit) {
    val first = remember { diceTurn(value ?: 6) }
    val ax = remember { Animatable(first.first) }
    val ay = remember { Animatable(first.second) }
    val up = remember { Animatable(0f) }
    var tumbled by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(rolling, value) {
        if (rolling) {
            tumbled = true
            GameSounds.play(GameSound.Dice)
            launch { up.animateTo(1f, tween(180, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); while (true) { up.animateTo(0.72f, tween(130)); up.animateTo(1f, tween(130)) } }
            launch { while (true) ax.animateTo(ax.value + 360f, tween(430, easing = androidx.compose.animation.core.LinearEasing)) }
            while (true) ay.animateTo(ay.value + 360f, tween(610, easing = androidx.compose.animation.core.LinearEasing))
        }
        val (tx, ty) = diceTurn(value ?: return@LaunchedEffect)
        if (!tumbled) { ax.snapTo(tx); ay.snapTo(ty); up.snapTo(0f); return@LaunchedEffect }
        tumbled = false
        // on in the same direction until the right side is up, and down with two small bounces
        fun on(now: Float, to: Float) = to + 360f * kotlin.math.ceil((now + 90f - to) / 360f)
        launch { ax.animateTo(on(ax.value, tx), tween(LAND_MS, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); ax.snapTo(tx) }
        launch { ay.animateTo(on(ay.value, ty), tween(LAND_MS, easing = androidx.compose.animation.core.LinearOutSlowInEasing)); ay.snapTo(ty) }
        up.animateTo(0f, tween(150, easing = androidx.compose.animation.core.FastOutLinearInEasing))
        GameSounds.play(if (value == 6) GameSound.Six else GameSound.Land); haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        up.animateTo(0.3f, tween(90)); up.animateTo(0f, tween(90)); up.animateTo(0.08f, tween(50)); up.animateTo(0f, tween(50))
    }
    val ready = if (enabled && !rolling) rememberInfiniteTransition(label = "ready").animateFloat(0f, 1f,
        infiniteRepeatable(tween(620, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "ready") else null
    Canvas(
        Modifier.size(size).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, enabled = enabled) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onRoll() }
            .semantics { contentDescription = if (enabled) "Roll the dice" else "Dice shows ${value ?: 6}" },
    ) {
        // small enough that it stays inside its card on every side, also at the top of its jump (the owner's wish, 2 Jan 2027)
        val h = this.size.height; val r = h * 0.255f; val t = ready?.value ?: 0f
        val o = Offset(this.size.width / 2, h * 0.55f)
        if (ready != null) {
            drawCircle(color.copy(alpha = 0.16f + 0.16f * t), h * (0.44f + 0.03f * t), center)
            drawCircle(color, h * (0.44f + 0.03f * t), center, style = Stroke(h * 0.04f))
        }
        val high = up.value
        drawOval(Color.Black.copy(alpha = 0.28f - 0.14f * high), Offset(o.x - r * (1.15f - 0.25f * high), o.y + r * 0.62f), Size(r * (2.3f - 0.5f * high), r * 0.85f))
        dice(o - Offset(0f, h * (0.17f * high + 0.03f * t)), r, ax.value, ay.value, color)
    }
}
internal const val LAND_MS = 420

/** Four small places: how many pieces are home. */
@Composable
private fun HomeDots(seat: Int, home: Int) = Canvas(Modifier.size(44.dp, 12.dp).semantics { contentDescription = "$home of 4 home" }) {
    val r = size.height * 0.36f
    for (i in 0..3) { val o = Offset(r + i * (size.width - 2 * r) / 3, size.height / 2); drawCircle(LudoColors[seat].copy(alpha = if (i < home) 1f else 0.28f), r, o); if (i < home) drawCircle(Color.White, r * 0.35f, o) }
}

/** One player's card at their corner: picture ringed in their colour, name, pieces home, and the dice when it's their turn. */
@Composable
internal fun PlayerCard(
    seat: Int, info: LudoSeatInfo, active: Boolean, home: Int, diceValue: Int?, rolling: Boolean, canRoll: Boolean,
    alignEnd: Boolean, onRoll: () -> Unit, modifier: Modifier = Modifier, under: (@Composable () -> Unit)? = null,
) {
    val color = LudoColors[seat]
    val glow by animateFloatAsState(if (active) 1f else 0f, label = "glow")
    val avatar = @Composable {
        Box(Modifier.size(42.dp).border(2.5.dp, color.copy(alpha = if (info.out) 0.3f else 1f), CircleShape).padding(4.dp)) {
            if (info.phone) Box(Modifier.size(34.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Bot, null, Modifier.size(21.dp), tint = Color.White)
            } else Avatar(info.avatarUrl, info.fullName, 34.dp)
        }
    }
    val text = @Composable {
        Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(horizontal = 9.dp)) {
            Text(info.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (info.out) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
            if (info.out) Text("Left the game", style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant) else if (under != null) under() else HomeDots(seat, home)
        }
    }
    // everyone keeps their last roll, small and pale until it's their turn again
    val dice = @Composable {
        val big by animateDpAsState(if (active) 62.dp else 34.dp, label = "dice")
        Box(Modifier.size(if (active) 62.dp else 38.dp).graphicsLayer { alpha = if (active) 1f else 0.5f }, contentAlignment = Alignment.Center) {
            if (active || diceValue != null) LudoDice(diceValue, color, enabled = active && canRoll, rolling = active && rolling, size = big, onRoll = onRoll)
        }
    }
    val base = MaterialTheme.colorScheme.surfaceContainer
    Row(
        modifier.height(72.dp).background(base, RoundedCornerShape(24.dp)).background(color.copy(alpha = 0.2f * glow), RoundedCornerShape(24.dp))
            // the line stays behind the dice (border() would draw it over everything in the card)
            .drawBehind { val w = 2.dp.toPx(); drawRoundRect(color.copy(alpha = glow), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(23.dp.toPx()), Stroke(w)) }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (alignEnd) { dice(); Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { text() }; avatar() }
        else { avatar(); Box(Modifier.weight(1f)) { text() }; dice() }
    }
}

/** One line that says what is happening. */
@Composable
internal fun GameHeadline(headline: String) {
    // always the same height, whatever it says: the board under it must not move
    Box(Modifier.fillMaxWidth().height(44.dp), contentAlignment = Alignment.Center) {
        AnimatedContent(headline, label = "headline", transitionSpec = { (androidx.compose.animation.fadeIn(tween(160)) + androidx.compose.animation.slideInVertically(tween(160)) { it / 3 }) togetherWith androidx.compose.animation.fadeOut(tween(90)) }) { h ->
            Text(h, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The whole table: one line saying what's happening, a card for each player at their own corner, and the board.
 * [mine]: your colour, always at the bottom left (the owner's wish: like sitting at a real board).
 */
@Composable
internal fun LudoTable(
    seats: List<Int>, pieces: List<Int>, players: List<LudoSeatInfo>, turn: Int?, headline: String,
    diceValue: Int?, rolling: Boolean, canRoll: Boolean, movable: Set<Int>, mine: Int?, onRoll: () -> Unit, onPick: (Int, Int) -> Unit,
) {
    val bySeat = seats.indices.associateBy { seats[it] }
    // what each player rolled last
    val rolled = remember(seats) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
    LaunchedEffect(turn, diceValue, rolling) { if (turn != null && diceValue != null && !rolling) rolled[turn] = diceValue }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        GameHeadline(headline)
        @Composable fun androidx.compose.foundation.layout.RowScope.Seat(place: Int, end: Boolean) {
            val seat = Ludo.seatAt(place, mine)
            val p = bySeat[seat] ?: return
            val active = p == turn
            val wide by animateFloatAsState(if (active) 1.45f else 1f, tween(260), label = "wide")
            PlayerCard(seat, players.getOrNull(p) ?: return, active = active, home = (0..3).count { pieces.getOrNull(p * 4 + it) == Ludo.HOME },
                diceValue = (if (active) diceValue else null) ?: rolled[p], rolling = rolling, canRoll = canRoll, alignEnd = end, onRoll = onRoll, modifier = Modifier.weight(wide))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) { Seat(0, false); Seat(1, true) }
        Spacer(Modifier.height(10.dp))
        LudoBoard(seats, pieces, movable, mine, turn?.let { seats[it] }, onPick)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) { Seat(3, false); Seat(2, true) }
    }
}

/** What just happened, in words: "Green sent your piece home!", "Yellow rolled a 6: rolls again". */
private fun captureLine(before: List<Int>?, after: List<Int>, seats: List<Int>, who: (Int) -> String): String? {
    if (before == null || before.size != after.size) return null
    for (i in after.indices) if (before[i] >= 0 && after[i] == -1) {
        val victim = i / 4
        val by = seats.indices.firstOrNull { p -> p != victim && (0..3).any { k -> before[p * 4 + k] != after[p * 4 + k] } }
        return "${by?.let(who) ?: "Someone"} sent ${who(victim)}'s piece home!"
    }
    return null
}

/** Who rolled between two looks at a game, or null when nobody did: then their dice tumbles here too, not only on their phone. */
internal fun rolledSince(a: LudoGame, b: LudoGame): Int? {
    val by = b.lastBy ?: return null
    if (b.lastRoll == null) return null
    val new = when {
        a.turn != by -> a.lastBy != by || b.moves > a.moves
        a.dice == null -> b.dice != null || b.turn != by || b.moves > a.moves
        else -> b.moves >= a.moves + 2 || (b.moves == a.moves + 1 && (b.dice != null || (b.turn != by && b.lastRoll != a.lastRoll)))
    }
    return by.takeIf { new }
}

/** An answer that was on its way while something newer was already shown. */
internal fun olderThan(b: LudoGame, a: LudoGame): Boolean {
    val new = b.updatedAt?.let { com.porch.app.data.parseInstant(it) } ?: return false
    return a.updatedAt?.let { com.porch.app.data.parseInstant(it) }?.isAfter(new) == true
}

/** Ludo with friends: the database rolls and checks; this screen shows it and updates live. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LudoScreen(id: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenGame: (String) -> Unit = {}) {
    var chatting by remember { mutableStateOf<String?>(null) }
    val me = AppState.me ?: return
    var g by remember { mutableStateOf<LudoGame?>(null) }
    var people by remember { mutableStateOf<Map<String, Profile>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var rolling by remember { mutableStateOf(false) }
    var landed by remember { mutableStateOf(true) }   // the dice lies still: now the pieces may light up
    var leaving by remember { mutableStateOf(false) }
    var event by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var theirDice by remember { mutableStateOf(false) }
    val oneAtATime = remember { kotlinx.coroutines.sync.Mutex() }
    // Somebody else rolled: their dice tumbles and lands before their piece moves. What comes in meanwhile waits its turn.
    suspend fun show(x: LudoGame) = oneAtATime.withLock {
        val old = g
        if (busy || old != null && olderThan(x, old)) return@withLock
        val by = old?.let { rolledSince(it, x) }?.takeIf { x.players.getOrNull(it) != me.id }
        if (old != null && by != null) {
            try {
                theirDice = true
                g = old.copy(turn = by, dice = null, lastRoll = null, lastBy = null)
                delay(520)
            } finally { theirDice = false }
            g = old.copy(turn = by, dice = x.lastRoll, lastRoll = x.lastRoll, lastBy = by)
            delay(LAND_MS + if (x.dice == null) 260L else 0L)
        }
        g = x
    }
    suspend fun load() {
        runCatching { Repo.ludo(id) }.onSuccess { x ->
            if (x != null) {
                error = null; show(x)
                if (people.keys.size < x.players.size) runCatching { Repo.profilesById(x.players) }.onSuccess { people = it }
            } else if (g == null) error = "This game isn't available."
        }.onFailure { if (g == null) error = Errors.message(it) }
    }
    var channel by remember { mutableStateOf<io.github.jan.supabase.realtime.RealtimeChannel?>(null) }
    DisposableEffect(id) {
        val ch = if (com.porch.app.data.ViewAs.on) null else runCatching { Backend.client.channel("game:$id") { broadcast { receiveOwnBroadcasts = false } } }.getOrNull()
        channel = ch
        val job = ch?.let { c -> scope.launch { launch { c.broadcastFlow<JsonObject>("moved").collect { load() } }; runCatching { c.subscribe() } } }
        onDispose { job?.cancel(); channel = null; ch?.let { c -> scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } } } }
    }
    LaunchedEffect(id) {
        load()
        while (true) {
            val game = g
            val mine = game != null && game.status == "playing" && game.players.getOrNull(game.turn) == me.id
            delay(if (game?.status == "playing" && !mine) 4_000 else 30_000); load()
        }
    }
    fun act(call: suspend () -> LudoGame?) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { call() }.onSuccess { x -> if (x != null) g = x; runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) } }
                .onFailure { busy = false; AppState.toast(Errors.message(it)); runCatching { Repo.ludo(id) }.onSuccess { x -> if (x != null) g = x } }
            busy = false
        }
    }
    /** Your roll: when nothing can move the turn is gone at once on the server, so the dice is shown landing first. */
    fun roll() {
        if (busy) return
        rolling = true
        act {
            val started = android.os.SystemClock.uptimeMillis()
            try {
                val x = Repo.ludoRoll(id)
                delay((450 - (android.os.SystemClock.uptimeMillis() - started)).coerceAtLeast(0))
                landed = false
                val before = g
                if (before != null && x != null && x.lastBy == before.turn && x.turn != before.turn) {
                    rolling = false; g = before.copy(lastRoll = x.lastRoll, lastBy = x.lastBy); delay(LAND_MS + 450L)
                }
                x
            } finally { rolling = false }
        }
        scope.launch { delay(LAND_MS + 450L); while (rolling) delay(50); delay(LAND_MS.toLong()); landed = true }
    }
    /** Your piece goes at once; the server's answer, which counts, comes while it walks. */
    fun move(k: Int) {
        val now = g ?: return; val d = now.dice ?: return
        if (busy) return
        act { Repo.ludoMove(id, k) }
        g = now.copy(pieces = Ludo.move(now.pieces, now.seats, now.turn, k, d).pieces)
    }
    var again by remember { mutableStateOf(false) }
    /** The same people once more; if one of them began already, that game opens. After a Coin match the coins are asked again. */
    fun playAgain() {
        val old = g ?: return
        again = true
        scope.launch {
            runCatching {
                val theirs = Repo.myLudo().firstOrNull { it.status == "playing" && it.id != old.id && it.players.toSet() == old.players.toSet() }?.id
                theirs ?: Repo.ludoStart(old.players.filter { it != me.id && it !in old.outPlayers }).also { if (old.coins > 0) AskCoins.game = it }
            }.onSuccess { onOpenGame("ludo:$it") }.onFailure { AppState.toast(Errors.message(it)) }
            again = false
        }
    }
    val game = g
    fun name(p: String) = if (p == me.id) "You" else people[p]?.displayName ?: "A friend"
    GameEndSounds(if (game?.status != "won") null else if (game.winner == me.id) GameSound.Win else GameSound.Lose,
        myTurn = game?.takeIf { it.status == "playing" }?.let { it.players.getOrNull(it.turn) == me.id }, wait = 1100)
    // say what changed: captures
    var before by remember { mutableStateOf<List<Int>?>(null) }
    LaunchedEffect(game?.pieces) {
        val gm = game ?: return@LaunchedEffect
        captureLine(before, gm.pieces, gm.seats) { i -> name(gm.players[i]).let { if (it == "You") "you" else it } }
            ?.replaceFirstChar { it.uppercase() }?.let { event = it; delay(3500); if (event == it) event = null }
        before = gm.pieces
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text("Ludo", fontWeight = FontWeight.Bold) },
                actions = {
                    // with one friend; more players have no chat of their own together
                    if (game != null && !game.quick && game.players.size == 2 && !com.porch.app.data.ViewAs.on) GameChatButton { chatting = game.players.firstOrNull { it != me.id } }
                    GameSoundButton()
                    if (game?.status == "playing" && me.id !in game.outPlayers) TextButton(onClick = { leaving = true }) { Text(if (ludoOut(game) == LudoOut.Cancel) "Cancel" else ludoOut(game).button, maxLines = 1, softWrap = false) }
                    else if (game != null) TextButton(onClick = {
                        scope.launch { runCatching { Repo.ludoHide(id) }.onSuccess { AppState.toast("Removed from your games"); onBack() }.onFailure { AppState.toast(Errors.message(it)) } }
                    }) { Text("Remove") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            if (game == null) { Text(error ?: "Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
            val myIndex = game.players.indexOf(me.id)
            val myTurn = game.status == "playing" && game.turn == myIndex
            val movable = if (myTurn && game.dice != null && !busy && landed) Ludo.movable(game.pieces, myIndex, game.dice).map { myIndex * 4 + it }.toSet() else emptySet()
            // only one piece can move: move it for you (a short pause so you see which)
            // Once per roll: if it fails (no internet), the piece keeps glowing for you to tap, instead of trying forever.
            val rollKey = "${game.moves}/${game.dice}/${game.pieces}"
            var autoTried by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(movable, rollKey) {
                if (movable.size == 1 && autoTried != rollKey) { delay(260); autoTried = rollKey; move(movable.first() % 4) }
            }
            val asked = coinsOpen(game.coins, game.coinsState, game.moves > 0 || game.lastRoll != null)
            val headline = when (game.status) {
                "cancelled" -> "Game cancelled"
                "won" -> if (game.winner == me.id) "You won! 🎉" else "${name(game.winner ?: "")} won the game"
                else -> when {
                    asked -> "First agree on the coins"
                    myTurn && rolling -> "Rolling…"
                    myTurn && game.dice == null && !busy -> "Your turn, tap the dice"
                    myTurn && (movable.size > 1 || (movable.size == 1 && autoTried == rollKey)) -> "You rolled ${game.dice}, pick a piece"
                    myTurn && game.dice == null && game.lastBy == game.turn -> "You rolled ${game.lastRoll}, no move"
                    myTurn && game.dice != null -> "You rolled ${game.dice}"
                    game.lastRoll == 6 && game.lastBy == game.turn && game.dice == null && !theirDice -> "${name(game.players[game.turn])} rolled a 6 and goes again"
                    else -> "${name(game.players[game.turn])}'s turn"
                }
            }
            val infos = game.players.map { p -> LudoSeatInfo(if (p == me.id) "You" else name(p).substringBefore(' '), people[p]?.avatarUrl, out = p in game.outPlayers, isMe = p == me.id,
                fullName = people[p]?.displayName ?: name(p)) }
            LudoTable(
                game.seats, game.pieces, infos, turn = game.turn.takeIf { game.status == "playing" }, headline = event ?: headline,
                diceValue = game.dice ?: game.lastRoll.takeIf { game.lastBy == game.turn },
                rolling = rolling || theirDice, canRoll = myTurn && game.dice == null && !busy && !asked, movable = movable, mine = game.seats.getOrNull(myIndex),
                onRoll = ::roll,
                onPick = { player, k -> if (player == myIndex) move(k) },
            )
            if (game.status == "playing") {
                // nobody stuck forever: after 12 hours the others can skip a player
                val stale = !myTurn && game.updatedAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() }
                    ?.isBefore(java.time.Instant.now().minusSeconds(12 * 3600)) == true
                if (stale) TextButton(onClick = { act { Repo.ludoSkip(id) } }) { Text("Skip ${name(game.players[game.turn])} (no move for 12 hours)") }
            }
            if (game.players.size == 2) CoinMatchLine(id, game.coins, game.coinsState, game.coinsBy, game.winner, me.id, name(game.players.first { it != me.id }),
                can = game.status == "playing" && game.moves == 0 && game.lastRoll == null && !com.porch.app.data.ViewAs.on, theirTurn = !myTurn, updatedAt = game.updatedAt, quick = game.quick) {
                    scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                }
            if (game.quick) {
                val them = people[game.players.firstOrNull { it != me.id }]
                QuickTalk(id, game.said, me.id, them, theirTurn = !myTurn, playing = game.status == "playing" && game.coinsState != "on", updatedAt = game.updatedAt) {
                    scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                }
                if (game.status != "playing") AfterQuickMatch("ludo", them, onOpenProfile, onOpenGame, coins = game.coins > 0)
            }
            else if (game.status != "playing" && game.status != "cancelled") Button(enabled = !again, onClick = ::playAgain, modifier = Modifier.padding(top = Space.md)) { Text("Play again") }
            LudoRulesNote()
        }
    }
    GameOver(game?.takeIf { it.status == "won" }?.let { ludoEnd(it, me.id, people) }, if (game?.quick == true) (if (game.coins > 0) "New Coin match" else "Play someone new") else "Play again",
        onAgain = { if (game?.quick == true) onOpenGame(if (game.coins > 0) COINS_PAGE else findId("ludo")) else playAgain() }, wait = 1500, busy = again)
    ChatOverGame(chatting, { chatting = null }, onOpenProfile)
    val out = ludoOut(g)
    if (leaving) PorchDialog(
        onDismissRequest = { leaving = false },
        title = { Text(out.title) },
        text = { Text(out.text) },
        confirmButton = { DialogConfirm(onClick = {
            leaving = false
            scope.launch { runCatching { if (out == LudoOut.GiveUp) Repo.ludoGiveUp(id) else Repo.ludoLeave(id) }.onSuccess { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }.onFailure { AppState.toast(Errors.message(it)) } }
        }) { Text(out.button) } },
        dismissButton = { DialogCancel(onClick = { leaving = false }) { Text("Keep playing") } },
    )
}

/** The end screen's words for Ludo: the winner first, then the others. */
internal fun ludoEnd(g: LudoGame, me: String, people: Map<String, Profile>): GameEnd {
    fun seat(p: String) = EndSeat(if (p == me) "You" else people[p]?.displayName ?: "A friend", people[p]?.avatarUrl)
    val won = g.winner == me; val who = g.winner ?: me
    val line = when { g.outPlayers.any { it != who } && g.players.size == 2 -> if (won) "${seat(g.players.first { it != me }).name} gave up." else "You gave up."; won -> "All four pieces home."; else -> "All four pieces home first. Play again?" }
    return GameEnd(won, if (won) "You won!" else "${seat(who).name} won", line, listOf(seat(who)) + g.players.filter { it != who }.map(::seat), if (g.coinsState == "won") (if (won) g.coins.toLong() else -g.coins.toLong()) else null)
}

/** What going away from a game means. With coins the first roll starts it (update 163): from then on it is giving up. */
internal enum class LudoOut(val button: String, val title: String, val text: String) {
    Cancel("Cancel game", "Cancel this game?", "It hasn't started yet, so nobody wins or loses."),
    GiveUp("Give up", "Give up?", "The game ends now. The other player wins and gets all the coins, yours too."),
    Lose("Leave", "Leave this game?", "The other player wins this game."),
    Leave("Leave", "Leave this game?", "The others play on without you."),
}

internal fun ludoOut(g: com.porch.app.data.LudoGame?): LudoOut = when {
    g == null -> LudoOut.Leave
    g.coinsState == "on" -> if (g.moves > 0 || g.lastRoll != null) LudoOut.GiveUp else LudoOut.Cancel
    g.moves == 0 -> LudoOut.Cancel
    else -> if (g.players.size == 2) LudoOut.Lose else LudoOut.Leave
}

/** The rules in a few lines, folded away. */
@Composable
private fun LudoRulesNote() {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.padding(top = Space.sm)) { Text(if (open) "Hide the rules" else "How to play") }
    AnimatedVisibility(open) {
        Text(
            "Roll a 6 to bring a piece out. Move round the board and up your coloured path to the middle. " +
                "Land on someone to send them back home, except on stars and start squares (safe). " +
                "A 6, a capture or reaching the middle gives you another roll; three 6s in a row lose the turn. " +
                "First with all four pieces in the middle wins.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Space.md),
        )
    }
}

/** Ludo against the phone: you are red, with 1 to 3 phone players. Nothing is saved but the score. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoloLudo(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("games", android.content.Context.MODE_PRIVATE) }
    var players by rememberSaveable { mutableStateOf(prefs.getInt("ludo-players", 4)) }
    val seats = remember(players) { Ludo.seatsFor(players) }
    var pieces by rememberSaveable(players) { mutableStateOf(List(4 * players) { -1 }) }
    var turn by rememberSaveable(players) { mutableStateOf(0) }
    var dice by rememberSaveable(players) { mutableStateOf<Int?>(null) }
    var lastRoll by rememberSaveable(players) { mutableStateOf<Int?>(null) }
    var lastBy by rememberSaveable(players) { mutableStateOf<Int?>(null) }
    var sixes by rememberSaveable(players) { mutableStateOf(0) }
    var winner by rememberSaveable(players) { mutableStateOf<Int?>(null) }
    var rolling by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf(false) }   // from the tap until the roll is dealt with: no second roll
    var walking by remember { mutableStateOf(0L) }       // how long the piece that moved is still on its way
    var stuck by remember { mutableStateOf(false) }      // the last roll moved nothing: say so
    var myRoll by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var event by remember { mutableStateOf<String?>(null) }
    var score by remember { mutableStateOf(prefs.getInt("ludo-w", 0) to prefs.getInt("ludo-l", 0)) }
    val scope = rememberCoroutineScope()
    val whoName = { i: Int -> if (i == 0) "You" else LudoColorNames[seats[i]] }

    GameEndSounds(winner?.let { if (it == 0) GameSound.Win else GameSound.Lose }, wait = 1100)
    fun next() { turn = (turn + 1) % players; dice = null; sixes = 0; stuck = false }
    fun applyMove(k: Int) {
        val d = dice ?: return
        val r = Ludo.move(pieces, seats, turn, k, d)
        captureLine(pieces, r.pieces, seats) { i -> if (i == 0) "you" else whoName(i) }?.replaceFirstChar { it.uppercase() }?.let { line ->
            event = line; scope.launch { delay(3500); if (event == line) event = null }
        }
        walking = (walkTime(pieces, r.pieces) ?: 0) + (if (r.captured) 520 else 0) + 120L
        pieces = r.pieces
        dice = null
        if (r.won) {
            winner = turn
            val key = if (turn == 0) "ludo-w" else "ludo-l"
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
            score = prefs.getInt("ludo-w", 0) to prefs.getInt("ludo-l", 0)
        } else if (!r.again) next()
    }
    suspend fun roll() {
        rolling = true; stuck = false
        try { delay(450) } finally { rolling = false }   // also when a new game interrupts the roll
        val d = (1..6).random()
        lastRoll = d; lastBy = turn
        delay(LAND_MS.toLong())
        if (d == 6 && sixes >= 2) { event = "Three 6s in a row · turn lost"; delay(700); next(); return }
        sixes = if (d == 6) sixes + 1 else 0
        if (Ludo.movable(pieces, turn, d).isEmpty()) { stuck = true; delay(700); next(); return }
        dice = d
    }
    // the phone players, and your only possible move
    LaunchedEffect(turn, dice, winner, pieces) {
        if (winner != null) return@LaunchedEffect
        if (turn == 0) {
            val d = dice ?: return@LaunchedEffect
            val can = Ludo.movable(pieces, 0, d)
            if (can.size == 1) { delay(260); applyMove(can.first()) }
            return@LaunchedEffect
        }
        if (dice == null) { delay(walking + 200); walking = 0; roll() }
        else { delay(260); Ludo.pick(pieces, seats, turn, dice!!)?.let(::applyMove) }
    }
    fun restart(n: Int) {
        myRoll?.cancel(); settling = false; rolling = false
        players = n; prefs.edit().putInt("ludo-players", n).apply()
        pieces = List(4 * n) { -1 }; turn = 0; dice = null; lastRoll = null; lastBy = null; sixes = 0; winner = null; event = null; stuck = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text("Ludo", fontWeight = FontWeight.Bold) },
                actions = { GameSoundButton(); Text("You ${score.first} · Phone ${score.second}", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = Space.md)) },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = Space.sm)) {
                listOf(2, 3, 4).forEach { n -> FilterChip(players == n, { restart(n) }, label = { Text("$n players") }) }
            }
            val movable = if (turn == 0 && dice != null && winner == null && !rolling) Ludo.movable(pieces, 0, dice!!).toSet() else emptySet()
            val headline = when {
                winner == 0 -> "You won! 🎉"
                winner != null -> "${whoName(winner!!)} won the game"
                stuck && !rolling && lastBy == turn -> if (turn == 0) "You rolled $lastRoll, no move" else "${whoName(turn)} rolled $lastRoll, no move"
                turn == 0 && settling -> "Rolling…"
                turn == 0 && dice == null -> "Your turn, tap the dice"
                turn == 0 && movable.size > 1 -> "You rolled $dice, pick a piece"
                turn == 0 && dice != null -> "You rolled $dice"
                else -> "${whoName(turn)}'s turn"
            }
            val infos = seats.indices.map { LudoSeatInfo(if (it == 0) "You" else LudoColorNames[seats[it]], if (it == 0) AppState.me?.active?.avatarUrl else null, isMe = it == 0, phone = it != 0,
                fullName = AppState.me?.active?.displayName ?: "You") }
            LudoTable(
                seats, pieces, infos, turn = turn.takeIf { winner == null }, headline = event ?: headline,
                diceValue = if (turn == 0) dice ?: lastRoll.takeIf { lastBy == 0 } else lastRoll.takeIf { lastBy == turn },
                rolling = rolling, canRoll = turn == 0 && dice == null && !settling && winner == null, movable = movable, mine = seats[0],
                onRoll = { if (!settling) { settling = true; myRoll = scope.launch { roll(); settling = false } } },
                onPick = { player, k -> if (player == 0) applyMove(k) },
            )
            if (winner != null) Button(onClick = { restart(players) }, modifier = Modifier.padding(top = Space.md)) { Text("Play again") }
            LudoRulesNote()
        }
    }
    GameOver(winner?.let { w -> val seat = { i: Int -> EndSeat(whoName(i), if (i == 0) AppState.me?.active?.avatarUrl else null, phone = i != 0) }
        GameEnd(w == 0, if (w == 0) "You won!" else "${whoName(w)} won", if (w == 0) "All four pieces home." else "All four pieces home first. Play again?", listOf(seat(w)) + seats.indices.filter { it != w }.map(seat)) },
        "Play again", onAgain = { restart(players) }, wait = 1500)
}
