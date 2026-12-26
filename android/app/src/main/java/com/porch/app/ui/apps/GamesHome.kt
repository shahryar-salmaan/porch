package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
internal fun GameTiles(onPick: (String) -> Unit) = Column(Modifier.padding(horizontal = Space.lg).padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    listOf("ludo" to "chess", "tictactoe" to "four").forEach { (a, b) ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (kind in listOf(a, b)) Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable { onPick(kind) }.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                MiniBoard(kind, 72.dp)
                Text(gameName(kind), Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold, maxLines = 1, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** After tapping a game: with somebody new, a friend, for coins or against the phone. */
@Composable
internal fun HowToPlay(kind: String, onDismiss: () -> Unit, onFriend: () -> Unit, onOpen: (String) -> Unit) =
    PorchSheet(gameName(kind), onDismiss = onDismiss) { close -> WaysToPlay(kind, { close(onFriend) }) { id -> close { onOpen(id) } } }

@Composable
internal fun WaysToPlay(kind: String, onFriend: () -> Unit, onOpen: (String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    if (!ViewAs.on) ItemRow("Find a player", "Somebody new, no invitation needed", PorchIcons.Search, onClick = { onOpen(findId(kind)) })
    ItemRow("Play a friend", if (kind == "ludo") "Up to three friends" else "They get a message in your chat", PorchIcons.People, onClick = onFriend)
    // not chess: there the app, not the database, says who won
    if (kind != "chess" && !ViewAs.on) ItemRow("Coin match", "Both put in coins, the winner takes them all", leading = { androidx.compose.foundation.layout.Box(Modifier.padding(end = 2.dp)) { CoinMark(24.dp) } }, onClick = { onOpen("$COINS_PAGE:$kind") })
    ItemRow("Play against the phone", "Works without internet too", PorchIcons.Bot, onClick = { onOpen("solo:$kind") })
}
