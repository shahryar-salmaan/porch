package com.porch.app.ui.apps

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Light = Color(0xFFEEDDBB)
private val Dark = Color(0xFFB58863)
private val LastMove = Color(0x66F6E05E)
private val Selected = Color(0x8862C462)
private val CheckRed = Color(0xAAE53935)

/** The solid glyphs read best for both sides; white pieces are drawn white with a dark outline. */
private fun glyph(c: Char) = when (c.lowercaseChar()) {
    'k' -> "♚"; 'q' -> "♛"; 'r' -> "♜"; 'b' -> "♝"; 'n' -> "♞"; else -> "♟"
}
private fun pieceName(c: Char) = (if (Chess.isWhite(c)) "white " else "black ") + when (c.lowercaseChar()) {
    'k' -> "king"; 'q' -> "queen"; 'r' -> "rook"; 'b' -> "bishop"; 'n' -> "knight"; else -> "pawn"
}

@Composable
private fun PieceGlyph(c: Char, size: androidx.compose.ui.unit.TextUnit) {
    val white = Chess.isWhite(c)
    Box(contentAlignment = Alignment.Center) {
        if (white) Text(glyph(c), fontSize = size, color = Color(0xFF3A2A1A), textAlign = TextAlign.Center)   // outline
        Text(glyph(c), fontSize = if (white) size * 0.86f else size, color = if (white) Color.White else Color(0xFF1F1A17), textAlign = TextAlign.Center)
    }
}

/**
 * A chess board you can play on: tap a piece to see where it can go (dots), tap a dot to move.
 * [whiteBottom] turns the board so your pieces are at the bottom. [onMove] is null when it isn't your turn.
 */
@Composable
fun ChessBoard(pos: Chess.Pos, whiteBottom: Boolean, last: Pair<Int, Int>?, onMove: ((Chess.Move) -> Unit)?, small: Boolean = false) {
    var selected by remember(pos.fen()) { mutableStateOf<Int?>(null) }
    var promoting by remember { mutableStateOf<List<Chess.Move>?>(null) }
    val legal = remember(pos.fen()) { if (onMove != null) Chess.legal(pos) else emptyList() }
    val targets = selected?.let { s -> legal.filter { it.from == s }.map { it.to }.toSet() }.orEmpty()
    val checkSq = if (!small && Chess.inCheck(pos)) pos.board.indexOf(if (pos.white) 'K' else 'k') else -1

    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(if (small) 4.dp else 10.dp))) {
        val cell = maxWidth / 8
        val font = (cell.value * 0.78f).sp
        Column(Modifier.fillMaxSize()) {
            for (row in 0 until 8) Row(Modifier.weight(1f)) {
                for (col in 0 until 8) {
                    val sq = if (whiteBottom) row * 8 + col else (7 - row) * 8 + (7 - col)
                    val c = pos.at(sq)
                    val dark = (sq / 8 + sq % 8) % 2 == 1
                    val tint = when {
                        sq == selected -> Selected
                        sq == checkSq -> CheckRed
                        last != null && (sq == last.first || sq == last.second) -> LastMove
                        else -> Color.Transparent
                    }
                    Box(
                        Modifier.weight(1f).fillMaxSize().background(if (dark) Dark else Light).background(tint)
                            .semantics { contentDescription = Chess.name(sq) + if (c != '.') ", " + pieceName(c) else "" }
                            .then(if (onMove == null) Modifier else Modifier.clickable {
                                when {
                                    sq in targets -> {
                                        val moves = legal.filter { it.from == selected && it.to == sq }
                                        if (moves.size > 1) promoting = moves else moves.firstOrNull()?.let(onMove)
                                        selected = null
                                    }
                                    c != '.' && Chess.isWhite(c) == pos.white -> selected = if (selected == sq) null else sq
                                    else -> selected = null
                                }
                            }),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (c != '.') PieceGlyph(c, font)
                        if (sq in targets) {
                            if (c == '.') Box(Modifier.size(cell * 0.3f).clip(CircleShape).background(Color(0x55000000)))
                            else Box(Modifier.fillMaxSize().padding(2.dp).clip(CircleShape).background(Color(0x33000000)))
                        }
                        if (!small && col == 0) Text(Chess.name(sq)[1].toString(), fontSize = 9.sp, color = if (dark) Light else Dark,
                            modifier = Modifier.align(Alignment.TopStart).padding(2.dp))
                        if (!small && row == 7) Text(Chess.name(sq)[0].toString(), fontSize = 9.sp, color = if (dark) Light else Dark,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp))
                    }
                }
            }
        }
    }
    promoting?.let { moves ->
        AlertDialog(
            onDismissRequest = { promoting = null },
            title = { Text("Promote to") },
            text = {
                Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
                    moves.sortedBy { "qrbn".indexOf(it.promo!!.lowercaseChar()) }.forEach { m ->
                        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Light).clickable { promoting = null; onMove?.invoke(m) },
                            contentAlignment = Alignment.Center) { PieceGlyph(m.promo!!, 36.sp) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { promoting = null }) { Text("Cancel") } },
        )
    }
}

/** A short line under the board: check, or how the game ended. */
fun chessStatus(pos: Chess.Pos, whiteName: String, blackName: String): String? {
    val toMove = if (pos.white) whiteName else blackName
    val moved = if (pos.white) blackName else whiteName
    return when (Chess.result(pos)) {
        "checkmate" -> "Checkmate! $moved won"
        "stalemate" -> "Stalemate: it's a draw"
        "draw" -> "Draw"
        else -> if (Chess.inCheck(pos)) "$toMove: check!" else null
    }
}

/** The square a move went from and to, from "e2e4". */
fun uciSquares(uci: String): Pair<Int, Int>? =
    if (uci.length >= 4) Chess.square(uci.take(2)) to Chess.square(uci.substring(2, 4)) else null

/** Chess against the phone, with three levels and take-back. Nothing is saved but the score. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoloChess(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("games", android.content.Context.MODE_PRIVATE) }
    var history by rememberSaveable { mutableStateOf(listOf<String>()) }       // moves as "e2e4"
    var youWhite by rememberSaveable { mutableStateOf(true) }
    var level by rememberSaveable { mutableStateOf(prefs.getInt("chess-level", 2)) }
    var score by remember { mutableStateOf(Triple(prefs.getInt("chess-w", 0), prefs.getInt("chess-l", 0), prefs.getInt("chess-d", 0))) }
    var thinking by remember { mutableStateOf(false) }
    var counted by rememberSaveable { mutableStateOf(false) }

    val pos = remember(history) { history.fold(Chess.parse(Chess.START)) { p, m -> Chess.playUci(p, m) ?: p } }
    val result = remember(pos) { Chess.result(pos) }
    val yourTurn = pos.white == youWhite

    LaunchedEffect(history, youWhite) {
        if (result == null && !yourTurn) {
            thinking = true
            delay(300)
            val m = withContext(Dispatchers.Default) { Chess.bestMove(pos, level) }
            thinking = false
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
    fun newGame(white: Boolean) { history = emptyList(); youWhite = white; counted = false }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Chess", fontWeight = FontWeight.Bold) },
                actions = {
                    // take back your last move (and the phone's answer)
                    IconButton(enabled = !thinking && history.isNotEmpty() && result == null, onClick = {
                        history = history.dropLast(if (yourTurn) 2 else 1)
                    }) { Icon(Icons.AutoMirrored.Outlined.Undo, "Take back") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("You ${score.first}  ·  Phone ${score.second}  ·  Draws ${score.third}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to "Easy", 2 to "Normal", 3 to "Hard").forEach { (n, label) ->
                    FilterChip(selected = level == n, onClick = { level = n; prefs.edit().putInt("chess-level", n).apply() }, label = { Text(label) })
                }
            }
            Spacer(Modifier.height(Space.sm))
            Text(
                chessStatus(pos, if (youWhite) "You" else "Phone", if (youWhite) "Phone" else "You")?.replace("You: check!", "You're in check!")
                    ?: if (thinking) "The phone is thinking…" else if (yourTurn) "Your move" else "",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(Space.sm))
            ChessBoard(pos, whiteBottom = youWhite, last = history.lastOrNull()?.let(::uciSquares),
                onMove = if (yourTurn && result == null && !thinking) { m -> history = history + m.uci() } else null)
            Spacer(Modifier.height(Space.md))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { newGame(true) }) { Text("New game as white") }
                OutlinedButton(onClick = { newGame(false) }) { Text("As black") }
            }
            if (result != null) {
                Spacer(Modifier.height(Space.sm))
                Button(onClick = { newGame(youWhite) }) { Text("Play again") }
            }
        }
    }
}

/** A tiny board for the game card. */
@Composable
fun ChessMini() {
    val p = remember { Chess.parse("r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4") }
    ChessBoard(p, whiteBottom = true, last = null, onMove = null, small = true)
}
