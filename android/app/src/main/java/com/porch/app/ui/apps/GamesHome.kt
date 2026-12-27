package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.ViewAs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.theme.Space

/** The four games, each shown once (the owner's wish). How to play is asked after tapping one: [HowToPlay]. */
@Composable
internal fun GameTiles(onPick: (String) -> Unit) = Column(Modifier.padding(horizontal = Space.lg).padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
    listOf("ludo" to "chess", "tictactoe" to "four").forEach { (a, b) ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            for (kind in listOf(a, b)) Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable { onPick(kind) }) {
                // the board stands on its own colour, the same height for every game
                Box(Modifier.fillMaxWidth().height(132.dp).background(tint(kind)), contentAlignment = Alignment.Center) { MiniBoard(kind, 96.dp) }
                Column(Modifier.padding(horizontal = 14.dp, vertical = Space.md)) {
                    Text(gameName(kind), fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
                    Text(if (kind == "ludo") "2 to 4 players" else "2 players", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun tint(kind: String) = when (kind) { "ludo" -> Color(0xFF2EA25F); "chess" -> Color(0xFFB58863); "tictactoe" -> Color(0xFFE5484D); else -> Color(0xFF2F4FB5) }.copy(alpha = 0.16f)

/** After tapping a game: with somebody new, a friend, for coins or against the phone. */
@Composable
internal fun HowToPlay(kind: String, onDismiss: () -> Unit, onFriend: () -> Unit, onOpen: (String) -> Unit) =
    PorchSheet(gameName(kind), onDismiss = onDismiss) { close -> WaysToPlay(kind, { close(onFriend) }) { id -> close { onOpen(id) } } }

@Composable
internal fun WaysToPlay(kind: String, onFriend: () -> Unit, onOpen: (String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    if (!ViewAs.on) ItemRow("Find a player", "Somebody new, no invitation needed", PorchIcons.Search, onClick = { onOpen(findId(kind)) })
    ItemRow("Play a friend", if (kind == "ludo") "Up to three friends" else "They get a message in your chat", PorchIcons.People, onClick = onFriend)
    if (!ViewAs.on) ItemRow("Coin match", "Both put in coins, the winner takes them all", leading = { androidx.compose.foundation.layout.Box(Modifier.padding(end = 2.dp)) { CoinMark(24.dp) } }, onClick = { onOpen("$COINS_PAGE:$kind") })
    ItemRow("Play against the phone", "Works without internet too", PorchIcons.Bot, onClick = { onOpen("solo:$kind") })
}
