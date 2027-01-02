package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.AppState
import com.porch.app.data.CoinMatchInfo
import com.porch.app.data.Errors
import com.porch.app.data.GameMatch
import com.porch.app.data.LudoGame
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.TableGame
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BarTitle
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.theme.Space

/** The "game" that is the Coin match page. */
const val COINS_PAGE = "coins"
/** "coins", or "coins:ludo" with a game picked already. */
fun isCoinsPage(id: String) = id.substringBefore(':') == COINS_PAGE

/** On the Games screen: the way to the Coin match page. */
@Composable
internal fun CoinMatchDoor(onOpen: () -> Unit) {
    Row(Modifier.padding(start = Space.lg, end = Space.lg, top = Space.md).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(CoinGold.copy(alpha = 0.18f))
        .clickable(onClick = onOpen).padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
        CoinMark(44.dp)
        Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
            Text("Coin match", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Both put in coins, the winner takes them all.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(PorchIcons.Right, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One Coin match in the list. [change]: coins won (+) or lost (−); null while it isn't decided. */
internal class CoinGame(val id: String, val kind: String, val name: String, val picture: String?, val line: String, val change: Long?, val mine: Boolean, val at: String?)

/** The games with coins in them, those still going on first. */
internal fun coinGames(me: String, games: List<GameMatch>, ludo: List<LudoGame>, people: Map<String, Profile>, tables: List<TableGame> = emptyList()): List<CoinGame> {
    fun one(id: String, kind: String, coins: Int, state: String?, by: String?, playing: Boolean, winner: String?, myTurn: Boolean, other: Profile?, at: String?): CoinGame? {
        if (coins <= 0) return null
        val each = coins(coins.toLong())
        val (line, change) = when (state) {
            "asked" -> if (!playing) return null else (if (by == me) "Waiting for a yes · $each each" else "Wants to play for $each each") to null
            "on" -> (if (myTurn) "Your turn · $each each" else "Their turn · $each each") to null
            "won" -> if (winner == me) "You won" to coins.toLong() else "They won" to -coins.toLong()
            "back" -> "Nobody won, coins given back" to 0L
            else -> return null
        }
        return CoinGame(id, kind, other?.displayName ?: "Somebody", other?.avatarUrl, line, change, playing && (state == "on" && myTurn || state == "asked" && by != me), at)
    }
    val all = games.filter { me !in it.hiddenBy }.mapNotNull { g -> one(g.id, g.kind, g.coins, g.coinsState, g.coinsBy, g.status == "playing", g.winner, g.turnId() == me, g.other(me), g.updatedAt) } +
        ludo.filter { me !in it.hiddenBy && it.players.size == 2 }.mapNotNull { l ->
            one("ludo:${l.id}", "ludo", l.coins, l.coinsState, l.coinsBy, l.status == "playing", l.winner, l.players.getOrNull(l.turn) == me, people[l.players.first { it != me }], l.updatedAt) } +
        tables.filter { me !in it.hiddenBy && it.players.size == 2 }.mapNotNull { l ->
            one("table:${l.id}", l.kind, l.coins, l.coinsState, l.coinsBy, l.status == "playing", l.winner, l.players.getOrNull(l.turn) == me, people[l.players.first { it != me }], l.updatedAt) }
    return all.sortedByDescending { it.at }.sortedBy { if (it.mine) 0 else if (it.change == null) 1 else 2 }.take(30)
}

/** The six games, as on the Games screen but smaller; the one you play for has a gold edge and a tick. */
@Composable
private fun CoinGamePicker(kind: String, onKind: (String) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    listOf(listOf("ludo", "chess", "snakes"), listOf("cards", "tictactoe", "four")).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { k -> CoinGameCard(k, k == kind, Modifier.weight(1f)) { onKind(k) } } }
    }
}

@Composable
private fun CoinGameCard(kind: String, on: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.height(104.dp).clip(shape).border(3.dp, if (on) CoinGold else Color.Transparent, shape).selectable(on, role = Role.RadioButton, onClick = onPick)) {
        GameArt(kind, Modifier.fillMaxSize().padding(if (on) 6.dp else 0.dp).clip(RoundedCornerShape(if (on) 16.dp else 22.dp)))
        Text(if (kind == "snakes") "Snakes" else gameName(kind), Modifier.align(Alignment.BottomCenter).padding(if (on) 6.dp else 0.dp).clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, gameColors(kind)[1]))).padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 9.dp),
            textAlign = TextAlign.Center, maxLines = 1, fontWeight = FontWeight.Bold, color = Color.White, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp))
        if (on) Box(Modifier.align(Alignment.TopEnd).padding(11.dp).size(22.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(PorchIcons.Check, null, Modifier.size(14.dp), tint = Color(0xFF1B1B1B)) }
    }
}

/**
 * Coin match on a page of its own (the owner's wish): first the game and who, then the coins. With a friend the amount is
 * agreed on the board, because you don't know what they have; with somebody new each says their most and the smaller counts.
 */
@Composable
internal fun CoinMatchScreen(first: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val me = AppState.me ?: return
    var info by remember { mutableStateOf<CoinMatchInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var kind by rememberSaveable { mutableStateOf(first) }
    var list by remember { mutableStateOf<List<CoinGame>>(emptyList()) }
    var friend by remember { mutableStateOf(false) }
    var most by remember { mutableStateOf(false) }
    LaunchedEffect(me.id) {
        attempt { Repo.coinMatchInfo() }.onSuccess { info = it; error = null }.onFailure { error = Errors.message(it) }
        attempt {
            val (own, tables) = com.porch.app.data.together({ com.porch.app.data.together({ Repo.myGames() }, { Repo.myLudo().filter { it.coins > 0 && it.players.size == 2 } }) },
                { Repo.myTables().filter { it.coins > 0 && it.players.size == 2 } })
            val (games, ludo) = own
            coinGames(me.id, games, ludo, Repo.profilesById((ludo.flatMap { it.players } + tables.flatMap { it.players }).toSet() - me.id), tables)
        }.onSuccess { list = it }
    }
    Scaffold(topBar = { PorchTopBar(title = { BarTitle("Coin match") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).imePadding()) {
            CoinMatchBody(info, error, kind, { kind = it }, list, onFind = { most = true }, onFriend = { friend = true }, onOpen = onOpen)
        }
    }
    if (friend) PickFriend(kind, coins = true, onDismiss = { friend = false }, onStarted = { friend = false; onOpen(it) })
    if (most) AskMostCoins(onDismiss = { most = false }) { most = false; onOpen(findId(kind, it)) }
}

@Composable
internal fun CoinMatchBody(info: CoinMatchInfo?, error: String?, kind: String, onKind: (String) -> Unit, list: List<CoinGame>,
                           onFind: () -> Unit, onFriend: () -> Unit, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            Column(Modifier.padding(horizontal = Space.lg)) {
                Text("You both put in the same coins and the winner takes them all. In a draw you both get yours back.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Space.md))
                val no = coinsNo(info, error)
                if (no != null || info == null) { Text(no.orEmpty(), Modifier.padding(vertical = Space.md)); return@Column }
                CoinGamePicker(kind, onKind)
            }
        }
        if (coinsNo(info, error) == null && info != null) item {
            Column(Modifier.padding(top = Space.md)) {
                ItemRow("Play a friend", "Pick them, then agree on the coins together", PorchIcons.People, onClick = onFriend)
                ItemRow("Find a player", "Somebody new; you say the most you'd put in", PorchIcons.Search, onClick = onFind)
                if (leftToday(info.left).isNotEmpty()) Text(leftToday(info.left), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm))
            }
        }
        if (list.isNotEmpty()) item { Section("Your Coin matches") }
        items(list, key = { it.id }) { g ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(g.id) }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(50.dp)) {
                    Avatar(g.picture, g.name, 44.dp)
                    GameArt(g.kind, Modifier.align(Alignment.BottomEnd).size(22.dp).border(2.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(7.dp)).padding(2.dp).clip(RoundedCornerShape(5.dp)))
                }
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text("${gameName(g.kind)} with ${g.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(g.line, style = MaterialTheme.typography.bodySmall, color = if (g.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (g.change != null && g.change != 0L) Text((if (g.change > 0) "+" else "−") + coins(kotlin.math.abs(g.change)), Modifier.padding(start = Space.sm), fontWeight = FontWeight.Bold,
                    color = if (g.change > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
