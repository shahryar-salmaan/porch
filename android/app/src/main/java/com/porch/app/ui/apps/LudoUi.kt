package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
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

val LudoColors = listOf(Color(0xFFE5484D), Color(0xFF2FA866), Color(0xFFF5B800), Color(0xFF3E63DD))
val LudoColorNames = listOf("Red", "Green", "Yellow", "Blue")
private val LudoDark = listOf(Color(0xFFB4262B), Color(0xFF1C7A49), Color(0xFFC48A00), Color(0xFF2944A8))
private val BoardBg = Color(0xFFFBF7F0)
private val Grid = Color(0xFFE3DCCF)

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

/**
 * The board. [movable] are the pieces (player * 4 + k) you may move now: they bounce and glow,
 * and the rest of your pieces fade back. Tapping a movable piece calls [onPick].
 * [mine]: your colour, which sits at the bottom left, nearest to you; the others keep their order around the table.
 */
@Composable
fun LudoBoard(seats: List<Int>, pieces: List<Int>, movable: Set<Int>, mine: Int? = null, onPick: (player: Int, piece: Int) -> Unit) {
    val bounce by rememberInfiniteTransition(label = "bounce").animateFloat(0f, 1f,
        infiniteRepeatable(tween(460, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bounce")
    val choosing = movable.isNotEmpty()
    BoxWithConstraints(
        Modifier.fillMaxWidth().aspectRatio(1f).shadow(10.dp, RoundedCornerShape(22.dp))
            .clip(RoundedCornerShape(22.dp)).background(BoardBg),
    ) {
        val cell: Dp = maxWidth / 15
        Canvas(Modifier.fillMaxSize()) {
            val c = size.width / 15f
            val gap = c * 0.06f
            fun tile(col: Int, row: Int, color: Color) = drawRoundRect(color, Offset(col * c + gap, row * c + gap), Size(c - 2 * gap, c - 2 * gap), CornerRadius(c * 0.18f))
            // the yards: a coloured corner, a soft inner court, four round nests
            for (place in 0..3) {
                val seat = Ludo.seatAt(place, mine)
                val (x, y) = Ludo.yard(place)
                drawRoundRect(Brush.linearGradient(listOf(LudoColors[seat], LudoDark[seat]), Offset(x * c, y * c), Offset((x + 6) * c, (y + 6) * c)),
                    Offset(x * c + gap * 2, y * c + gap * 2), Size(6 * c - gap * 4, 6 * c - gap * 4), CornerRadius(c * 0.9f))
                drawRoundRect(Color.White.copy(alpha = 0.92f), Offset((x + 1) * c, (y + 1) * c), Size(4 * c, 4 * c), CornerRadius(c * 0.8f))
                for (k in 0..3) {
                    val o = Offset((x + 2f + (k % 2) * 2f) * c, (y + 2f + (k / 2) * 2f) * c)
                    drawCircle(LudoColors[seat].copy(alpha = 0.18f), c * 0.66f, o)
                    drawCircle(LudoColors[seat].copy(alpha = 0.45f), c * 0.66f, o, style = Stroke(c * 0.07f))
                }
            }
            // the track: soft tiles; each start square in its colour with an arrow; stars are safe
            Ludo.track.forEachIndexed { i, (col, row) ->
                val start = i % 13 == 0
                tile(col, row, if (start) LudoColors[Ludo.seatAt(i / 13, mine)] else Color.White)
                if (!start) drawRoundRect(Grid, Offset(col * c + gap, row * c + gap), Size(c - 2 * gap, c - 2 * gap), CornerRadius(c * 0.18f), style = Stroke(1.2f))
                val cx = (col + 0.5f) * c; val cy = (row + 0.5f) * c
                if (Ludo.safe(i)) {
                    val r = c * 0.3f
                    val star = Path()
                    for (p in 0 until 10) {
                        val a = Math.PI / 2 + p * Math.PI / 5
                        val rr = if (p % 2 == 0) r else r * 0.45f
                        val px = cx + (rr * kotlin.math.cos(a)).toFloat(); val py = cy - (rr * kotlin.math.sin(a)).toFloat()
                        if (p == 0) star.moveTo(px, py) else star.lineTo(px, py)
                    }
                    star.close()
                    drawPath(star, if (start) Color.White.copy(alpha = 0.9f) else Color(0xFFC9BFAE))
                }
            }
            // home columns: the colour gets stronger towards the centre
            for (place in 0..3) Ludo.homeColumn(place).forEachIndexed { n, (col, row) ->
                tile(col, row, LudoColors[Ludo.seatAt(place, mine)].copy(alpha = 0.45f + n * 0.11f))
            }
            // the centre: four triangles pointing home, with a little gold heart of the board
            val mid = Offset(7.5f * c, 7.5f * c)
            val corners = listOf(Offset(6 * c, 6 * c), Offset(9 * c, 6 * c), Offset(9 * c, 9 * c), Offset(6 * c, 9 * c))
            val sides = listOf(3 to 0, 0 to 1, 1 to 2, 2 to 3)
            sides.forEachIndexed { place, (a, b) ->
                drawPath(Path().apply { moveTo(corners[a].x, corners[a].y); lineTo(corners[b].x, corners[b].y); lineTo(mid.x, mid.y); close() }, LudoColors[Ludo.seatAt(place, mine)])
            }
            drawCircle(Color.White, c * 0.42f, mid)
            drawCircle(Color(0xFFF5B800), c * 0.28f, mid)
        }
        // pieces: several on one square sit a little apart; movable ones on top
        val spots = HashMap<Pair<Int, Int>, Int>()
        val order = seats.indices.flatMap { p -> (0..3).map { p to it } }.sortedBy { (p, k) -> (p * 4 + k) in movable }
        order.forEach { (player, k) ->
            val seat = seats[player]
            val place = Ludo.placeOf(seat, mine)
            val pos = pieces[player * 4 + k]
            val (x, y) = Ludo.spot(place, k, pos)
            val key = (x * 10).toInt() to (y * 10).toInt()
            val n = spots.merge(key, 1, Int::plus)!! - 1
            val shift = if (pos in 0..55) n * 0.2f else 0f
            val idx = player * 4 + k
            // by colour, not by player: with 4 players changed to 2, the second one is Yellow, and Yellow stood in Green's yard
            key(seat * 4 + k, place) {
                LudoPiece(seat, place, k, pos, shift, cell, canMove = idx in movable, faded = choosing && movable.size > 1 && player == movable.first() / 4 && idx !in movable,
                    bounce = bounce, label = "${LudoColorNames[seat]} piece ${k + 1}") { onPick(player, k) }
            }
        }
    }
}

@Composable
private fun LudoPiece(seat: Int, place: Int, k: Int, pos: Int, shift: Float, cell: Dp, canMove: Boolean, faded: Boolean, bounce: Float, label: String, onTap: () -> Unit) {
    val start = Ludo.spot(place, k, pos)
    val at = remember { Animatable(Offset(start.first + shift, start.second - shift), Offset.VectorConverter) }
    val lift = remember { Animatable(0f) }
    var last by remember { mutableStateOf(pos) }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(pos, shift) {
        val from = last; last = pos
        val steps = ludoPath(place, k, from, pos)
        if (pos == -1 && from != -1) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); GameSounds.play(GameSound.Back) }   // sent home
        if (from == -1 && pos != -1) GameSounds.play(GameSound.Mark)                               // out of the yard
        steps.forEachIndexed { i, (sx, sy) ->
            val final = i == steps.lastIndex
            if (from != -1 && pos > from) GameSounds.play(if (final && pos == Ludo.HOME) GameSound.Home else GameSound.Hop)
            val target = Offset(sx + if (final) shift else 0f, sy - if (final) shift else 0f)
            if (steps.size == 1 || pos == -1) { at.animateTo(target, tween(320, easing = FastOutSlowInEasing)); return@forEachIndexed }
            launch { lift.animateTo(0.32f, tween(70)); lift.animateTo(0f, tween(70)) }
            at.animateTo(target, tween(140, easing = FastOutSlowInEasing))
        }
    }
    // bigger in the yard so they fill their nests; a little smaller on the narrow track
    val size by animateDpAsState(cell * if (pos == -1) 1.12f else 0.92f, label = "size")
    val hop = if (canMove) bounce * 0.18f else 0f
    val color = LudoColors[seat]
    Box(
        Modifier.offset(cell * at.value.x - size / 2, cell * (at.value.y - lift.value - hop) - size / 2).size(size)
            .alpha(if (faded) 0.55f else 1f)
            .semantics { contentDescription = label + if (canMove) ", can move" else "" }
            .then(if (canMove) Modifier.clickable(onClick = onTap) else Modifier),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2
            val o = Offset(r, r)
            if (canMove) drawCircle(color.copy(alpha = 0.35f + 0.25f * bounce), r * 1.0f, o)          // glow
            drawCircle(Color.Black.copy(alpha = 0.22f), r * 0.78f, o + Offset(0f, r * 0.14f))        // shadow
            drawCircle(Color.White, r * 0.8f, o)                                                     // rim
            drawCircle(Brush.radialGradient(listOf(color, LudoDark[seat]), o - Offset(r * 0.2f, r * 0.25f), r * 0.9f), r * 0.66f, o)
            drawCircle(Color.White.copy(alpha = 0.9f), r * 0.24f, o)                                 // the pawn's head
            drawCircle(Color.White.copy(alpha = 0.45f), r * 0.16f, o - Offset(r * 0.28f, r * 0.3f))  // shine
            if (canMove) drawCircle(Color.White, r * 0.8f, o, style = Stroke(r * 0.12f))
        }
    }
}

/** A dice that tumbles (spins and bounces, faces flicking) while rolling, then lands on [value]. */
@Composable
fun LudoDice(value: Int?, color: Color, enabled: Boolean, rolling: Boolean, size: Dp = 64.dp, onRoll: () -> Unit) {
    var shown by remember { mutableStateOf(value ?: 6) }
    val spin = remember { Animatable(0f) }
    LaunchedEffect(rolling, value) {
        if (rolling) {
            launch { while (true) { spin.animateTo(spin.value + 90f, tween(110)) } }
            while (true) { shown = (1..6).random(); delay(80) }
        } else {
            if (value != null) shown = value
            spin.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    LaunchedEffect(rolling) { if (rolling) GameSounds.play(GameSound.Dice) }
    val ready by rememberInfiniteTransition(label = "ready").animateFloat(1f, 1.08f,
        infiniteRepeatable(tween(600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "ready")
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.size(size).scale(if (enabled && !rolling) ready else 1f).rotate(spin.value % 360f)
            .shadow(if (enabled) 8.dp else 2.dp, RoundedCornerShape(size * 0.24f))
            .clip(RoundedCornerShape(size * 0.24f)).background(Color.White)
            .border(3.dp, if (enabled) color else color.copy(alpha = 0.35f), RoundedCornerShape(size * 0.24f))
            .clickable(enabled = enabled) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onRoll() }
            .padding(size * 0.12f)
            .semantics { contentDescription = if (enabled) "Roll the dice" else "Dice shows $shown" },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = this.size.width * 0.1f
            val dot = Color(0xFF1F1F1F)   // a player who waits has a dimmed card already
            fun d(fx: Float, fy: Float) = drawCircle(dot, r, Offset(this.size.width * fx, this.size.height * fy))
            val l = 0.2f; val m = 0.5f; val h = 0.8f
            when (shown) {
                1 -> drawCircle(color, r * 1.5f, Offset(this.size.width * m, this.size.height * m))
                2 -> { d(l, l); d(h, h) }
                3 -> { d(l, l); d(m, m); d(h, h) }
                4 -> { d(l, l); d(h, l); d(l, h); d(h, h) }
                5 -> { d(l, l); d(h, l); d(m, m); d(l, h); d(h, h) }
                else -> { d(l, l); d(h, l); d(l, m); d(h, m); d(l, h); d(h, h) }
            }
        }
    }
}

/** One player's corner card: picture ringed in their colour, name, and the dice when it's their turn. */
@Composable
private fun PlayerCard(
    seat: Int, info: LudoSeatInfo?, active: Boolean, home: Int, diceValue: Int?, rolling: Boolean, canRoll: Boolean,
    alignEnd: Boolean, onRoll: () -> Unit, modifier: Modifier = Modifier,
) {
    if (info == null) { Spacer(modifier); return }
    val color = LudoColors[seat]
    val glow by animateFloatAsState(if (active) 1f else 0f, label = "glow")
    val avatar = @Composable {
        Box(Modifier.size(42.dp).border(3.dp, color.copy(alpha = 0.4f + 0.6f * glow), CircleShape).padding(3.dp)) {
            if (info.phone) Box(Modifier.size(36.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Bot, null, Modifier.size(22.dp), tint = Color.White)
            } else Avatar(info.avatarUrl, info.fullName, 36.dp)
        }
    }
    val text = @Composable {
        Column(horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start, modifier = Modifier.padding(horizontal = 7.dp)) {
            Text(info.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (info.out) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
            Text(if (info.out) "Left the game" else if (home > 0) "$home of 4 home" else if (info.phone) "Phone" else LudoColorNames[seat],
                style = MaterialTheme.typography.labelSmall, color = if (active) color else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val dice = @Composable {
        // everyone keeps their last roll on their card, faded until it's their turn again
        Box(Modifier.size(52.dp).alpha(if (active) 1f else 0.35f), contentAlignment = Alignment.Center) {
            if (active || diceValue != null) LudoDice(diceValue, color, enabled = active && canRoll, rolling = active && rolling, size = if (active) 48.dp else 40.dp, onRoll = onRoll)
        }
    }
    Row(
        modifier.clip(RoundedCornerShape(20.dp)).background(color.copy(alpha = 0.08f + 0.12f * glow))
            .border(2.dp, color.copy(alpha = 0.9f * glow), RoundedCornerShape(20.dp)).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (alignEnd) Arrangement.End else Arrangement.Start,
    ) {
        if (alignEnd) { dice(); Box(Modifier.weight(1f)) { Box(Modifier.align(Alignment.CenterEnd)) { text() } }; avatar() }
        else { avatar(); Box(Modifier.weight(1f)) { text() }; dice() }
    }
}

/**
 * The whole table: the line saying what's happening, a card for each player at their own yard, and the board.
 * [mine]: your colour, always at the bottom left (the owner's wish: like sitting at a real board).
 */
@Composable
private fun LudoTable(
    seats: List<Int>, pieces: List<Int>, players: List<LudoSeatInfo>, turn: Int?, headline: String, subline: String?,
    diceValue: Int?, rolling: Boolean, canRoll: Boolean, movable: Set<Int>, mine: Int?, onRoll: () -> Unit, onPick: (Int, Int) -> Unit,
) {
    val bySeat = seats.indices.associateBy { seats[it] }
    val activeColor = turn?.let { LudoColors[seats[it]] } ?: MaterialTheme.colorScheme.primary
    // what each player rolled last
    val rolled = remember(seats) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
    LaunchedEffect(turn, diceValue, rolling) { if (turn != null && diceValue != null && !rolling) rolled[turn] = diceValue }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(18.dp), color = activeColor.copy(alpha = 0.14f),
            // always the same height, whatever it says: the board under it must not move
            modifier = Modifier.fillMaxWidth().padding(bottom = Space.sm).height(62.dp),
        ) {
            Column(Modifier.padding(horizontal = Space.md), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                AnimatedContent(headline, label = "headline") { h ->
                    Text(h, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!subline.isNullOrBlank()) Text(subline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        @Composable fun Seat(place: Int, end: Boolean, m: Modifier) {
            val seat = Ludo.seatAt(place, mine)
            val p = bySeat[seat]
            PlayerCard(seat, p?.let { players.getOrNull(it) }, active = p != null && p == turn,
                home = p?.let { i -> (0..3).count { pieces.getOrNull(i * 4 + it) == Ludo.HOME } } ?: 0,
                diceValue = (if (p != null && p == turn) diceValue else null) ?: p?.let { rolled[it] }, rolling = rolling, canRoll = canRoll, alignEnd = end, onRoll = onRoll, modifier = m)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            Seat(0, false, Modifier.weight(1f)); Seat(1, true, Modifier.weight(1f))
        }
        Spacer(Modifier.height(Space.sm))
        LudoBoard(seats, pieces, movable, mine, onPick)
        Spacer(Modifier.height(Space.sm))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            Seat(3, false, Modifier.weight(1f)); Seat(2, true, Modifier.weight(1f))
        }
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
    var leaving by remember { mutableStateOf(false) }
    var event by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var theirDice by remember { mutableStateOf(false) }
    val oneAtATime = remember { kotlinx.coroutines.sync.Mutex() }
    // Somebody else rolled: their dice tumbles and lands before their piece moves. What comes in meanwhile waits its turn.
    suspend fun show(x: LudoGame) = oneAtATime.withLock {
        val old = g
        if (old != null && olderThan(x, old)) return@withLock
        val by = old?.let { rolledSince(it, x) }?.takeIf { x.players.getOrNull(it) != me.id }
        if (old != null && by != null) {
            try {
                theirDice = true
                g = old.copy(turn = by, dice = null, lastRoll = null, lastBy = null)
                delay(800)
            } finally { theirDice = false }
            g = old.copy(turn = by, dice = x.lastRoll, lastRoll = x.lastRoll, lastBy = by)
            if (x.dice == null) delay(650)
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
                .onFailure { AppState.toast(Errors.message(it)); load() }
            busy = false
        }
    }
    val game = g
    fun name(p: String) = if (p == me.id) "You" else people[p]?.displayName ?: "A friend"
    GameEndSounds(if (game?.status != "won") null else if (game.winner == me.id) GameSound.Win else GameSound.Lose,
        myTurn = game?.takeIf { it.status == "playing" }?.let { it.players.getOrNull(it.turn) == me.id })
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
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
            if (game == null) { Text(error ?: "Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
            val myIndex = game.players.indexOf(me.id)
            val myTurn = game.status == "playing" && game.turn == myIndex
            val movable = if (myTurn && game.dice != null && !busy) Ludo.movable(game.pieces, myIndex, game.dice).map { myIndex * 4 + it }.toSet() else emptySet()
            // only one piece can move: move it for you (a short pause so you see which)
            // Once per roll: if it fails (no internet), the piece keeps glowing for you to tap, instead of trying forever.
            val rollKey = "${game.moves}/${game.dice}/${game.pieces}"
            var autoTried by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(movable, rollKey) {
                if (movable.size == 1 && autoTried != rollKey) { delay(650); autoTried = rollKey; val only = movable.first(); act { Repo.ludoMove(id, only % 4) } }
            }
            val asked = coinsOpen(game.coins, game.coinsState, game.moves > 0 || game.lastRoll != null)
            val headline = when (game.status) {
                "cancelled" -> "Game cancelled"
                "won" -> if (game.winner == me.id) "You won! 🎉" else "${name(game.winner ?: "")} won the game"
                else -> when {
                    asked -> "First agree on the coins"
                    myTurn && game.dice == null -> "Your turn · tap your dice"
                    myTurn && (movable.size > 1 || (movable.size == 1 && autoTried == rollKey)) -> "You rolled ${game.dice} · tap a glowing piece"
                    myTurn -> "You rolled ${game.dice}"
                    else -> "${name(game.players[game.turn])}'s turn"
                }
            }
            val sub = event ?: game.lastRoll?.let { r ->
                val who = game.lastBy?.let { game.players.getOrNull(it) }?.let(::name) ?: return@let null
                when {
                    myTurn && game.dice != null -> null
                    r == 6 && game.lastBy == game.turn -> "$who rolled a 6 · rolls again"
                    else -> "$who rolled $r"
                }
            }
            val infos = game.players.map { p -> LudoSeatInfo(if (p == me.id) "You" else name(p).substringBefore(' '), people[p]?.avatarUrl, out = p in game.outPlayers, isMe = p == me.id,
                fullName = people[p]?.displayName ?: name(p)) }
            LudoTable(
                game.seats, game.pieces, infos, turn = game.turn.takeIf { game.status == "playing" }, headline = headline, subline = sub,
                diceValue = game.dice ?: game.lastRoll.takeIf { game.lastBy == game.turn },
                rolling = rolling || theirDice, canRoll = myTurn && game.dice == null && !busy && !asked, movable = movable, mine = game.seats.getOrNull(myIndex),
                onRoll = {
                    rolling = true
                    act { Repo.ludoRoll(id).also { delay(550); rolling = false } }
                    scope.launch { delay(2500); rolling = false }
                },
                onPick = { player, k -> if (player == myIndex) act { Repo.ludoMove(id, k) } },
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
            LudoRulesNote()
        }
    }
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
    var stuck by remember { mutableStateOf(false) }      // the last roll moved nothing: say so
    var myRoll by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var event by remember { mutableStateOf<String?>(null) }
    var score by remember { mutableStateOf(prefs.getInt("ludo-w", 0) to prefs.getInt("ludo-l", 0)) }
    val scope = rememberCoroutineScope()
    val whoName = { i: Int -> if (i == 0) "You" else LudoColorNames[seats[i]] }

    GameEndSounds(winner?.let { if (it == 0) GameSound.Win else GameSound.Lose })
    fun next() { turn = (turn + 1) % players; dice = null; sixes = 0 }
    fun applyMove(k: Int) {
        val d = dice ?: return
        val r = Ludo.move(pieces, seats, turn, k, d)
        captureLine(pieces, r.pieces, seats) { i -> if (i == 0) "you" else whoName(i) }?.replaceFirstChar { it.uppercase() }?.let { line ->
            event = line; scope.launch { delay(3500); if (event == line) event = null }
        }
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
        try { delay(650) } finally { rolling = false }   // also when a new game interrupts the roll
        val d = (1..6).random()
        lastRoll = d; lastBy = turn
        if (d == 6 && sixes >= 2) { event = "Three 6s in a row · turn lost"; delay(700); next(); return }
        sixes = if (d == 6) sixes + 1 else 0
        if (Ludo.movable(pieces, turn, d).isEmpty()) { stuck = true; delay(900); next(); return }
        dice = d
    }
    // the phone players, and your only possible move
    LaunchedEffect(turn, dice, winner, pieces) {
        if (winner != null) return@LaunchedEffect
        if (turn == 0) {
            val d = dice ?: return@LaunchedEffect
            val can = Ludo.movable(pieces, 0, d)
            if (can.size == 1) { delay(650); applyMove(can.first()) }
            return@LaunchedEffect
        }
        delay(600)
        if (dice == null) roll()
        else { delay(450); Ludo.pick(pieces, seats, turn, dice!!)?.let(::applyMove) }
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
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = Space.sm)) {
                listOf(2, 3, 4).forEach { n -> FilterChip(players == n, { restart(n) }, label = { Text("$n players") }) }
            }
            val movable = if (turn == 0 && dice != null && winner == null && !rolling) Ludo.movable(pieces, 0, dice!!).toSet() else emptySet()
            val headline = when {
                winner == 0 -> "You won! 🎉"
                winner != null -> "${whoName(winner!!)} won the game"
                turn == 0 && dice == null -> "Your turn · tap your dice"
                turn == 0 && movable.size > 1 -> "You rolled $dice · tap a glowing piece"
                turn == 0 -> "You rolled $dice"
                else -> "${whoName(turn)}'s turn"
            }
            val sub = event ?: lastRoll?.let { r -> lastBy?.let { b -> if (turn == 0 && dice != null) null else if (r == 6 && b == turn) "${whoName(b)} rolled a 6 · rolls again" else "${whoName(b)} rolled $r" + if (stuck) " · no move" else "" } }
            val infos = seats.indices.map { LudoSeatInfo(if (it == 0) "You" else LudoColorNames[seats[it]], if (it == 0) AppState.me?.active?.avatarUrl else null, isMe = it == 0, phone = it != 0,
                fullName = AppState.me?.active?.displayName ?: "You") }
            LudoTable(
                seats, pieces, infos, turn = turn.takeIf { winner == null }, headline = headline, subline = sub,
                diceValue = if (turn == 0) dice ?: lastRoll.takeIf { lastBy == 0 } else lastRoll.takeIf { lastBy == turn },
                rolling = rolling, canRoll = turn == 0 && dice == null && !settling && winner == null, movable = movable, mine = seats[0],
                onRoll = { if (!settling) { settling = true; myRoll = scope.launch { roll(); settling = false } } },
                onPick = { player, k -> if (player == 0) applyMove(k) },
            )
            if (winner != null) Button(onClick = { restart(players) }, modifier = Modifier.padding(top = Space.md)) { Text("Play again") }
            LudoRulesNote()
        }
    }
}
