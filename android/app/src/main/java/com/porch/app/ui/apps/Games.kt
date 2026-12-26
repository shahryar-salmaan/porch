package com.porch.app.ui.apps

import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.PorchIcons
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.porch.app.ui.components.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.porch.app.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.Backend
import com.porch.app.data.Errors
import com.porch.app.data.FriendRow
import com.porch.app.data.GameMatch
import com.porch.app.data.LudoGame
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

private val XColor = Color(0xFF3E63DD)
private val OColor = Color(0xFFE5484D)
private val FourBoard = Color(0xFF2F4FB5)
private val FourX = Color(0xFFFFC53D)

fun gameName(kind: String) = when (kind) { "tictactoe" -> "Tic-tac-toe"; "chess" -> "Chess"; "ludo" -> "Ludo"; else -> "Four in a row" }

/** Games: your games with friends, new ones, and games against the phone. */
@Composable
fun GamesScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val me = AppState.me ?: return
    var games by remember { mutableStateOf<List<GameMatch>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf<String?>(null) }     // the game kind to start with a friend
    var reload by remember { mutableStateOf(0) }
    var clearing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // gone from the list at once; back if the server says no
    fun hide(list: List<GameMatch>) {
        val before = games
        games = games?.map { g -> if (list.any { it.id == g.id }) g.copy(hiddenBy = g.hiddenBy + me.id) else g }
        scope.launch {
            runCatching { list.forEach { Repo.hideGame(it.id) } }.onFailure { games = before; AppState.toast(Errors.message(it)) }
        }
    }
    var ludo by remember { mutableStateOf<List<LudoGame>>(emptyList()) }
    var ludoPeople by remember { mutableStateOf<Map<String, com.porch.app.data.Profile>>(emptyMap()) }
    LaunchedEffect(reload) {
        launch {
            runCatching { Repo.myLudo() }.onSuccess { l ->
                ludo = l
                val ids = l.flatMap { it.players }.toSet() - ludoPeople.keys
                if (ids.isNotEmpty()) runCatching { Repo.profilesById(ids) }.onSuccess { ludoPeople = ludoPeople + it }
            }
        }
        runCatching { Repo.myGames() }.onSuccess { games = it; error = null }.onFailure { if (games == null) error = Errors.message(it) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text("Games", fontWeight = FontWeight.Bold) },
                actions = { IconButton(onClick = { reload++ }) { Icon(PorchIcons.Refresh, "Refresh") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
            if (!com.porch.app.data.ViewAs.on) item { PlayNow(onOpen) }
            item { Section("Play with a friend") }
            item {
                Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GameCard("ludo", Modifier.weight(1f)) { picking = "ludo" }
                    GameCard("chess", Modifier.weight(1f)) { picking = "chess" }
                }
            }
            item {
                Row(Modifier.padding(start = Space.lg, end = Space.lg, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GameCard("tictactoe", Modifier.weight(1f)) { picking = "tictactoe" }
                    GameCard("four", Modifier.weight(1f)) { picking = "four" }
                }
            }
            item { Section("Play against the phone") }
            item {
                Row(Modifier.padding(horizontal = Space.lg), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GameCard("ludo", Modifier.weight(1f), solo = true) { onOpen("solo:ludo") }
                    GameCard("chess", Modifier.weight(1f), solo = true) { onOpen("solo:chess") }
                }
            }
            item {
                Row(Modifier.padding(start = Space.lg, end = Space.lg, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GameCard("tictactoe", Modifier.weight(1f), solo = true) { onOpen("solo:tictactoe") }
                    GameCard("four", Modifier.weight(1f), solo = true) { onOpen("solo:four") }
                }
            }
            val list = games.orEmpty().filter { me.id !in it.hiddenBy }
            val yourTurn = list.filter { it.status == "playing" && it.turnId() == me.id }
            val theirTurn = list.filter { it.status == "playing" && it.turnId() != me.id }
            val done = list.filter { it.status != "playing" }.take(15)
            if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(Space.lg)) }
            val myLudo = ludo.filter { me.id !in it.hiddenBy }
            if (myLudo.isNotEmpty()) {
                item { Section("Ludo") }
                items(myLudo.take(15), key = { "ludo-" + it.id }) { l ->
                    LudoRow(l, me.id, ludoPeople, onRemove = if (l.status != "playing" || me.id in l.outPlayers) ({
                        ludo = ludo.map { if (it.id == l.id) it.copy(hiddenBy = it.hiddenBy + me.id) else it }
                        scope.launch { runCatching { Repo.ludoHide(l.id) }.onFailure { AppState.toast(Errors.message(it)); reload++ } }
                    }) else null) { onOpen("ludo:" + l.id) }
                }
            }
            if (yourTurn.isNotEmpty()) { item { Section("Your turn") }; items(yourTurn, key = { it.id }) { GameRow(it, me.id) { onOpen(it.id) } } }
            if (theirTurn.isNotEmpty()) { item { Section("Their turn") }; items(theirTurn, key = { it.id }) { GameRow(it, me.id) { onOpen(it.id) } } }
            if (done.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().padding(end = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Section("Finished") }
                        TextButton(onClick = { clearing = true }) { Text("Clear all") }
                    }
                }
                items(done, key = { it.id }) { g ->
                    GameRow(g, me.id, onRemove = { hide(listOf(g)) }) { onOpen(g.id) }
                }
            }
        }
    }
    picking?.let { kind ->
        PickFriend(kind, onDismiss = { picking = null }, onStarted = { id -> picking = null; onOpen(id) })
    }
    if (clearing) PorchDialog(
        onDismissRequest = { clearing = false },
        title = { Text("Clear finished games?") },
        text = { Text("They're removed from your list. Your friends keep theirs.") },
        confirmButton = { DialogConfirm(onClick = {
            clearing = false
            hide(games.orEmpty().filter { it.status != "playing" && me.id !in it.hiddenBy })
        }) { Text("Clear") } },
        dismissButton = { DialogCancel(onClick = { clearing = false }) { Text("Cancel") } },
    )
}

internal fun GameMatch.turnId() = if (turn == "x") xId else oId
private fun GameMatch.other(me: String) = if (xId == me) o else x

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.lg, bottom = Space.sm))
}

@Composable
private fun GameCard(kind: String, modifier: Modifier, solo: Boolean = false, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onClick).padding(14.dp),
    ) {
        MiniBoard(kind)
        Spacer(Modifier.height(10.dp))
        Text(gameName(kind), fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (solo) Icon(PorchIcons.Bot, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if (solo) " vs phone" else if (kind == "ludo") "2–4 friends" else "Challenge a friend", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A tiny picture of the game for its card. */
@Composable
internal fun MiniBoard(kind: String) {
    if (kind == "chess") { Box(Modifier.size(56.dp)) { ChessMini() }; return }
    if (kind == "ludo") {
        Box(Modifier.size(56.dp)) {
            LudoBoard(listOf(0, 1, 2, 3), listOf(-1, -1, 0, 3) + listOf(-1, -1, -1, 9) + listOf(5, -1, -1, -1) + listOf(-1, 20, -1, -1), emptySet()) { _, _ -> }
        }
        return
    }
    val sample = if (kind == "tictactoe") "x.o.x..ox" else ".".repeat(21) + "...x..." + "..ox..." + ".oxxo.."
    Box(Modifier.size(56.dp)) { Board(kind, sample, onMove = null, small = true) }
}

@Composable
private fun GameRow(g: GameMatch, me: String, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    val other = g.other(me)
    val status = when (g.status) {
        "playing" -> if (g.turnId() == me) "Your move" else "Waiting for ${other?.displayName ?: "them"}"
        "draw" -> "Draw"
        "cancelled" -> "Cancelled"
        else -> if (g.winner == me) (if (g.status == "resigned") "You won (they gave up)" else "You won 🎉") else
            if (g.status == "resigned") "You gave up" else "${other?.displayName ?: "They"} won"
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(other?.avatarUrl, other?.displayName ?: "", 44.dp)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text("${gameName(g.kind)} with ${other?.displayName ?: "a friend"}", fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(status, style = MaterialTheme.typography.bodySmall,
                color = if (g.status == "playing" && g.turnId() == me) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(PorchIcons.Close, "Remove from list", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun LudoRow(l: LudoGame, me: String, people: Map<String, com.porch.app.data.Profile>, onRemove: (() -> Unit)?, onClick: () -> Unit) {
    val others = l.players.filter { it != me }.map { people[it]?.displayName ?: "a friend" }
    val turnName = l.players.getOrNull(l.turn)?.let { if (it == me) null else people[it]?.displayName ?: "them" }
    val status = when (l.status) {
        "cancelled" -> "Cancelled"
        "won" -> if (l.winner == me) "You won 🎉" else "${people[l.winner]?.displayName ?: "They"} won"
        else -> if (me in l.outPlayers) "You left" else if (turnName == null) "Your turn" else "Waiting for $turnName"
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(LudoColors[l.seats[l.players.indexOf(me).coerceAtLeast(0)]]), contentAlignment = Alignment.Center) {
            Text("🎲", fontSize = 20.sp)
        }
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text("Ludo with ${others.joinToString(", ")}", fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(status, style = MaterialTheme.typography.bodySmall,
                color = if (l.status == "playing" && turnName == null && me !in l.outPlayers) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(PorchIcons.Close, "Remove from list", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun PickFriend(kind: String, only: Set<String>? = null, onDismiss: () -> Unit, onStarted: (String) -> Unit) {
    val rows by com.porch.app.ui.components.rememberFriendRows()
    val friends = remember(rows, only) { rows?.filter { it.relation == "friends" && !it.isBot && (only == null || it.id in only) } }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    val multi = kind == "ludo"
    var chosen by remember { mutableStateOf(listOf<String>()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("${gameName(kind)}: who do you want to play?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Space.lg))
        Text(if (multi) "Pick 1 to 3 friends. They each get a message. You go first." else "They get a message in your chat. You go first.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg, vertical = 4.dp))
        OutlinedTextField(query, { query = it.take(40) }, Modifier.fillMaxWidth().padding(horizontal = Space.lg, vertical = Space.xs),
            singleLine = true, placeholder = { Text("Search your friends") }, leadingIcon = { Icon(PorchIcons.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(PorchIcons.Close, "Clear") } },
            shape = RoundedCornerShape(24.dp))
        LazyColumn(Modifier.fillMaxWidth().height(440.dp)) {
            val q = query.trim().lowercase().removePrefix("@")
            val list = friends?.let { all ->
                if (q.isEmpty()) all.sortedBy { it.displayName.lowercase() }
                else all.filter { it.displayName.lowercase().split(' ').any { w -> w.startsWith(q) } || it.username.lowercase().startsWith(q) } +
                    all.filter { f -> (q in f.displayName.lowercase() || q in f.username.lowercase()) && !(f.displayName.lowercase().split(' ').any { w -> w.startsWith(q) } || f.username.lowercase().startsWith(q)) }
            }
            if (list == null) item { Text("Loading…", Modifier.padding(Space.lg)) }
            else if (friends.isNullOrEmpty()) item { Text(if (only != null) "None of your friends are in this group yet." else "Add some friends first, then challenge them here.", Modifier.padding(Space.lg)) }
            else if (list.isEmpty()) item { Text("No friend matches \"$query\".", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else items(list, key = { it.id }) { f ->
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy) {
                    if (multi) {
                        chosen = if (f.id in chosen) chosen - f.id else if (chosen.size < 3) chosen + f.id else { AppState.toast("Ludo is for up to 4 players."); chosen }
                        return@clickable
                    }
                    busy = true
                    scope.launch {
                        runCatching { Repo.startGame(f.id, kind) }.onSuccess(onStarted).onFailure { AppState.toast(Errors.message(it)) }
                        busy = false
                    }
                }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(f.avatarUrl, f.displayName, 40.dp, id = f.id)
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text(f.displayName, fontWeight = FontWeight.Medium)
                        if (f.username.isNotBlank()) Text("@${f.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (multi) com.porch.app.ui.components.PickMark(f.id in chosen)
                }
            }
        }
        if (multi) Button(
            enabled = chosen.isNotEmpty() && !busy,
            onClick = {
                busy = true
                scope.launch {
                    runCatching { Repo.ludoStart(chosen) }.onSuccess { onStarted("ludo:$it") }.onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth().padding(Space.lg),
        ) { Text(if (chosen.isEmpty()) "Pick your friends" else "Start Ludo with ${chosen.size + 1} players") }
    }
}

/**
 * "Play a game" from a chat: pick one and it starts with the person you're writing with (they get an
 * invitation in the chat). In a group you pick which friends to play with.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatGameSheet(group: Boolean, people: List<String>, name: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var picking by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun open(id: String) {
        onDismiss()
        com.porch.app.ui.PendingLink.open(context, android.net.Uri.parse("porch://game/${id.removePrefix("ludo:")}"))
    }
    picking?.let { kind -> PickFriend(kind, people.toSet(), onDismiss = onDismiss, onStarted = ::open); return }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ChatGames(if (group) "Then pick your friends in this group." else "You go first. $name gets an invitation in this chat.", enabled = !busy) { kind ->
            val friend = people.firstOrNull()
            if (group || friend == null) { picking = kind; return@ChatGames }
            busy = true
            scope.launch {
                runCatching { if (kind == "ludo") Repo.ludoStart(listOf(friend)) else Repo.startGame(friend, kind) }
                    .onSuccess(::open).onFailure { AppState.toast(Errors.message(it)) }
                busy = false
            }
        }
    }
}

@Composable
internal fun ChatGames(line: String, enabled: Boolean, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.lg)) {
        Text("Play a game", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp, bottom = Space.md))
        listOf(listOf("ludo", "chess"), listOf("tictactoe", "four")).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { kind ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .clickable(enabled = enabled) { onPick(kind) }.padding(14.dp),
                    ) {
                        MiniBoard(kind)
                        Text(gameName(kind), fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
        }
    }
}

/** One game: with a friend (updates live), or against the phone ("solo:<kind>"). */
@Composable
fun GameScreen(id: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenGame: (String) -> Unit = {}) = WithGameSounds { OneGame(id, onBack, onOpenProfile, onOpenGame) }

@Composable
private fun OneGame(id: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenGame: (String) -> Unit) {
    if (id.startsWith("find:")) {
        QuickMatch(id.removePrefix("find:"), onBack) { found, back -> OneGame(found, back, onOpenProfile, onOpenGame) }
        return
    }
    if (id == "solo:chess") { SoloChess(onBack); return }
    if (id == "solo:ludo") { SoloLudo(onBack); return }
    if (id.startsWith("ludo:")) { LudoScreen(id.removePrefix("ludo:"), onBack, onOpenProfile, onOpenGame); return }
    if (id.startsWith("solo:")) { SoloGame(id.removePrefix("solo:"), onBack); return }
    val me = AppState.me ?: return
    var g by remember { mutableStateOf<GameMatch?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var resigning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var chatting by remember { mutableStateOf<String?>(null) }
    var isLudo by remember { mutableStateOf(false) }
    suspend fun load() {
        runCatching { Repo.game(id) }.onSuccess {
            if (it != null) { g = it; error = null }
            // an invitation link can be to a Ludo game too
            else if (g == null && runCatching { Repo.ludo(id) }.getOrNull() != null) isLudo = true
            else if (g == null) error = "This game isn't available."
        }.onFailure { if (g == null) error = Errors.message(it) }
    }

    // a tiny "I moved" signal to the other player (no game data goes through it), and a slow check in case it's missed
    var channel by remember { mutableStateOf<io.github.jan.supabase.realtime.RealtimeChannel?>(null) }
    DisposableEffect(id) {
        val ch = if (com.porch.app.data.ViewAs.on) null else runCatching { Backend.client.channel("game:$id") { broadcast { receiveOwnBroadcasts = false } } }.getOrNull()
        channel = ch
        val job = ch?.let { c ->
            scope.launch {
                launch { c.broadcastFlow<JsonObject>("moved").collect { load() } }
                runCatching { c.subscribe() }
            }
        }
        onDispose {
            job?.cancel(); channel = null
            ch?.let { c -> scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } } }
        }
    }
    LaunchedEffect(id) {
        load()
        while (true) { delay(if (g?.status == "playing" && g?.turnId() != me.id) 8_000 else 30_000); load() }
    }

    if (isLudo) { LudoScreen(id, onBack, onOpenProfile, onOpenGame); return }
    val game = g
    val other = game?.other(me.id)
    if (game != null) {
        if (game.kind != "chess") BoardSounds(game.kind, game.board)
        GameEndSounds(when (game.status) { "playing", "cancelled" -> null; "draw" -> GameSound.Draw; else -> if (game.winner == me.id) GameSound.Win else GameSound.Lose },
            myTurn = if (game.status == "playing") game.turnId() == me.id else null)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text(game?.let { gameName(it.kind) } ?: "Game", fontWeight = FontWeight.Bold) },
                actions = {
                    if (game != null && !game.quick && !com.porch.app.data.ViewAs.on) GameChatButton { chatting = other?.id }
                    GameSoundButton()
                    if (game?.status == "playing") TextButton(onClick = { resigning = true }) { Text(if (game.moves == 0) "Cancel game" else "Give up") }
                    else if (game != null) TextButton(onClick = {
                        scope.launch { runCatching { Repo.hideGame(id) }.onSuccess { AppState.toast("Removed from your games"); onBack() }.onFailure { AppState.toast(Errors.message(it)) } }
                    }) { Text("Remove") }
                },
            )
        },
    ) { pad ->
        // Every line over the board keeps its height, so the board never jumps while you play.
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
            if (game == null) { Text(error ?: "Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Space.lg)); return@Column }
            val mine = if (game.xId == me.id) 'x' else 'o'
            val them = other?.displayName ?: "Your friend"
            val myMove = game.status == "playing" && game.turnId() == me.id
            val headline = when (game.status) {
                "playing" -> if (myMove) "Your move" else "$them's move"
                "draw" -> "It's a draw"
                "cancelled" -> "Game cancelled"
                "resigned" -> if (game.winner == me.id) "You won, $them gave up 🎉" else "You gave up"
                else -> if (game.winner == me.id) "You won! 🎉" else "$them won"
            }
            val chessPos = if (game.kind == "chess") remember(game.board) { runCatching { Chess.parse(game.board) }.getOrNull() } else null
            val canMove = myMove && !sending
            if (chessPos != null) {
                val status = if (game.status == "resigned" || game.status == "cancelled") null else chessStatus(chessPos, them, mine == 'x')
                ChessTable(
                    chessPos, mine == 'x', ChessSeat(me.active.displayName.ifBlank { "You" }, me.active.avatarUrl),
                    ChessSeat(them, other?.avatarUrl, onClick = other?.let { o -> { onOpenProfile(o.id) } }), game.history.split(' ').lastOrNull()?.let(::uciSquares),
                    headline = status ?: headline, alert = status != null && game.status == "playing", playing = game.status == "playing", otherNote = null,
                    onMove = if (!canMove) null else { m ->
                        val after = Chess.play(chessPos, m)
                        val before = game
                        g = game.copy(board = after.fen(), turn = if (mine == 'x') "o" else "x", history = (game.history + " " + m.uci()).trim())
                        sending = true
                        scope.launch {
                            runCatching { Repo.chessMove(id, m.uci(), after.fen(), Chess.result(after)) }
                                .onSuccess { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                                .onFailure { g = before; AppState.toast(Errors.message(it)) }
                            sending = false
                        }
                    },
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(56.dp).clip(RoundedCornerShape(12.dp)).clickable { other?.let { onOpenProfile(it.id) } }.padding(horizontal = Space.sm)) {
                    Avatar(other?.avatarUrl, them, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("You vs $them", fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(10.dp))
                    Text("You are", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Piece(game.kind, mine, Modifier.size(20.dp))
                }
                GameHeadline(headline, null)
                Spacer(Modifier.height(Space.sm))
            }
            if (game.kind != "chess") Board(game.kind, game.board, last = game.lastCell, win = GameLogic.winLine(game.kind, game.board), onMove = if (!canMove) null else { cell ->
                val after = GameLogic.play(game.kind, game.board, cell, mine) ?: return@Board
                // show it at once, then let the database check it
                val before = game
                g = game.copy(board = after, turn = if (mine == 'x') "o" else "x", lastCell = GameLogic.landing(game.kind, game.board, cell))
                sending = true
                scope.launch {
                    runCatching { Repo.gameMove(id, cell) }
                        .onSuccess { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                        .onFailure { g = before; AppState.toast(Errors.message(it)) }
                    sending = false
                }
            })
            CoinMatchLine(id, game.coins, game.coinsState, game.coinsBy, game.winner, me.id, them,
                can = game.kind != "chess" && game.status == "playing" && game.moves == 0 && !com.porch.app.data.ViewAs.on, theirTurn = !myMove, updatedAt = game.updatedAt, quick = game.quick) {
                    scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                }
            if (game.quick) {
                QuickTalk(id, game.said, me.id, other, theirTurn = !myMove, playing = game.status == "playing" && game.coinsState != "on", updatedAt = game.updatedAt) {
                    scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                }
                if (game.status != "playing") AfterQuickMatch(game.kind, other, onOpenProfile, onOpenGame)
            } else if (game.status != "playing") {
                Spacer(Modifier.height(Space.lg))
                // if your friend already started the next game, "Play again" opens theirs (the database makes sure)
                var rematch by remember(game.id) { mutableStateOf(false) }
                LaunchedEffect(game.id, game.status) {
                    while (true) {
                        rematch = runCatching { Repo.myGames().any { it.status == "playing" && it.kind == game.kind && it.id != game.id && it.other(me.id)?.id == other?.id } }.getOrDefault(false)
                        delay(10_000)
                    }
                }
                if (rematch) Text("${other?.displayName ?: "Your friend"} started a new game", color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = Space.sm))
                var starting by remember { mutableStateOf(false) }
                Button(enabled = !starting, onClick = {
                    val friend = other?.id ?: return@Button
                    starting = true
                    scope.launch { runCatching { Repo.startGame(friend, game.kind) }.onSuccess(onOpenGame).onFailure { AppState.toast(Errors.message(it)) }; starting = false }
                }) { Text(if (rematch) "Join the new game" else "Play again") }
            }
        }
    }
    ChatOverGame(chatting, { chatting = null }, onOpenProfile)
    if (resigning) PorchDialog(
        onDismissRequest = { resigning = false },
        title = { Text(if (g?.moves == 0) "Cancel this game?" else "Give up?") },
        text = { Text(if (g?.moves == 0) "Nobody has moved yet, so nobody wins or loses." else "${other?.displayName ?: "Your friend"} wins this game${if (g?.coinsState == "on") " and the coins" else ""}.") },
        confirmButton = { DialogConfirm(onClick = {
            resigning = false
            scope.launch { runCatching { Repo.resignGame(id) }.onSuccess { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }.onFailure { AppState.toast(Errors.message(it)) } }
        }) { Text(if (g?.moves == 0) "Cancel game" else "Give up") } },
        dismissButton = { DialogCancel(onClick = { resigning = false }) { Text("Keep playing") } },
    )
}

/** Against the phone; nothing is saved. Your wins are counted on this phone. */
@Composable
private fun SoloGame(kind: String, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("games", android.content.Context.MODE_PRIVATE) }
    var board by rememberSaveable { mutableStateOf(GameLogic.empty(kind)) }
    var youFirst by rememberSaveable { mutableStateOf(true) }
    var last by rememberSaveable { mutableStateOf<Int?>(null) }
    var score by remember { mutableStateOf(Triple(prefs.getInt("$kind-w", 0), prefs.getInt("$kind-l", 0), prefs.getInt("$kind-d", 0))) }
    val you = if (youFirst) 'x' else 'o'
    val phone = if (youFirst) 'o' else 'x'
    val result = GameLogic.result(kind, board)
    val xs = board.count { it == 'x' }; val os = board.count { it == 'o' }
    val turn = if (xs == os) 'x' else 'o'

    BoardSounds(kind, board)
    GameEndSounds(when (result) { null -> null; "draw" -> GameSound.Draw; you.toString() -> GameSound.Win; else -> GameSound.Lose })
    // the phone's turn, after a short pause so it feels like a move
    LaunchedEffect(board, youFirst) {
        if (result == null && turn == phone) {
            delay(450)
            val m = GameLogic.computerMove(kind, board, phone)
            last = GameLogic.landing(kind, board, m)
            board = GameLogic.play(kind, board, m, phone) ?: board
        }
    }
    LaunchedEffect(result) {
        if (result != null) {
            val key = when (result) { you.toString() -> "$kind-w"; phone.toString() -> "$kind-l"; else -> "$kind-d" }
            prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
            score = Triple(prefs.getInt("$kind-w", 0), prefs.getInt("$kind-l", 0), prefs.getInt("$kind-d", 0))
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { Text(gameName(kind), fontWeight = FontWeight.Bold) },
                actions = { GameSoundButton() },
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("You ${score.first}  ·  Phone ${score.second}  ·  Draws ${score.third}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            GameHeadline(when (result) {
                null -> if (turn == you) "Your move" else "Phone's move"
                "draw" -> "It's a draw"
                you.toString() -> "You won! 🎉"
                else -> "The phone won"
            }, null)
            Spacer(Modifier.height(Space.sm))
            Board(kind, board, last = last, win = GameLogic.winLine(kind, board), onMove = if (result != null || turn != you) null else { m ->
                GameLogic.play(kind, board, m, you)?.let { last = GameLogic.landing(kind, board, m); board = it }
            })
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(youFirst, { if (board.all { it == '.' } || result != null) { youFirst = true; board = GameLogic.empty(kind); last = null } }, { Text("You start") })
                FilterChip(!youFirst, { if (board.all { it == '.' } || result != null) { youFirst = false; board = GameLogic.empty(kind); last = null } }, { Text("Phone starts") })
            }
            if (result != null || board.any { it != '.' }) OutlinedButton(onClick = { board = GameLogic.empty(kind); last = null }, modifier = Modifier.padding(top = Space.sm)) {
                Text(if (result != null) "Play again" else "Start over")
            }
        }
    }
}

@Composable
private fun Piece(kind: String, p: Char, modifier: Modifier) {
    if (kind == "tictactoe") Text(if (p == 'x') "✕" else "◯", color = if (p == 'x') XColor else OColor, fontWeight = FontWeight.Bold, fontSize = 16.sp,
        modifier = modifier.semantics { contentDescription = "You are ${if (p == 'x') "crosses" else "noughts"}" }, textAlign = TextAlign.Center)
    else Box(modifier.clip(CircleShape).background(if (p == 'x') FourX else OColor).semantics { contentDescription = "You are ${if (p == 'x') "yellow" else "red"}" })
}

/** The board. onMove gets a square (tic-tac-toe) or a column (four in a row); null means you can't move now. */
@Composable
private fun Board(kind: String, board: String, onMove: ((Int) -> Unit)?, last: Int? = null, win: List<Int>? = null, small: Boolean = false) {
    if (kind == "tictactoe") {
        Column(Modifier.fillMaxWidth(if (small) 1f else 0.85f).aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(if (small) 2.dp else 8.dp)) {
            for (r in 0 until 3) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(if (small) 2.dp else 8.dp)) {
                for (c in 0 until 3) {
                    val i = r * 3 + c
                    val ch = board[i]
                    val lit = win?.contains(i) == true
                    val bg by animateColorAsState(if (lit) (if (ch == 'x') XColor else OColor).copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh, label = "cell")
                    Box(
                        Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(if (small) 4.dp else 16.dp)).background(bg)
                            // a picture of the board takes no taps: they belong to the card it stands on
                            .then(if (onMove == null) Modifier else Modifier.clickable(enabled = ch == '.', onClickLabel = "Play row ${r + 1}, column ${c + 1}") { onMove(i) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ch != '.') Text(if (ch == 'x') "✕" else "◯", color = if (ch == 'x') XColor else OColor, fontWeight = FontWeight.Bold,
                            fontSize = if (small) 11.sp else 52.sp)
                    }
                }
            }
        }
    } else {
        Column(
            Modifier.fillMaxWidth().aspectRatio(7f / 6f).clip(RoundedCornerShape(if (small) 6.dp else 18.dp)).background(FourBoard).padding(if (small) 2.dp else 6.dp),
        ) {
            for (r in 0 until 6) Row(Modifier.weight(1f)) {
                for (c in 0 until 7) {
                    val i = r * 7 + c
                    val ch = board[i]
                    val lit = win?.contains(i) == true
                    Box(
                        Modifier.weight(1f).fillMaxSize().then(if (onMove == null) Modifier else Modifier.clickable(onClickLabel = "Drop in column ${c + 1}") { onMove(c) }),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier.fillMaxSize().padding(if (small) 0.5.dp else 3.dp).clip(CircleShape)
                                .background(when (ch) { 'x' -> FourX; 'o' -> OColor; else -> MaterialTheme.colorScheme.surface })
                                .then(if (lit || (i == last && !small)) Modifier.border(if (lit) 3.dp else 2.dp, Color.White, CircleShape) else Modifier),
                        )
                    }
                }
            }
        }
    }
}
