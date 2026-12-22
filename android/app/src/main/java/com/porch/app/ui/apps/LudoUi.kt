package com.porch.app.ui.apps

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.serialization.json.JsonObject

val LudoColors = listOf(Color(0xFFE5484D), Color(0xFF30A46C), Color(0xFFFFC53D), Color(0xFF3E63DD))
val LudoColorNames = listOf("Red", "Green", "Yellow", "Blue")

/**
 * The board, with pieces that slide to their new square. [movable] are the pieces (player * 4 + k)
 * you can move now; they pulse. Tapping one calls [onPick].
 */
@Composable
fun LudoBoard(seats: List<Int>, pieces: List<Int>, movable: Set<Int>, onPick: (player: Int, piece: Int) -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(1f, 1.18f,
        infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(Color.White)) {
        val cell: Dp = maxWidth / 15
        Canvas(Modifier.fillMaxSize()) {
            val c = size.width / 15f
            fun sq(col: Int, row: Int, color: Color) = drawRect(color, Offset(col * c, row * c), Size(c, c))
            val line = Color(0xFFBDBDBD)
            // yards
            for (seat in 0..3) {
                val (x, y) = Ludo.yard(seat)
                drawRect(LudoColors[seat], Offset(x * c, y * c), Size(6 * c, 6 * c))
                drawRoundRect(Color.White, Offset((x + 1) * c, (y + 1) * c), Size(4 * c, 4 * c), androidx.compose.ui.geometry.CornerRadius(c * 0.6f))
                for (k in 0..3) drawCircle(LudoColors[seat].copy(alpha = 0.35f), c * 0.62f,
                    Offset((x + 2f + (k % 2) * 2f) * c, (y + 2f + (k / 2) * 2f) * c))
            }
            // track, home columns, start squares and stars
            Ludo.track.forEachIndexed { i, (col, row) ->
                val start = i % 13 == 0
                sq(col, row, if (start) LudoColors[i / 13].copy(alpha = 0.85f) else Color.White)
                drawRect(line, Offset(col * c, row * c), Size(c, c), style = Stroke(1f))
                if (Ludo.safe(i) && !start) {
                    val cx = (col + 0.5f) * c; val cy = (row + 0.5f) * c; val r = c * 0.32f
                    val star = Path()
                    for (p in 0 until 10) {
                        val a = Math.PI / 2 + p * Math.PI / 5
                        val rr = if (p % 2 == 0) r else r * 0.45f
                        val px = cx + (rr * kotlin.math.cos(a)).toFloat(); val py = cy - (rr * kotlin.math.sin(a)).toFloat()
                        if (p == 0) star.moveTo(px, py) else star.lineTo(px, py)
                    }
                    star.close()
                    drawPath(star, Color(0xFF9E9E9E))
                }
            }
            for (seat in 0..3) Ludo.homeColumn(seat).forEach { (col, row) ->
                sq(col, row, LudoColors[seat].copy(alpha = 0.8f)); drawRect(line, Offset(col * c, row * c), Size(c, c), style = Stroke(1f))
            }
            // the centre: four triangles pointing home
            val mid = Offset(7.5f * c, 7.5f * c)
            val corners = listOf(Offset(6 * c, 6 * c), Offset(9 * c, 6 * c), Offset(9 * c, 9 * c), Offset(6 * c, 9 * c))
            val sides = listOf(3 to 0, 0 to 1, 1 to 2, 2 to 3)        // red left, green top, yellow right, blue bottom
            sides.forEachIndexed { seat, (a, b) ->
                drawPath(Path().apply { moveTo(corners[a].x, corners[a].y); lineTo(corners[b].x, corners[b].y); lineTo(mid.x, mid.y); close() }, LudoColors[seat])
            }
        }
        // pieces: several on one square sit a little apart
        val spots = HashMap<Pair<Int, Int>, Int>()
        seats.forEachIndexed { player, seat ->
            for (k in 0..3) {
                val pos = pieces[player * 4 + k]
                val (x, y) = Ludo.spot(seat, k, pos)
                val key = (x * 10).toInt() to (y * 10).toInt()
                val n = spots.merge(key, 1, Int::plus)!! - 1
                val shift = if (pos in 0..55) n * 0.18f else 0f
                LudoPiece(seat, x + shift, y - shift, cell, movable.contains(player * 4 + k), pulse,
                    label = "${LudoColorNames[seat]} piece ${k + 1}") { onPick(player, k) }
            }
        }
    }
}

@Composable
private fun LudoPiece(seat: Int, x: Float, y: Float, cell: Dp, canMove: Boolean, pulse: Float, label: String, onTap: () -> Unit) {
    // slide to the new square
    val ax = remember { Animatable(x) }; val ay = remember { Animatable(y) }
    LaunchedEffect(x, y) {
        launch { ax.animateTo(x, tween(320, easing = FastOutSlowInEasing)) }
        ay.animateTo(y, tween(320, easing = FastOutSlowInEasing))
    }
    val size = cell * 0.78f
    Box(
        Modifier.offset(cell * ax.value - size / 2, cell * ay.value - size / 2).size(size)
            .scale(if (canMove) pulse else 1f)
            .clip(CircleShape).background(Color.White).padding(2.dp).clip(CircleShape).background(LudoColors[seat])
            .border(if (canMove) 2.dp else 0.dp, if (canMove) Color.Black else Color.Transparent, CircleShape)
            .semantics { contentDescription = label + if (canMove) ", can move" else "" }
            .then(if (canMove) Modifier.clickable(onClick = onTap) else Modifier),
    )
}

/** A dice that tumbles while rolling. */
@Composable
fun LudoDice(value: Int?, color: Color, enabled: Boolean, rolling: Boolean, onRoll: () -> Unit) {
    var shown by remember { mutableStateOf(value ?: 6) }
    LaunchedEffect(rolling, value) {
        if (rolling) while (true) { shown = (1..6).random(); delay(70) } else if (value != null) shown = value
    }
    val haptics = LocalHapticFeedback.current
    Box(
        Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)).background(if (enabled) color else Color(0xFFE0E0E0))
            .clickable(enabled = enabled) { haptics.performHapticFeedback(HapticFeedbackType.LongPress); onRoll() }
            .padding(8.dp).semantics { contentDescription = if (enabled) "Roll the dice" else "Dice: $shown" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Color.White)) {
            val r = size.width * 0.09f
            fun dot(fx: Float, fy: Float) = drawCircle(Color(0xFF222222), r, Offset(size.width * fx, size.height * fy))
            val l = 0.25f; val m = 0.5f; val h = 0.75f
            when (shown) {
                1 -> dot(m, m)
                2 -> { dot(l, l); dot(h, h) }
                3 -> { dot(l, l); dot(m, m); dot(h, h) }
                4 -> { dot(l, l); dot(h, l); dot(l, h); dot(h, h) }
                5 -> { dot(l, l); dot(h, l); dot(m, m); dot(l, h); dot(h, h) }
                else -> { dot(l, l); dot(h, l); dot(l, m); dot(h, m); dot(l, h); dot(h, h) }
            }
        }
    }
}

/** Ludo with friends: the database rolls and checks; this screen shows it and updates live. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LudoScreen(id: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit) {
    val me = AppState.me ?: return
    var g by remember { mutableStateOf<LudoGame?>(null) }
    var people by remember { mutableStateOf<Map<String, Profile>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var rolling by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun load() {
        runCatching { Repo.ludo(id) }.onSuccess { x ->
            if (x != null) {
                g = x; error = null
                if (people.keys.size < x.players.size) runCatching { Repo.profilesById(x.players) }.onSuccess { people = it }
            } else if (g == null) error = "This game isn't available."
        }.onFailure { if (g == null) error = Errors.message(it) }
    }
    var channel by remember { mutableStateOf<io.github.jan.supabase.realtime.RealtimeChannel?>(null) }
    DisposableEffect(id) {
        val ch = runCatching { Backend.client.channel("game:$id") { broadcast { receiveOwnBroadcasts = false } } }.getOrNull()
        channel = ch
        val job = ch?.let { c -> scope.launch { launch { c.broadcastFlow<JsonObject>("moved").collect { load() } }; runCatching { c.subscribe() } } }
        onDispose { job?.cancel(); channel = null; ch?.let { c -> scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } } } }
    }
    LaunchedEffect(id) {
        load()
        while (true) {
            val game = g
            val mine = game != null && game.status == "playing" && game.players.getOrNull(game.turn) == me.id
            delay(if (game?.status == "playing" && !mine) 5_000 else 30_000); load()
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
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Ludo", fontWeight = FontWeight.Bold) },
                actions = {
                    if (game?.status == "playing" && me.id !in game.outPlayers) TextButton(onClick = { leaving = true }) { Text(if (game.moves == 0) "Cancel game" else "Leave") }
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
            // who's playing, whose turn
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = Space.sm)) {
                game.players.forEachIndexed { i, p ->
                    val seat = game.seats[i]
                    val now = game.status == "playing" && game.turn == i
                    val out = p in game.outPlayers
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .background(if (now) LudoColors[seat].copy(alpha = 0.2f) else Color.Transparent)
                        .clickable { people[p]?.username?.takeIf { it.isNotBlank() }?.let(onOpenProfile) }.padding(6.dp)) {
                        Box(Modifier.border(3.dp, LudoColors[seat], CircleShape).padding(3.dp)) { Avatar(people[p]?.avatarUrl, name(p), 36.dp) }
                        Text(name(p), style = MaterialTheme.typography.labelMedium, maxLines = 1,
                            color = if (out) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (now) FontWeight.Bold else FontWeight.Normal)
                        if (out) Text("left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
            val headline = when (game.status) {
                "cancelled" -> "Game cancelled"
                "won" -> if (game.winner == me.id) "You won! 🎉" else "${name(game.winner ?: "")} won"
                else -> when {
                    myTurn && game.dice == null -> "Your turn: roll the dice"
                    myTurn -> "Move a piece (you rolled ${game.dice})"
                    else -> "${name(game.players[game.turn])}'s turn…"
                }
            }
            Text(headline, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (game.lastRoll != null && game.lastBy != null && !(myTurn && game.dice != null)) {
                val who = game.players.getOrNull(game.lastBy)?.let(::name) ?: ""
                Text("$who rolled ${game.lastRoll}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(Space.sm))
            val movable = if (myTurn && game.dice != null && !busy) Ludo.movable(game.pieces, myIndex, game.dice).map { myIndex * 4 + it }.toSet() else emptySet()
            LudoBoard(game.seats, game.pieces, movable) { player, k -> if (player == myIndex) act { Repo.ludoMove(id, k) } }
            Spacer(Modifier.height(Space.md))
            if (game.status == "playing") {
                val seatColor = LudoColors[game.seats[game.turn]]
                LudoDice(if (myTurn) game.dice ?: game.lastRoll.takeIf { game.lastBy == myIndex } else game.lastRoll, seatColor,
                    enabled = myTurn && game.dice == null && !busy, rolling = rolling) {
                    rolling = true
                    act { Repo.ludoRoll(id).also { delay(350); rolling = false } }
                    scope.launch { delay(2500); rolling = false }
                }
                // nobody stuck forever: after 12 hours the others can skip a player
                val stale = !myTurn && game.updatedAt?.let { runCatching { java.time.OffsetDateTime.parse(it).toInstant() }.getOrNull() }
                    ?.isBefore(java.time.Instant.now().minusSeconds(12 * 3600)) == true
                if (stale) TextButton(onClick = { act { Repo.ludoSkip(id) } }) { Text("Skip ${name(game.players[game.turn])} (no move for 12 hours)") }
            }
        }
    }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text(if (g?.moves == 0) "Cancel this game?" else "Leave this game?") },
        text = { Text(if (g?.moves == 0) "Nobody has moved yet." else "The others play on without you.") },
        confirmButton = { TextButton(onClick = {
            leaving = false
            scope.launch { runCatching { Repo.ludoLeave(id) }.onSuccess { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }.onFailure { AppState.toast(Errors.message(it)) } }
        }) { Text(if (g?.moves == 0) "Cancel game" else "Leave") } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Keep playing") } },
    )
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
    var sixes by rememberSaveable(players) { mutableStateOf(0) }
    var winner by rememberSaveable(players) { mutableStateOf<Int?>(null) }
    var rolling by remember { mutableStateOf(false) }
    var score by remember { mutableStateOf(prefs.getInt("ludo-w", 0) to prefs.getInt("ludo-l", 0)) }
    val scope = rememberCoroutineScope()

    fun next() { turn = (turn + 1) % players; dice = null; sixes = 0 }
    fun applyMove(k: Int) {
        val d = dice ?: return
        val r = Ludo.move(pieces, seats, turn, k, d)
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
        rolling = true; delay(450); rolling = false
        val d = (1..6).random()
        lastRoll = d
        if (d == 6 && sixes >= 2) { next(); return }
        sixes = if (d == 6) sixes + 1 else 0
        if (Ludo.movable(pieces, turn, d).isEmpty()) { delay(500); next(); return }
        dice = d
    }
    // the phone players
    LaunchedEffect(turn, dice, winner, pieces) {
        if (winner != null || turn == 0) return@LaunchedEffect
        delay(500)
        if (dice == null) roll()
        else { delay(350); Ludo.pick(pieces, seats, turn, dice!!)?.let(::applyMove) }
    }
    fun restart(n: Int) {
        players = n; prefs.edit().putInt("ludo-players", n).apply()
        pieces = List(4 * n) { -1 }; turn = 0; dice = null; lastRoll = null; sixes = 0; winner = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Ludo", fontWeight = FontWeight.Bold) },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("You ${score.first} · Phone ${score.second}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = Space.xs)) {
                listOf(2, 3, 4).forEach { n -> FilterChip(players == n, { restart(n) }, label = { Text("$n players") }) }
            }
            val whoName = { i: Int -> if (i == 0) "You" else "${LudoColorNames[seats[i]]} (phone)" }
            Text(when {
                winner == 0 -> "You won! 🎉"
                winner != null -> "${whoName(winner!!)} won"
                turn == 0 && dice == null -> "Your turn: roll the dice"
                turn == 0 -> "Move a piece (you rolled $dice)"
                else -> "${whoName(turn)} is playing…"
            }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(Space.sm))
            val movable = if (turn == 0 && dice != null && winner == null) Ludo.movable(pieces, 0, dice!!).toSet() else emptySet()
            LudoBoard(seats, pieces, movable) { player, k -> if (player == 0) applyMove(k) }
            Spacer(Modifier.height(Space.md))
            if (winner == null) LudoDice(dice ?: lastRoll, LudoColors[seats[turn]], enabled = turn == 0 && dice == null && !rolling, rolling = rolling) {
                scope.launch { roll() }
            } else Button(onClick = { restart(players) }) { Text("Play again") }
        }
    }
}
