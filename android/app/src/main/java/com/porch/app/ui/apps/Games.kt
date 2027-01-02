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

fun gameName(kind: String) = when (kind) { "tictactoe" -> "Tic-tac-toe"; "chess" -> "Chess"; "ludo" -> "Ludo"; "snakes" -> "Snakes and ladders"; "cards" -> "Last card"; else -> "Four in a row" }
/** The games that live in table_games (update 200). */
internal fun isTable(kind: String) = kind == "snakes" || kind == "cards"
/** Where the screen of a game is found. */
internal fun gameAddress(kind: String, id: String) = when { kind == "ludo" -> "ludo:$id"; isTable(kind) -> "table:$id"; else -> id }
/** Starts a game with friends and says where to open it. */
internal suspend fun startWith(kind: String, friends: List<String>): String = when { isTable(kind) -> "table:" + Repo.tableStart(kind, friends); kind == "ludo" -> "ludo:" + Repo.ludoStart(friends); else -> Repo.startGame(friends.first(), kind) }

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
    var choosing by remember { mutableStateOf<String?>(null) }    // the game that was tapped: how to play it?
    var ludo by remember { mutableStateOf<List<LudoGame>>(emptyList()) }
    fun hideLudo(list: List<LudoGame>) {
        ludo = ludo.map { l -> if (list.any { it.id == l.id }) l.copy(hiddenBy = l.hiddenBy + me.id) else l }
        scope.launch { runCatching { list.forEach { Repo.ludoHide(it.id) } }.onFailure { AppState.toast(Errors.message(it)); reload++ } }
    }
    var tables by remember { mutableStateOf<List<com.porch.app.data.TableGame>>(emptyList()) }
    fun hideTables(list: List<com.porch.app.data.TableGame>) {
        tables = tables.map { l -> if (list.any { it.id == l.id }) l.copy(hiddenBy = l.hiddenBy + me.id) else l }
        scope.launch { runCatching { list.forEach { Repo.tableHide(it.id) } }.onFailure { AppState.toast(Errors.message(it)); reload++ } }
    }
    var ludoPeople by remember { mutableStateOf<Map<String, com.porch.app.data.Profile>>(emptyMap()) }
    LaunchedEffect(reload) {
        launch {
            val (l, t) = com.porch.app.data.together({ runCatching { Repo.myLudo() }.getOrNull() }, { runCatching { Repo.myTables() }.getOrNull() })
            if (l != null) ludo = l
            if (t != null) tables = t
            val ids = (ludo.flatMap { it.players } + tables.flatMap { it.players }).toSet() - ludoPeople.keys
            if (ids.isNotEmpty()) runCatching { Repo.profilesById(ids) }.onSuccess { ludoPeople = ludoPeople + it }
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
            val (going, done) = running(me.id, games.orEmpty(), ludo, tables)
            fun lines(l: List<Running>) = l.map { r -> r.id to (r.game?.asLine(me.id) ?: r.ludo?.asLine(me.id, ludoPeople) ?: r.table!!.asLine(me.id, ludoPeople)) }
            // what waits for you comes first
            going[0].second.let { if (it.isNotEmpty()) item { GameList(going[0].first, lines(it), onOpen = onOpen) } }
            item { GameTiles { choosing = it } }
            if (!com.porch.app.data.ViewAs.on) item { CoinMatchDoor { onOpen(COINS_PAGE) } }
            if (error != null) item { Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(Space.lg)) }
            going[1].second.let { if (it.isNotEmpty()) item { GameList(going[1].first, lines(it), onOpen = onOpen) } }
            if (done.isNotEmpty()) item {
                GameList("Finished", lines(done.take(30)), onClear = { clearing = true }, onOpen = onOpen, onRemove = { id ->
                    done.firstOrNull { it.id == id }?.let { r -> r.game?.let { hide(listOf(it)) } ?: r.ludo?.let { hideLudo(listOf(it)) } ?: r.table?.let { hideTables(listOf(it)) } }
                })
            }
        }
    }
    choosing?.let { kind -> HowToPlay(kind, onDismiss = { choosing = null }, onFriend = { picking = kind }, onOpen = onOpen) }
    picking?.let { kind ->
        PickFriend(kind, onDismiss = { picking = null }, onStarted = { id -> picking = null; onOpen(id) })
    }
    if (clearing) PorchDialog(
        onDismissRequest = { clearing = false },
        title = { Text("Clear finished games?") },
        text = { Text("They're removed from your list. Your friends keep theirs.") },
        confirmButton = { DialogConfirm(onClick = {
            clearing = false
            val over = running(me.id, games.orEmpty(), ludo, tables).second
            over.mapNotNull { it.game }.let { if (it.isNotEmpty()) hide(it) }
            over.mapNotNull { it.ludo }.let { if (it.isNotEmpty()) hideLudo(it) }
            over.mapNotNull { it.table }.let { if (it.isNotEmpty()) hideTables(it) }
        }) { Text("Clear") } },
        dismissButton = { DialogCancel(onClick = { clearing = false }) { Text("Cancel") } },
    )
}

/** One game in the list, Ludo or another. */
internal class Running(val id: String, val at: String?, val game: GameMatch? = null, val ludo: LudoGame? = null, val table: com.porch.app.data.TableGame? = null)
/** Your games: those going on (your turn, their turn), and the finished ones, the newest first. */
internal fun running(me: String, games: List<GameMatch>, ludo: List<LudoGame>, tables: List<com.porch.app.data.TableGame> = emptyList()): Pair<List<Pair<String, List<Running>>>, List<Running>> {
    val g = games.filter { me !in it.hiddenBy }; val l = ludo.filter { me !in it.hiddenBy }
    val t = tables.filter { me !in it.hiddenBy }
    fun com.porch.app.data.TableGame.on() = status == "playing" && me !in outPlayers
    fun LudoGame.on() = status == "playing" && me !in outPlayers
    fun all(a: List<GameMatch>, b: List<LudoGame>, c: List<com.porch.app.data.TableGame>) = (a.map { Running(it.id, it.updatedAt, game = it) } + b.map { Running("ludo:" + it.id, it.updatedAt, ludo = it) } + c.map { Running("table:" + it.id, it.updatedAt, table = it) }).sortedByDescending { it.at }
    return listOf(
        "Your turn" to all(g.filter { it.status == "playing" && it.turnId() == me }, l.filter { it.on() && it.players.getOrNull(it.turn) == me }, t.filter { it.on() && it.players.getOrNull(it.turn) == me }),
        "Their turn" to all(g.filter { it.status == "playing" && it.turnId() != me }, l.filter { it.on() && it.players.getOrNull(it.turn) != me }, t.filter { it.on() && it.players.getOrNull(it.turn) != me }),
    ) to all(g.filter { it.status != "playing" }, l.filter { !it.on() }, t.filter { !it.on() })
}

internal fun GameMatch.turnId() = if (turn == "x") xId else oId
internal fun GameMatch.other(me: String) = if (xId == me) o else x

@Composable
internal fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = Space.lg, end = Space.lg, top = Space.lg, bottom = Space.sm))
}

/** A tiny picture of the game for its card. */
@Composable
internal fun MiniBoard(kind: String, size: androidx.compose.ui.unit.Dp = 56.dp) {
    if (kind == "chess") { Box(Modifier.size(size)) { ChessMini() }; return }
    if (isTable(kind)) { GameArt(kind, Modifier.size(size).clip(RoundedCornerShape(size / 5))); return }
    if (kind == "ludo") {
        Box(Modifier.size(size)) {
            LudoBoard(listOf(0, 1, 2, 3), listOf(-1, -1, 0, 3) + listOf(-1, -1, -1, 9) + listOf(5, -1, -1, -1) + listOf(-1, 20, -1, -1), emptySet()) { _, _ -> }
        }
        return
    }
    val sample = if (kind == "tictactoe") "x.o.x..ox" else ".".repeat(21) + "...x..." + "..ox..." + ".oxxo.."
    Box(Modifier.size(size)) { Board(kind, sample, onMove = null, small = true) }
}

@Composable
internal fun PickFriend(kind: String, only: Set<String>? = null, coins: Boolean = false, onDismiss: () -> Unit, onStarted: (String) -> Unit) {
    val rows by com.porch.app.ui.components.rememberFriendRows()
    val friends = remember(rows, only) { rows?.filter { it.relation == "friends" && !it.isBot && (only == null || it.id in only) } }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    val multi = (kind == "ludo" || isTable(kind)) && !coins   // a Coin match is between two
    var chosen by remember { mutableStateOf(listOf<String>()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("${gameName(kind)}: who do you want to play?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = Space.lg))
        Text(if (multi) "Pick 1 to 3 friends. They each get a message. You go first." else if (coins) "They get a message in your chat. Next you two agree on the coins."
            else "They get a message in your chat. You go first.", style = MaterialTheme.typography.bodySmall,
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
            if (list == null) item { com.porch.app.ui.settings.ListLoading(5) }
            else if (friends.isNullOrEmpty()) item { Text(if (only != null) "None of your friends are in this group yet." else "Add some friends first, then challenge them here.", Modifier.padding(Space.lg)) }
            else if (list.isEmpty()) item { Text("No friend matches \"$query\".", Modifier.padding(Space.lg), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            else items(list, key = { it.id }) { f ->
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy) {
                    if (multi) {
                        chosen = if (f.id in chosen) chosen - f.id else if (chosen.size < 3) chosen + f.id else { AppState.toast("${gameName(kind)} is for up to 4 players."); chosen }
                        return@clickable
                    }
                    busy = true
                    scope.launch {
                        runCatching {
                            startWith(kind, listOf(f.id)).also { if (coins) AskCoins.game = it.substringAfter(':') }
                        }.onSuccess(onStarted).onFailure { AppState.toast(Errors.message(it)) }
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
                    runCatching { startWith(kind, chosen) }.onSuccess(onStarted).onFailure { AppState.toast(Errors.message(it)) }
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth().padding(Space.lg),
        ) { Text(if (chosen.isEmpty()) "Pick your friends" else "Start with ${chosen.size + 1} players") }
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
        com.porch.app.ui.PendingLink.open(context, android.net.Uri.parse("porch://game/${id.removePrefix("ludo:").removePrefix("table:")}"))
    }
    picking?.let { kind -> PickFriend(kind, people.toSet(), onDismiss = onDismiss, onStarted = ::open); return }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ChatGames(if (group) "Then pick your friends in this group." else "You go first. $name gets an invitation in this chat.", enabled = !busy) { kind ->
            val friend = people.firstOrNull()
            if (group || friend == null) { picking = kind; return@ChatGames }
            busy = true
            scope.launch {
                runCatching { startWith(kind, listOf(friend)) }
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
        listOf(listOf("ludo", "chess"), listOf("snakes", "cards"), listOf("tictactoe", "four")).forEach { pair ->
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
        val (kind, most) = id.removePrefix("find:").split(':').let { it[0] to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        QuickMatch(kind, most, onBack) { found, back -> OneGame(found, back, onOpenProfile, onOpenGame) }
        return
    }
    if (isCoinsPage(id)) { CoinMatchScreen(id.substringAfter(':', "ludo"), onBack, onOpenGame); return }
    if (id == "solo:chess") { SoloChess(onBack); return }
    if (id == "solo:ludo") { SoloLudo(onBack); return }
    if (id.startsWith("ludo:")) { LudoScreen(id.removePrefix("ludo:"), onBack, onOpenProfile, onOpenGame); return }
    if (id.startsWith("table:")) { TableScreen(id.removePrefix("table:"), onBack, onOpenProfile, onOpenGame); return }
    if (id.startsWith("solo:") && isTable(id.removePrefix("solo:"))) { SoloTable(id.removePrefix("solo:"), onBack); return }
    if (id.startsWith("solo:")) { SoloGame(id.removePrefix("solo:"), onBack); return }
    val me = AppState.me ?: return
    var g by remember { mutableStateOf<GameMatch?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var resigning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var chatting by remember { mutableStateOf<String?>(null) }
    var isLudo by remember { mutableStateOf(false) }; var onTable by remember { mutableStateOf(false) }
    suspend fun load() {
        runCatching { Repo.game(id) }.onSuccess {
            if (it != null) { g = it; error = null }
            // an invitation link can be to a Ludo game too
            else if (g == null && runCatching { Repo.ludo(id) }.getOrNull() != null) isLudo = true
            else if (g == null && runCatching { Repo.tableLook(id) }.getOrNull() != null) onTable = true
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
    if (onTable) { TableScreen(id, onBack, onOpenProfile, onOpenGame); return }
    val game = g
    val other = game?.other(me.id)
    if (game != null) {
        if (game.kind != "chess") BoardSounds(game.kind, game.board)
        GameEndSounds(when (game.status) { "playing", "cancelled" -> null; "draw" -> GameSound.Draw; else -> if (game.winner == me.id) GameSound.Win else GameSound.Lose },
            myTurn = if (game.status == "playing") game.turnId() == me.id else null, wait = if (game.kind == "chess") 500 else 750)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } },
                title = { GameTitle(game?.let { gameName(it.kind) } ?: "Game") },
                actions = {
                    if (game != null && !game.quick && !com.porch.app.data.ViewAs.on) GameChatButton { chatting = other?.id }
                    GameSoundButton()
                    if (game?.status == "playing") TextButton(onClick = { resigning = true }) { Text(if (game.moves == 0) "Cancel" else "Give up", maxLines = 1, softWrap = false) }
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
                "playing" -> if (coinsOpen(game.coins, game.coinsState, game.moves > 0)) "First agree on the coins" else if (myMove) "Your move" else "$them's move"
                "draw" -> "It's a draw"
                "cancelled" -> "Game cancelled"
                "resigned" -> if (game.winner == me.id) "You won, $them gave up 🎉" else "You gave up"
                else -> if (game.winner == me.id) "You won! 🎉" else "$them won"
            }
            val chessPos = if (game.kind == "chess") remember(game.board) { runCatching { Chess.parse(game.board) }.getOrNull() } else null
            val asked = coinsOpen(game.coins, game.coinsState, game.moves > 0)
            val canMove = myMove && !sending && !asked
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
                can = game.status == "playing" && game.moves == 0 && !com.porch.app.data.ViewAs.on, theirTurn = !myMove, updatedAt = game.updatedAt, quick = game.quick) {
                    scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                }
            if (game.quick) {
                QuickTalk(id, game.said, me.id, other, theirTurn = !myMove, playing = game.status == "playing" && game.coinsState != "on", updatedAt = game.updatedAt) {
                    scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) }; load() }
                }
                if (game.status != "playing") AfterQuickMatch(game.kind, other, onOpenProfile, onOpenGame, coins = game.coins > 0)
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
    if (game != null) {
        val them = EndSeat(other?.displayName ?: "Your friend", other?.avatarUrl); val quick = game.quick
        var starting by remember(game.id) { mutableStateOf(false) }
        GameOver(if (game.status == "playing" || game.status == "cancelled") null else endOf(EndSeat("You", me.active.avatarUrl), them, if (game.status == "draw") null else game.winner == me.id, game.status == "resigned",
            if (game.coinsState == "won") (if (game.winner == me.id) game.coins.toLong() else -game.coins.toLong()) else null),
            if (quick) (if (game.coins > 0) "New Coin match" else "Play someone new") else "Play again", busy = starting, wait = 1300, onAgain = {
                val friend = other?.id
                if (quick) onOpenGame(if (game.coins > 0) COINS_PAGE else findId(game.kind))
                else if (friend != null) { starting = true; scope.launch { runCatching { Repo.startGame(friend, game.kind).also { if (game.coins > 0) AskCoins.game = it } }.onSuccess(onOpenGame).onFailure { AppState.toast(Errors.message(it)) }; starting = false } }
            })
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
    GameEndSounds(when (result) { null -> null; "draw" -> GameSound.Draw; you.toString() -> GameSound.Win; else -> GameSound.Lose }, wait = 750)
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
                title = { GameTitle(gameName(kind)) },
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
    GameOver(result?.let { endOf(EndSeat("You", AppState.me?.active?.avatarUrl), EndSeat("The phone", null, phone = true), if (it == "draw") null else it == you.toString(), false) },
        "Play again", onAgain = { board = GameLogic.empty(kind); last = null }, wait = 1300)
}

@Composable
private fun Piece(kind: String, p: Char, modifier: Modifier) = androidx.compose.foundation.Canvas(modifier.semantics {
    contentDescription = "You are " + if (kind == "tictactoe") (if (p == 'x') "crosses" else "rings") else if (p == 'x') "yellow" else "red" }) {
    if (kind == "tictactoe") mark(p == 'x', center, size.minDimension * 0.42f, 1f) else disc(p == 'x', center, size.minDimension / 2)
}

/** The board. onMove gets a square (tic-tac-toe) or a column (four in a row); null means you can't move now. */
@Composable
internal fun Board(kind: String, board: String, onMove: ((Int) -> Unit)?, last: Int? = null, win: List<Int>? = null, small: Boolean = false) =
    if (kind == "tictactoe") TicTacToeBoard(board, onMove, win, small) else FourBoard(board, onMove, last, win, small)

/** A game's name at the top, always on one line: a little smaller when the buttons beside it leave less room. */
@Composable
internal fun GameTitle(name: String) = Text(name, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize, stepSize = 0.5.sp))
