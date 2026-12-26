package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.CoinMatchInfo
import com.porch.app.data.Errors
import com.porch.app.data.GameMatch
import com.porch.app.data.LudoGame
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.BackButton
import com.porch.app.ui.components.BarTitle
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchTopBar
import com.porch.app.ui.components.Text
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
internal fun coinGames(me: String, games: List<GameMatch>, ludo: List<LudoGame>, people: Map<String, Profile>): List<CoinGame> {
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
            one("ludo:${l.id}", "ludo", l.coins, l.coinsState, l.coinsBy, l.status == "playing", l.winner, l.players.getOrNull(l.turn) == me, people[l.players.first { it != me }], l.updatedAt) }
    return all.sortedByDescending { it.at }.sortedBy { if (it.mine) 0 else if (it.change == null) 1 else 2 }.take(30)
}

/** Coin match on a page of its own (the owner's wish): how many coins, which game, and somebody new or a friend. */
@Composable
internal fun CoinMatchScreen(first: String, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val me = AppState.me ?: return
    var info by remember { mutableStateOf<CoinMatchInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(first) }
    var list by remember { mutableStateOf<List<CoinGame>>(emptyList()) }
    var friend by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(me.id) {
        attempt { Repo.coinMatchInfo() }.onSuccess { info = it; error = null }.onFailure { error = Errors.message(it) }
        attempt {
            val games = Repo.myGames(); val ludo = Repo.myLudo().filter { it.coins > 0 && it.players.size == 2 }
            coinGames(me.id, games, ludo, Repo.profilesById(ludo.flatMap { it.players }.toSet() - me.id))
        }.onSuccess { list = it }
    }
    Scaffold(topBar = { PorchTopBar(title = { BarTitle("Coin match") }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).imePadding()) {
            CoinMatchBody(info, error, text, { text = it }, kind, { kind = it }, list, onFind = { onOpen(findId(kind, it)) }, onFriend = { friend = it }, onOpen = onOpen)
        }
    }
    friend?.let { n -> PickFriend(kind, coins = n, onDismiss = { friend = null }, onStarted = { friend = null; onOpen(it) }) }
}

@Composable
internal fun CoinMatchBody(info: CoinMatchInfo?, error: String?, text: String, onText: (String) -> Unit, kind: String, onKind: (String) -> Unit, list: List<CoinGame>,
                           onFind: (Int) -> Unit, onFriend: (Int) -> Unit, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            Column(Modifier.padding(horizontal = Space.lg)) {
                Text("You both put in the same coins and the winner takes them all. In a draw you both get yours back.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Space.md))
                val no = coinsNo(info, error)
                if (no != null || info == null) { Text(no.orEmpty(), Modifier.padding(vertical = Space.md)); return@Column }
                MatchAmount(info, text, onText)
                Row(Modifier.fillMaxWidth().padding(top = Space.lg), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // not chess: there the app, not the database, says who won
                    listOf("ludo", "tictactoe", "four").forEach { k ->
                        val on = k == kind
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(if (on) CoinGold.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(2.dp, if (on) CoinGold else Color.Transparent, RoundedCornerShape(18.dp)).selectable(on, role = Role.RadioButton) { onKind(k) }.padding(vertical = 12.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            MiniBoard(k)
                            Text(if (k == "four") "Four" else gameName(k), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
                val n = matchAmount(info, text)
                Row(Modifier.fillMaxWidth().padding(top = Space.lg), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { n?.let(onFriend) }, enabled = n != null, modifier = Modifier.weight(1f)) { Text("Play a friend") }
                    Button(onClick = { n?.let(onFind) }, enabled = n != null, modifier = Modifier.weight(1f)) { Text("Find a player") }
                }
                Text(leftToday(info.left) + ". With somebody new, the smaller of your two amounts counts.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.md))
            }
        }
        if (list.isNotEmpty()) item { Section("Your Coin matches") }
        items(list, key = { it.id }) { g ->
            Row(Modifier.fillMaxWidth().clickable { onOpen(g.id) }.padding(horizontal = Space.lg, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(g.picture, g.name, 44.dp)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text("${gameName(g.kind)} with ${g.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(g.line, style = MaterialTheme.typography.bodySmall, color = if (g.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (g.change != null && g.change != 0L) Text((if (g.change > 0) "+" else "−") + coins(kotlin.math.abs(g.change)), fontWeight = FontWeight.Bold,
                    color = if (g.change > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
