package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.porch.app.data.GameMatch
import com.porch.app.data.LudoGame
import com.porch.app.data.Profile
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space

/** One of your games as the list says it: with whom, which game and how it stands. */
internal data class GameLine(val name: String, val picture: String?, val line: String, val mine: Boolean, val ludoSeat: Int? = null, val art: String? = null)

internal fun GameMatch.asLine(me: String): GameLine {
    val o = other(me)
    val mine = status == "playing" && turnId() == me
    val how = when (status) {
        "playing" -> if (mine) "Your move" else "Their move"
        "draw" -> "Draw"
        "cancelled" -> "Cancelled"
        else -> if (winner == me) (if (status == "resigned") "They gave up" else "You won 🎉") else if (status == "resigned") "You gave up" else "They won"
    }
    return GameLine(o?.displayName ?: "A friend", o?.avatarUrl, "${gameName(kind)} · $how", mine)
}

internal fun LudoGame.asLine(me: String, people: Map<String, Profile>): GameLine {
    val turnOf = players.getOrNull(turn)
    val mine = status == "playing" && turnOf == me && me !in outPlayers
    val how = when (status) {
        "cancelled" -> "Cancelled"
        "won" -> if (winner == me) "You won 🎉" else "${people[winner]?.displayName ?: "They"} won"
        else -> if (me in outPlayers) "You left" else if (mine) "Your move" else "Waiting for ${people[turnOf]?.displayName ?: "them"}"
    }
    return GameLine(players.filter { it != me }.joinToString { people[it]?.displayName ?: "A friend" }, null, "Ludo · $how", mine, seats.getOrNull(players.indexOf(me).coerceAtLeast(0)) ?: 0)
}

internal fun com.porch.app.data.TableGame.asLine(me: String, people: Map<String, Profile>): GameLine {
    val turnOf = players.getOrNull(turn); val mine = status == "playing" && turnOf == me && me !in outPlayers
    val how = when (status) {
        "cancelled" -> "Cancelled"
        "won" -> if (winner == me) "You won 🎉" else "${people[winner]?.displayName ?: "They"} won"
        else -> if (me in outPlayers) "You left" else if (mine) "Your move" else "Waiting for ${people[turnOf]?.displayName ?: "them"}"
    }
    return GameLine(players.filter { it != me }.joinToString { people[it]?.displayName ?: "A friend" }, null, "${gameName(kind)} · $how", mine, art = kind)
}

/** With many games at once each list shows the newest few, so the screen never gets long. */
private const val FEW = 3

/** Your games of one kind (your turn, their turn, finished) on one card. */
@Composable
internal fun GameList(title: String, rows: List<Pair<String, GameLine>>, onClear: (() -> Unit)? = null, onRemove: ((String) -> Unit)? = null, onOpen: (String) -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(top = Space.xl)) {
        var all by rememberSaveable { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(start = Space.xs, bottom = Space.sm), verticalAlignment = Alignment.CenterVertically) {
            Text(if (rows.size > FEW) "$title · ${rows.size}" else title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (onClear != null) Text("Clear all", Modifier.clip(CircleShape).clickable(onClick = onClear).padding(horizontal = Space.md, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(vertical = Space.xs)) {
                (if (all) rows else rows.take(FEW)).forEach { (id, l) -> GameListRow(l, onRemove?.let { { it(id) } }) { onOpen(id) } }
                if (rows.size > FEW) Text(if (all) "Show less" else "Show all ${rows.size}", Modifier.fillMaxWidth().clickable { all = !all }.padding(vertical = 13.dp),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }

@Composable
private fun GameListRow(l: GameLine, onRemove: (() -> Unit)?, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = Space.md, end = if (onRemove == null) Space.md else Space.xs, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (l.ludoSeat != null) Box(Modifier.size(44.dp).clip(CircleShape).background(LudoColors[l.ludoSeat]), contentAlignment = Alignment.Center) { androidx.compose.foundation.Canvas(Modifier.size(44.dp)) { dice(center, size.width * 0.21f, 0f, 90f, LudoColors[0]) } }
        else if (l.art != null) GameArt(l.art, Modifier.size(44.dp).clip(CircleShape))
        else Avatar(l.picture, l.name, 44.dp)
        Column(Modifier.weight(1f).padding(horizontal = Space.md)) {
            Text(l.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(l.line, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (l.mine) Text("Play", Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.onSurface).padding(horizontal = Space.lg, vertical = 7.dp),
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.surface)
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(PorchIcons.Close, "Remove from list", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline) }
    }
