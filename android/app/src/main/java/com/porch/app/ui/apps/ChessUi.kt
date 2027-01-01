package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.ButtonDefaults
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import com.porch.app.data.AppState
import com.porch.app.ui.components.Avatar
import kotlin.math.roundToInt
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Light = Color(0xFFF3E6CF)
private val Dark = Color(0xFFB07F57)
private val Frame = listOf(Color(0xFF8A5A3A), Color(0xFF5E3A24))
private val LastMove = Color(0x80F2D34B)
private val Selected = Color(0x9970B75A)
private val Hint = Color(0x4D1E1712)
private val CheckRed = Color(0xFFE53935)

private fun pieceName(c: Char) = (if (Chess.isWhite(c)) "white " else "black ") + when (c.lowercaseChar()) {
    'k' -> "king"; 'q' -> "queen"; 'r' -> "rook"; 'b' -> "bishop"; 'n' -> "knight"; else -> "pawn"
}

@Composable
private fun PieceImage(c: Char, modifier: Modifier = Modifier) = Image(ChessPieces.picture(c), null, modifier)

/** The pieces that slid in the last move, as (from, to): one, or the king and rook when castling. */
internal fun chessSlides(before: Chess.Pos?, after: Chess.Pos, last: Pair<Int, Int>?): Map<Int, Int> {
    if (before == null || last == null) return emptyMap()
    val (from, to) = last
    val c = before.at(from)
    // only a move just made, not one shown again after taking moves back
    if (c == '.' || after.at(from) != '.' || after.at(to) == '.' || Chess.isWhite(after.at(to)) != Chess.isWhite(c)) return emptyMap()
    val slides = mutableMapOf(to to from)
    if (c.lowercaseChar() == 'k' && kotlin.math.abs(to - from) == 2 && from / 8 == to / 8)
        if (to > from) slides[to - 1] = to + 1 else slides[to + 1] = to - 2
    return slides
}

/**
 * A chess board you can play on: tap a piece to see where it can go and tap a dot, or drag the piece there.
 * Moves slide across the board. [whiteBottom] turns it so your pieces are at the bottom.
 * [onMove] is null when it isn't your turn.
 */
@Composable
fun ChessBoard(pos: Chess.Pos, whiteBottom: Boolean, last: Pair<Int, Int>?, onMove: ((Chess.Move) -> Unit)?, small: Boolean = false) {
    val fen = pos.fen()
    var selected by remember(fen) { mutableStateOf<Int?>(null) }
    var promoting by remember(fen) { mutableStateOf<List<Chess.Move>?>(null) }
    val canMove = onMove != null
    val legal = remember(fen, canMove) { if (canMove) Chess.legal(pos) else emptyList() }
    val targets = selected?.let { s -> legal.filter { it.from == s }.map { it.to }.toSet() }.orEmpty()
    val checkSq = remember(fen) { if (!small && Chess.inCheck(pos)) pos.board.indexOf(if (pos.white) 'K' else 'k') else -1 }

    // the piece under your finger: its square and where the finger is
    var dragging by remember(fen) { mutableStateOf<Int?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var dropped by remember { mutableStateOf(false) }      // you put the piece there yourself: nothing to slide

    val heard = remember { arrayOf<GameSound?>(null) }
    // the last move slides from where it was
    val shown = remember { arrayOf<Chess.Pos?>(null) }
    val captured = remember { arrayOf<Pair<Int, Char>?>(null) }
    val slides = remember(fen) {
        val before = shown[0]
        if (!small) heard[0] = chessSound(before, pos)
        val m = if (small || dropped) emptyMap() else chessSlides(before, pos, last)
        captured[0] = last?.takeIf { m.isNotEmpty() }?.second?.let { to -> before?.at(to)?.takeIf { it != '.' }?.let { to to it } }
        shown[0] = pos
        m
    }
    // what was taken in this move, also when you dragged the piece there yourself
    val taken = remember(fen) { heard[0] == GameSound.Take || captured[0] != null }
    val boom = remember(fen) { Animatable(0f) }
    val slide = remember(fen) { Animatable(if (slides.isEmpty()) 1f else 0f) }
    val haptics = LocalHapticFeedback.current
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(fen) {
        dropped = false
        if (!small) heard[0].let { s -> heard[0] = null; launch { if (slide.value < 1f) delay(SLIDE_MS - 70L); GameSounds.play(s) } }   // heard as it is set down
        if (taken && !small) launch { if (slide.value < 1f) delay(SLIDE_MS - 60L); boom.animateTo(1f, tween(480, easing = androidx.compose.animation.core.LinearEasing)) }
        if (slide.value < 1f) slide.animateTo(1f, tween(SLIDE_MS, easing = FastOutSlowInEasing))
        if (!first && !small) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        first = false
    }

    fun play(from: Int, to: Int): Boolean {
        val moves = legal.filter { it.from == from && it.to == to }
        if (moves.isEmpty()) return false
        if (moves.size > 1) promoting = moves else onMove?.invoke(moves.first())
        selected = null
        return true
    }
    fun mine(sq: Int) = pos.at(sq).let { it != '.' && Chess.isWhite(it) == pos.white }
    /** The square drawn at this row and column, and back (it is its own opposite). */
    fun turned(i: Int) = if (whiteBottom) i else 63 - i

    // the king who lost lies down
    val fallen = remember(fen) { if (!small && Chess.result(pos) == "checkmate") checkSq else -1 }
    val fall = remember(fen) { Animatable(0f) }
    LaunchedEffect(fen) { if (fallen >= 0) { delay(SLIDE_MS + 260L); fall.animateTo(1f, androidx.compose.animation.core.spring(0.55f, 120f)) } }
    BoxWithConstraints((if (small) Modifier else Modifier.shadow(8.dp, RoundedCornerShape(16.dp)).background(Brush.linearGradient(Frame), RoundedCornerShape(16.dp)).padding(7.dp))
        .fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(if (small) 4.dp else 10.dp))) {
        val cell = maxWidth / 8
        val dragState = rememberUpdatedState(Triple<(Int) -> Boolean, (Int, Int) -> Boolean, Boolean>(::mine, ::play, whiteBottom))
        Column(
            Modifier.fillMaxSize().then(if (!canMove) Modifier else Modifier.pointerInput(fen) {
                fun squareAt(o: Offset): Int? {
                    val c = (o.x / (size.width / 8f)).toInt(); val r = (o.y / (size.height / 8f)).toInt()
                    if (o.x < 0 || o.y < 0 || c !in 0..7 || r !in 0..7) return null
                    return (r * 8 + c).let { if (dragState.value.third) it else 63 - it }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val from = squareAt(down.position)?.takeIf { dragState.value.first(it) } ?: return@awaitEachGesture
                    val start = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                    selected = from; finger = start.position; dragging = from
                    val finished = drag(start.id) { finger = it.position; it.consume() }
                    val to = squareAt(finger)
                    dragging = null
                    if (finished && to != null && to != from) {
                        dropped = true
                        if (!dragState.value.second(from, to)) { dropped = false; selected = null }
                    }
                }
            }),
        ) {
            for (row in 0 until 8) Row(Modifier.weight(1f)) {
                for (col in 0 until 8) {
                    val sq = turned(row * 8 + col)
                    val c = pos.at(sq)
                    val dark = (row + col) % 2 == 1
                    val tint = when {
                        sq == selected -> Selected
                        last != null && (sq == last.first || sq == last.second) -> LastMove
                        else -> Color.Transparent
                    }
                    Box(
                        Modifier.weight(1f).fillMaxSize().background(if (dark) Dark else Light).background(tint)
                            .drawBehind {
                                if (sq == checkSq) drawRect(Brush.radialGradient(listOf(CheckRed, CheckRed.copy(alpha = 0.7f), Color.Transparent), radius = size.minDimension * 0.62f))
                            }
                            .then(if (small) Modifier else Modifier.semantics { contentDescription = Chess.name(sq) + if (c != '.') ", " + pieceName(c) else "" })
                            .then(if (!canMove) Modifier else Modifier.clickable(remember { MutableInteractionSource() }, indication = null) {
                                val s = selected
                                when {
                                    s != null && sq in targets -> play(s, sq)
                                    mine(sq) -> selected = if (selected == sq) null else sq
                                    else -> selected = null
                                }
                            }),
                    ) {
                        if (!small && col == 0) Text(Chess.name(sq)[1].toString(), fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold,
                            color = if (dark) Light else Dark, modifier = Modifier.align(Alignment.TopStart).padding(2.dp))
                        if (!small && row == 7) Text(Chess.name(sq)[0].toString(), fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.SemiBold,
                            color = if (dark) Light else Dark, modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 3.dp, vertical = 1.dp))
                    }
                }
            }
        }
        // light from the top left, over the whole board
        if (!small) Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Black.copy(alpha = 0.10f)))))
        // the pieces, over the squares, so they can slide and be dragged
        @Composable fun PieceAt(sq: Int, c: Char, modifier: Modifier = Modifier) {
            val from = slides[sq]
            PieceImage(c, modifier.offset {
                val px = cell.toPx()
                fun at(i: Int) = turned(i).let { Offset(it % 8 * px, it / 8 * px) }
                val o = if (sq == dragging) Offset(finger.x - px / 2, finger.y - px) 
                    else if (from != null) at(from) + (at(sq) - at(from)) * slide.value else at(sq)
                IntOffset(o.x.roundToInt(), o.y.roundToInt())
            }.size(cell).graphicsLayer {
                // a piece is lifted while it goes, when you hold it, and a little when you chose it
                val up = if (sq == dragging) 1.45f else if (from != null) 1f + 0.16f * kotlin.math.sin(Math.PI.toFloat() * slide.value) else if (sq == selected) 1.1f else 1f
                scaleX = up; scaleY = up
                if (sq == fallen) { rotationZ = 84f * fall.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.72f, 0.9f) }
            }.then(if (small) Modifier else Modifier.drawBehind { drawOval(Color.Black.copy(alpha = 0.24f), Offset(size.width * 0.2f, size.height * 0.78f), androidx.compose.ui.geometry.Size(size.width * 0.66f, size.height * 0.16f)) }).padding(cell * 0.03f))
        }
        captured[0]?.let { (sq, c) ->
            val spot = turned(sq); PieceImage(c, Modifier.offset(cell * (spot % 8), cell * (spot / 8)).size(cell).graphicsLayer { val gone = ((slide.value - 0.72f) / 0.28f).coerceIn(0f, 1f); alpha = 1f - gone; scaleX = 1f - 0.5f * gone; scaleY = scaleX }.padding(cell * 0.03f))
        }
        val order = (0 until 64).filter { pos.at(it) != '.' }.sortedBy { if (it == dragging) 2 else if (it in slides) 1 else 0 }
        order.forEach { sq -> key(sq) { PieceAt(sq, pos.at(sq)) } }
        // where the chosen piece can go: a dot, or a ring round a piece it can take
        targets.forEach { sq ->
            val spot = turned(sq)
            Box(Modifier.offset(cell * (spot % 8), cell * (spot / 8)).size(cell).drawBehind {
                if (pos.at(sq) == '.') { drawCircle(Color.White.copy(alpha = 0.5f), size.minDimension * 0.175f); drawCircle(Hint, size.minDimension * 0.15f) }
                else drawCircle(Hint, size.minDimension * 0.44f, style = Stroke(size.minDimension * 0.09f))
            })
        }
        if (taken && !small && last != null) { val spot = turned(last.second)
            Box(Modifier.offset(cell * (spot % 8), cell * (spot / 8)).size(cell).drawBehind { burst(center, size.width * 0.95f, if (pos.white) Color(0xFF3A3230) else Color(0xFFFFF4DD), boom.value) }) }
    }
    promoting?.let { moves ->
        PorchDialog(
            onDismissRequest = { promoting = null; dropped = false },
            title = { Text("Promote to") },
            text = {
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    moves.sortedBy { "qrbn".indexOf(it.promo!!.lowercaseChar()) }.forEach { m ->
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Dark).clickable { promoting = null; onMove?.invoke(m) }
                            .semantics { contentDescription = pieceName(m.promo!!) },
                            contentAlignment = Alignment.Center) { PieceImage(m.promo!!, Modifier.size(48.dp)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { DialogCancel(onClick = { promoting = null; dropped = false }) { Text("Cancel") } },
        )
    }
}

/** The pieces [white]'s side has taken so far, strongest first. */
internal fun chessTaken(pos: Chess.Pos, white: Boolean): List<Char> {
    val full = mapOf('q' to 1, 'r' to 2, 'b' to 2, 'n' to 2, 'p' to 8)
    return full.flatMap { (k, n) ->
        val piece = if (white) k else k.uppercaseChar()       // what the other side is missing
        List((n - pos.board.count { it == piece }).coerceAtLeast(0)) { piece }
    }
}

/** How many points ahead [white] is, counting pawns as 1 and a queen as 9. */
internal fun chessLead(pos: Chess.Pos, white: Boolean): Int {
    val worth = mapOf('q' to 9, 'r' to 5, 'b' to 3, 'n' to 3, 'p' to 1)
    val sum = pos.board.sumOf { c -> (worth[c.lowercaseChar()] ?: 0) * if (Chess.isWhite(c)) 1 else -1 }
    return if (white) sum else -sum
}

/** Someone at the chess board. [phone] shows a robot in place of a picture. */
class ChessSeat(val name: String, val avatarUrl: String?, val phone: Boolean = false, val onClick: (() -> Unit)? = null)

/** A player's strip above or below the board: always the same height, so the board stays put. */
@Composable
private fun ChessPlayer(seat: ChessSeat, pos: Chess.Pos, white: Boolean, turn: Boolean, note: String?) {
    val taken = remember(pos) { chessTaken(pos, white) }
    val lead = remember(pos) { chessLead(pos, white) }
    Row(
        Modifier.fillMaxWidth().height(56.dp).then(seat.onClick?.let { Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = it) } ?: Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).border(2.dp, if (turn) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape).padding(3.dp), contentAlignment = Alignment.Center) {
            if (seat.phone) Box(Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                Icon(PorchIcons.Bot, null, Modifier.size(20.dp))
            } else Avatar(seat.avatarUrl, seat.name, 34.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(seat.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(if (white) "  White" else "  Black", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                taken.forEachIndexed { i, c ->
                    // the same pieces overlap a little, so a long row fits
                    val same = i > 0 && taken[i - 1] == c
                    Box(Modifier.width(if (same) 8.dp else 16.dp).height(18.dp)) {
                        PieceImage(c, Modifier.offset(x = if (same) (-8).dp else 0.dp).then(Modifier.requiredPiece()))
                    }
                }
                if (lead > 0) Text(" +$lead", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (note != null) Text(note, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
private fun Modifier.requiredPiece() = wrapContentSize(Alignment.CenterStart, unbounded = true).size(18.dp)

/**
 * The whole chess table: what's happening, the other player, the board, you. Every strip keeps its
 * height whatever it says, so the board never jumps.
 */
@Composable
fun ChessTable(
    pos: Chess.Pos, youWhite: Boolean, you: ChessSeat, other: ChessSeat, last: Pair<Int, Int>?, headline: String, alert: Boolean,
    playing: Boolean, otherNote: String?, onMove: ((Chess.Move) -> Unit)?,
) {
    GameHeadline(headline, null, alert)
    ChessPlayer(other, pos, !youWhite, playing && pos.white != youWhite, otherNote)
    ChessBoard(pos, youWhite, last, onMove)
    ChessPlayer(you, pos, youWhite, playing && pos.white == youWhite, null)
}

/** The line over a game's board. Always the same height. */
@Composable
internal fun GameHeadline(text: String, sub: String?, alert: Boolean = false, twoLines: Boolean = false) {
    Column(Modifier.fillMaxWidth().height(if (twoLines) 60.dp else 40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        if (twoLines) Text(sub.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Check, or how the game ended, in a few words; null when it's just someone's move. */
fun chessStatus(pos: Chess.Pos, other: String, youWhite: Boolean): String? {
    val yours = pos.white == youWhite
    return when (Chess.result(pos)) {
        "checkmate" -> if (yours) "Checkmate, $other won" else "Checkmate, you won 🎉"
        "stalemate" -> "Stalemate, it's a draw"
        "draw" -> "It's a draw"
        else -> if (!Chess.inCheck(pos)) null else if (yours) "You're in check" else "$other is in check"
    }
}

/** The square a move went from and to, from "e2e4". */
fun uciSquares(uci: String): Pair<Int, Int>? =
    if (uci.length >= 4) Chess.square(uci.take(2)) to Chess.square(uci.substring(2, 4)) else null

private const val SLIDE_MS = 250
private val Levels = listOf(1 to "Easy", 2 to "Normal", 3 to "Hard")

/** Chess against the phone, with three levels and take-back. The game waits on this phone if you leave. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoloChess(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("games", android.content.Context.MODE_PRIVATE) }
    var history by rememberSaveable { mutableStateOf(prefs.getString("chess-game", "").orEmpty().split(' ').filter { it.isNotBlank() }) }   // moves as "e2e4"
    var youWhite by rememberSaveable { mutableStateOf(prefs.getBoolean("chess-white", true)) }
    var level by rememberSaveable { mutableStateOf(prefs.getInt("chess-level", 2)) }
    var score by remember { mutableStateOf(Triple(prefs.getInt("chess-w", 0), prefs.getInt("chess-l", 0), prefs.getInt("chess-d", 0))) }
    var counted by rememberSaveable { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }

    val pos = remember(history) { history.fold(Chess.parse(Chess.START)) { p, m -> Chess.playUci(p, m) ?: p } }
    val result = remember(pos) { Chess.result(pos) }
    val yourTurn = pos.white == youWhite

    LaunchedEffect(history, youWhite, result) {
        // a finished game isn't kept, so it can't be counted twice
        prefs.edit().putString("chess-game", if (result == null) history.joinToString(" ") else "").putBoolean("chess-white", youWhite).apply()
    }
    LaunchedEffect(history, youWhite) {
        if (result == null && !yourTurn) {
            delay(450)
            val m = withContext(Dispatchers.Default) { Chess.bestMove(pos, level) }
            if (m != null) history = history + m.uci()
        }
    }
    LaunchedEffect(result) {
        if (result != null && !counted) {
            counted = true
            val key = when {
                result == "checkmate" && pos.white != youWhite -> "chess-w"
                result == "checkmate" -> "chess-l"
                else -> "chess-d"
            }
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
            score = Triple(prefs.getInt("chess-w", 0), prefs.getInt("chess-l", 0), prefs.getInt("chess-d", 0))
        }
    }
    GameEndSounds(when { result == null -> null; result != "checkmate" -> GameSound.Draw; pos.white != youWhite -> GameSound.Win; else -> GameSound.Lose })
    fun newGame(white: Boolean, at: Int) {
        history = emptyList(); youWhite = white; counted = false
        level = at; prefs.edit().putInt("chess-level", at).apply()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text("Chess", fontWeight = FontWeight.Bold) },
                actions = { GameSoundButton(); Text("You ${score.first} · Phone ${score.second} · Draws ${score.third}", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = Space.md)) },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
            val me = AppState.me?.active
            val status = chessStatus(pos, "the phone", youWhite)?.replaceFirstChar { it.uppercase() }
            ChessTable(
                pos, youWhite, ChessSeat(me?.displayName?.ifBlank { null } ?: "You", me?.avatarUrl),
                ChessSeat("Phone · ${Levels.first { it.first == level }.second}", null, phone = true), history.lastOrNull()?.let(::uciSquares),
                headline = status ?: if (yourTurn) "Your move" else "Phone's move", alert = result == null && status != null,
                playing = result == null, otherNote = if (result == null && !yourTurn) "Thinking…" else null,
                onMove = if (yourTurn && result == null) { m -> history = history + m.uci() } else null,
            )
            Spacer(Modifier.height(Space.md))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // take back your last move (and the phone's answer)
                OutlinedButton(enabled = yourTurn && result == null && history.size >= 2, onClick = { history = history.dropLast(2) }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Icon(PorchIcons.Undo, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Take back")
                }
                Button(onClick = { starting = true }, modifier = Modifier.weight(1f).height(48.dp),
                    colors = if (result != null) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()) {
                    Text(if (result != null) "Play again" else "New game")
                }
            }
            Spacer(Modifier.height(Space.lg))
        }
    }
    GameOver(result?.let { endOf(EndSeat("You", AppState.me?.active?.avatarUrl), EndSeat("The phone", null, phone = true), if (it != "checkmate") null else pos.white != youWhite, false) },
        "Play again", onAgain = { newGame(youWhite, level) }, wait = 1400)
    if (starting) ModalBottomSheet(onDismissRequest = { starting = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        NewChessGame(level, youWhite, unfinished = history.isNotEmpty() && result == null) { white, at -> starting = false; newGame(white, at) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NewChessGame(level: Int, youWhite: Boolean, unfinished: Boolean, onStart: (white: Boolean, level: Int) -> Unit) {
    var at by remember { mutableStateOf(level) }
    var side by remember { mutableStateOf(if (youWhite) "White" else "Black") }
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.lg)) {
        Text("New game", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (unfinished) Text("The game you're playing now ends without a winner.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("How strong should the phone be?", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = Space.lg, bottom = Space.xs))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Levels.forEach { (n, label) -> FilterChip(selected = at == n, onClick = { at = n }, label = { Text(label) }) }
        }
        Text("You play", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = Space.md, bottom = Space.xs))
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("White" to "K", "Either" to "Kk", "Black" to "k").forEach { (name, kings) ->
                val on = side == name
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(Dark.copy(alpha = if (on) 0.55f else 0.2f))
                        .border(2.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(16.dp))
                        .clickable { side = name }.padding(vertical = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row { kings.forEach { PieceImage(it, Modifier.size(if (kings.length > 1) 32.dp else 44.dp)) } }
                    Text(name, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Button(onClick = { onStart(when (side) { "White" -> true; "Black" -> false; else -> kotlin.random.Random.nextBoolean() }, at) },
            modifier = Modifier.fillMaxWidth().padding(top = Space.lg).height(50.dp)) { Text("Start") }
    }
}

/** A tiny board for the game card. */
@Composable
fun ChessMini() {
    val p = remember { Chess.parse("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4") }
    ChessBoard(p, whiteBottom = true, last = null, onMove = null, small = true)
}
