package com.porch.app.ui.apps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Backend
import com.porch.app.data.Errors
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.TableGame
import com.porch.app.ui.components.DialogCancel
import com.porch.app.ui.components.DialogConfirm
import com.porch.app.ui.components.PorchDialog
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.ProfileButton
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/** Snakes and ladders and Last card, with friends (the database rolls, deals and checks) or against the phone. Both look the same. */
internal class TableShow(first: TableGame?) {
    var g by mutableStateOf(first)
    var dice by mutableStateOf<Int?>(null)
    var rolling by mutableStateOf(false)
    private val one = Mutex()
    /** Shows what came next: the dice tumbles and lands before the piece walks, and each move is seen before the next one. */
    suspend fun show(x: TableGame, rolled: Boolean = false) = one.withLock {
        val old = g
        if (old != null && (x.moves < old.moves || x.moves == old.moves && older(x, old))) { rolling = false; return@withLock }
        if (old == null || x.moves == old.moves || x.last?.what == "left" || x.last?.what == "skipped") { g = x; rolling = false; return@withLock }
        if (x.kind == "snakes") {
            val by = x.last?.by ?: 0
            if (!rolled) { g = old.copy(turn = by); rolling = true; delay(450) }
            dice = x.last?.n; rolling = false; delay(LAND_MS + 120L)
            g = x.copy(turn = by); delay(snakesTravel(x.last) + 120L); g = x
        } else { g = x; delay(FLY_MS + 120L + (x.last?.take ?: 0) * 90L) }
    }
    private fun older(x: TableGame, old: TableGame): Boolean { val a = x.updatedAt?.let { com.porch.app.data.parseInstant(it) } ?: return false; return old.updatedAt?.let { com.porch.app.data.parseInstant(it) }?.isAfter(a) == true }
}

/** What is happening, in one line. */
internal fun tableLine(g: TableGame, me: Int, name: (Int) -> String, rolling: Boolean): String {
    val l = g.last; val mine = g.turn == me
    fun who(i: Int) = if (i == me) "You" else name(i)
    return when {
        g.status == "cancelled" -> "Game cancelled"
        g.status == "won" -> "${who(g.players.indexOf(g.winner))} won!"
        coinsOpen(g.coins, g.coinsState, g.moves > 0) -> "First agree on the coins"
        g.kind == "snakes" -> when {
            rolling -> if (mine) "Rolling…" else "${name(g.turn)} is rolling"
            l != null && l.what == "roll" && l.by == g.turn && l.to > l.step -> "${who(l.by)} climbed up to ${l.to}!"
            l != null && l.what == "roll" && l.by == g.turn && l.to < l.step -> "${who(l.by)} slid down to ${l.to}"
            l != null && l.what == "roll" && l.by == g.turn && l.n == 6 -> if (mine) "A 6! Roll again" else "${name(g.turn)} rolled a 6 and goes again"
            l != null && l.what == "roll" && l.from == l.step && l.by != g.turn -> "${who(l.by)} needed exactly ${100 - l.from}. " + if (mine) "Your turn" else "${name(g.turn)}'s turn"
            mine -> "Your turn, tap the dice"
            else -> "${name(g.turn)}'s turn"
        }
        g.moves == 0 && g.coinsState == "on" && g.hand.isEmpty() -> "${name(g.turn)} begins, then you get your cards"
        mine && g.drew -> "It fits: play it or keep it"
        l?.forgot == true -> "${who(l.by)} forgot to say “Last card!”"
        l?.hit == me -> if (l.take > 0) "You draw ${l.take} and wait" else "You wait this time"
        mine -> if (Cards.playable(g).isEmpty()) "Nothing fits, draw a card" else "Your turn"
        else -> "${name(g.turn)}'s turn"
    }
}

/** The end screen's words. */
internal fun tableEnd(g: TableGame, me: Int, infos: List<LudoSeatInfo>): GameEnd? {
    if (g.status != "won") return null
    val w = g.players.indexOf(g.winner).coerceAtLeast(0); val won = w == me
    fun seat(i: Int) = EndSeat(if (i == me) "You" else infos[i].fullName, infos[i].avatarUrl, infos[i].phone)
    val left = g.last?.what == "left"
    return GameEnd(won, if (won) "You won!" else "${infos[w].fullName} won", when { left -> if (won) "Everyone else left." else "You left the game."; g.kind == "snakes" -> if (won) "First to 100." else "First to 100. Play again?"; won -> "No cards left."; else -> "No cards left. Play again?" },
        listOf(seat(w)) + infos.indices.filter { it != w }.map(::seat), if (g.coinsState == "won") (if (won) g.coins.toLong() else -g.coins.toLong()) else null)
}

/** The board or the cards, with the sounds at the end. */
@Composable
private fun TableBody(s: TableShow, g: TableGame, infos: List<LudoSeatInfo>, me: Int, can: Boolean, onRoll: () -> Unit, onPlay: (String, String?, Boolean) -> Unit, onDraw: () -> Unit, onPass: () -> Unit) {
    var said by remember(g.moves) { mutableStateOf(false) }; var wild by remember { mutableStateOf<String?>(null) }
    val line = tableLine(g, me, { infos[it].name }, s.rolling)
    if (g.kind == "snakes") SnakesTable(g, infos, me, line, s.dice, s.rolling, can && !s.rolling, onRoll)
    else CardsTable(g, infos, me, line, can, said, { said = true }, onPlay = { if (it[0] == 'w' && g.hand.size > 1) wild = it else onPlay(it, if (it[0] == 'w') "r" else null, said) }, onDraw, onPass)
    wild?.let { card -> PickColor(g.hand - card, { wild = null }) { c -> wild = null; onPlay(card, c, said) } }
    TableRules(g.kind)
}

@Composable
private fun TableRules(kind: String) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.padding(top = Space.sm)) { Text(if (open) "Hide the rules" else "How to play") }
    if (open) Text(if (kind == "snakes") "Roll the dice and walk towards 100. A ladder takes you up, a snake's head takes you down to its tail. A 6 lets you roll again, twice at most. " +
        "You need the exact number to land on 100. First there wins."
        else "Play a card with the same colour, number or sign as the one on the table. The two bars make the next one wait, the arrows turn play round, +2 makes the next one draw two. " +
        "The card with four petals fits everything and you choose the colour; with +4 the next one draws four too. Nothing fits? Draw a card. " +
        "Say “Last card!” before you play your last but one, or you draw two. Who has no cards left wins.",
        Modifier.padding(horizontal = Space.md), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableScreen(id: String, onBack: () -> Unit, onOpenProfile: (String) -> Unit, onOpenGame: (String) -> Unit) {
    val me = AppState.me ?: return; val scope = rememberCoroutineScope()
    val s = remember(id) { TableShow(null) }
    var people by remember { mutableStateOf<Map<String, Profile>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }; var again by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }; var chatting by remember { mutableStateOf<String?>(null) }
    suspend fun load() { runCatching { Repo.tableLook(id) }.onSuccess { x ->
        error = null; if (!busy) s.show(x)
        if (people.size < x.players.size) runCatching { Repo.profilesById(x.players) }.onSuccess { people = it }
    }.onFailure { if (s.g == null) error = Errors.message(it) } }
    var channel by remember { mutableStateOf<io.github.jan.supabase.realtime.RealtimeChannel?>(null) }
    DisposableEffect(id) {
        val ch = if (com.porch.app.data.ViewAs.on) null else runCatching { Backend.client.channel("game:$id") { broadcast { receiveOwnBroadcasts = false } } }.getOrNull()
        channel = ch
        val job = ch?.let { c -> scope.launch { launch { c.broadcastFlow<JsonObject>("moved").collect { load() } }; runCatching { c.subscribe() } } }
        onDispose { job?.cancel(); channel = null; ch?.let { c -> AppState.finish { runCatching { Backend.client.realtime.removeChannel(c) } } } }
    }
    val g = s.g; val myIndex = g?.players?.indexOf(me.id) ?: -1
    LaunchedEffect(id) { load(); while (true) { val x = s.g; delay(if (x?.status == "playing" && x.players.getOrNull(x.turn) != me.id) 4_000 else 30_000); load() } }
    fun tell() { scope.launch { runCatching { channel?.broadcast("moved", JsonObject(emptyMap())) } } }
    fun act(rolled: Boolean = false, call: suspend () -> TableGame) {
        if (busy) return
        busy = true
        scope.launch {
            val started = android.os.SystemClock.uptimeMillis(); if (rolled) s.rolling = true
            runCatching { call() }.onSuccess { x -> tell(); if (rolled) delay((450 - (android.os.SystemClock.uptimeMillis() - started)).coerceAtLeast(0)); s.show(x, rolled); busy = false }
                .onFailure { s.rolling = false; busy = false; AppState.toast(Errors.message(it)); load() }
        }
    }
    fun playAgain() { val old = s.g ?: return; again = true
        scope.launch { runCatching {
            Repo.myTables().firstOrNull { it.kind == old.kind && it.status == "playing" && it.id != old.id && it.players.toSet() == old.players.toSet() }?.id ?: Repo.tableStart(old.kind, old.players.filter { it != me.id }).also { if (old.coins > 0) AskCoins.game = it }
        }.onSuccess { onOpenGame("table:$it") }.onFailure { AppState.toast(Errors.message(it)) }; again = false } }
    val infos = g?.players.orEmpty().map { p -> val n = if (p == me.id) "You" else people[p]?.displayName ?: "A friend"
        LudoSeatInfo(if (p == me.id) "You" else n.substringBefore(' '), people[p]?.avatarUrl, out = p in g!!.outPlayers, isMe = p == me.id, fullName = people[p]?.displayName ?: n) }
    GameEndSounds(if (g?.status != "won") null else if (g.winner == me.id) GameSound.Win else GameSound.Lose, myTurn = g?.takeIf { it.status == "playing" }?.let { it.turn == myIndex }, wait = 500)
    Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { GameTitle(g?.let { gameName(it.kind) } ?: "Game") }, actions = {
        if (g != null && !g.quick && g.players.size == 2 && !com.porch.app.data.ViewAs.on) GameChatButton { chatting = g.players.firstOrNull { it != me.id } }
        GameSoundButton()
        if (g?.status == "playing" && me.id !in g.outPlayers) TextButton(onClick = { leaving = true }) { Text(tableOut(g, myIndex).let { if (it == LudoOut.Cancel) "Cancel" else it.button }, maxLines = 1, softWrap = false) }
        else if (g != null) TextButton(onClick = { scope.launch { runCatching { Repo.tableHide(id) }.onSuccess { AppState.toast("Removed from your games"); onBack() }.onFailure { AppState.toast(Errors.message(it)) } } }) { Text("Remove") }
    }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            if (g == null || myIndex < 0) { Text(error ?: "Loading…", color = MaterialTheme.colorScheme.onSurfaceVariant); return@Column }
            TableBody(s, g, infos, myIndex, g.status == "playing" && g.turn == myIndex && !busy && !coinsOpen(g.coins, g.coinsState, g.moves > 0) && !com.porch.app.data.ViewAs.on, { act(rolled = true) { Repo.snakesRoll(id) } },
                { c, color, said -> act { Repo.cardsPlay(id, c, color, said) } }, { act { Repo.cardsDraw(id) } }, { act { Repo.cardsPass(id) } })
            TableTalk(g, me.id, people, { tell(); scope.launch { load() } }, onOpenProfile, onOpenGame)
            if (g.status == "won" && !g.quick) ProfileButton("Play again", ::playAgain, Modifier.padding(top = Space.md), primary = true, enabled = !again)
            val stale = g.status == "playing" && g.turn != myIndex && g.updatedAt?.let { com.porch.app.data.parseInstant(it) }?.isBefore(java.time.Instant.now().minusSeconds(12 * 3600)) == true
            if (stale) TextButton(onClick = { act { Repo.tableSkip(id) } }) { Text("Skip ${infos[g.turn].name} (no move for 12 hours)") }
        }
    }
    GameOver(if (g == null || infos.isEmpty()) null else tableEnd(g, myIndex, infos), if (g?.quick != true) "Play again" else if (g.coins > 0) "New Coin match" else "Play someone new",
        { if (g?.quick == true) onOpenGame(if (g.coins > 0) COINS_PAGE else findId(g.kind)) else playAgain() }, wait = 700, busy = again)
    ChatOverGame(chatting, { chatting = null }, onOpenProfile)
    if (leaving && g != null) { val out = tableOut(g, myIndex)
        PorchDialog(onDismissRequest = { leaving = false }, title = { Text(out.title) }, text = { Text(out.text) },
            confirmButton = { DialogConfirm(onClick = { leaving = false; scope.launch { runCatching { Repo.tableLeave(id) }.onSuccess { tell(); load() }.onFailure { AppState.toast(Errors.message(it)) } } }) { Text(out.button) } },
            dismissButton = { DialogCancel(onClick = { leaving = false }) { Text("Keep playing") } }) }
}

/** What going away means. With coins it is giving up once somebody rolled or played, or you saw your cards (update 204). */
internal fun tableOut(g: TableGame, me: Int): LudoOut = when {
    g.coinsState == "on" -> if (g.moves > 0 || g.seen && g.turn == me) LudoOut.GiveUp else LudoOut.Cancel
    g.moves == 0 -> LudoOut.Cancel
    else -> if (g.players.size - g.outPlayers.size > 2) LudoOut.Leave else LudoOut.Lose
}

/** Under a game of two: the coins, and with somebody new the ready-made lines and what to do afterwards. */
@Composable
private fun TableTalk(g: TableGame, me: String, people: Map<String, Profile>, onChanged: () -> Unit, onOpenProfile: (String) -> Unit, onOpenGame: (String) -> Unit) {
    val them = g.players.takeIf { it.size == 2 }?.firstOrNull { it != me } ?: return
    val playing = g.status == "playing"; val theirTurn = g.players.getOrNull(g.turn) != me
    CoinMatchLine(g.id, g.coins, g.coinsState, g.coinsBy, g.winner, me, people[them]?.displayName ?: "A friend", can = playing && g.moves == 0 && !com.porch.app.data.ViewAs.on,
        theirTurn = theirTurn, updatedAt = g.updatedAt, quick = g.quick, onChanged)
    if (g.quick) {
        QuickTalk(g.id, g.said, me, people[them], theirTurn, playing = playing && g.coinsState != "on", updatedAt = g.updatedAt, onChanged = onChanged)
        if (!playing) AfterQuickMatch(g.kind, people[them], onOpenProfile, onOpenGame, coins = g.coins > 0)
    }
}

/** Against the phone, without internet. Nothing is saved but the score. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoloTable(kind: String, onBack: () -> Unit) {
    val prefs = androidx.compose.ui.platform.LocalContext.current.let { c -> remember { c.getSharedPreferences("games", android.content.Context.MODE_PRIVATE) } }
    var players by remember { mutableStateOf(prefs.getInt("$kind-players", 2).coerceIn(2, 4)) }
    var round by remember { mutableStateOf(0) }; var score by remember { mutableStateOf(prefs.getInt("$kind-w", 0) to prefs.getInt("$kind-l", 0)) }
    val s = remember(players, round) { TableShow(null) }
    var deal by remember(players, round) { mutableStateOf(if (kind == "cards") Cards.start(players) else null) }
    var busy by remember(players, round) { mutableStateOf(false) }; val scope = rememberCoroutineScope()
    if (s.g == null) s.g = deal?.look() ?: Snakes.start(players)
    val g = s.g!!
    suspend fun next(x: TableGame, rolled: Boolean = false) { s.show(x, rolled)
        if (x.status == "won") { val key = if (x.winner == "0") "$kind-w" else "$kind-l"; prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply(); score = prefs.getInt("$kind-w", 0) to prefs.getInt("$kind-l", 0) } }
    suspend fun cards(d: CardDeal) { deal = d; next(d.look()) }
    fun mine(what: suspend () -> Unit) { if (busy) return; busy = true; scope.launch { try { what() } finally { busy = false } } }
    // the phone's turns
    LaunchedEffect(g.turn, g.moves, g.drew, g.status, busy, s) {
        if (g.status != "playing" || g.turn == 0 || busy) return@LaunchedEffect
        if (kind == "snakes") { if (s.rolling) return@LaunchedEffect; delay(350); if (s.g?.moves == g.moves) scope.launch { busy = true; try { next(Snakes.roll(g, (1..6).random())) } finally { busy = false } }; return@LaunchedEffect }
        val d = deal ?: return@LaunchedEffect; delay(750)
        scope.launch { busy = true; try {
            val c = Cards.pick(d); cards(if (c != null) Cards.play(d, c, Cards.best(d.hands[g.turn] - c), said = (1..8).random() > 1) else if (d.game.drew) Cards.pass(d) else Cards.draw(d)) } finally { busy = false } }
    }
    val infos = List(players) { i -> if (i == 0) LudoSeatInfo("You", AppState.me?.active?.avatarUrl, isMe = true, fullName = AppState.me?.active?.displayName ?: "You") else (if (players == 2) "Phone" else if (kind == "snakes") LudoColorNames[i] else listOf("Mina", "Robi", "Tara")[i - 1]).let { LudoSeatInfo(it, null, phone = true, fullName = if (players == 2) "The phone" else it) } }
    GameEndSounds(if (g.status != "won") null else if (g.winner == "0") GameSound.Win else GameSound.Lose, wait = 500)
    Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { GameTitle(gameName(kind)) },
        actions = { GameSoundButton(); Text("You ${score.first} · Phone ${score.second}", Modifier.padding(end = Space.md), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = Space.xs), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf(2, 3, 4).forEach { n -> FilterChip(players == n, { players = n; round++; prefs.edit().putInt("$kind-players", n).apply() }, label = { Text("$n players", fontWeight = FontWeight.Medium) }) } }
            TableBody(s, g, infos, 0, g.status == "playing" && g.turn == 0 && !busy, { mine { s.rolling = true; delay(450); next(Snakes.roll(g, (1..6).random()), rolled = true) } },
                { c, color, said -> mine { cards(Cards.play(deal!!, c, color, said)) } }, { mine { cards(Cards.draw(deal!!)) } }, { mine { cards(Cards.pass(deal!!)) } })
            if (g.status == "won") ProfileButton("Play again", { round++ }, Modifier.padding(top = Space.md), primary = true)
        }
    }
    GameOver(tableEnd(g, 0, infos), "Play again", { round++ }, wait = 700)
}
