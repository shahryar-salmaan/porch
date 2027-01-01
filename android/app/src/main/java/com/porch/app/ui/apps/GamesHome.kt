package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.unit.sp
import com.porch.app.data.ViewAs
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.PorchSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.settings.ItemRow
import com.porch.app.ui.theme.Space

/** The games, each shown once (the owner's wish). How to play is asked after tapping one: [HowToPlay]. */
@Composable
internal fun GameTiles(onPick: (String) -> Unit) = Column(Modifier.padding(horizontal = Space.lg).padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
    listOf("ludo" to "chess", "snakes" to "cards", "tictactoe" to "four").forEach { (a, b) ->
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            for (kind in listOf(a, b)) Box(Modifier.weight(1f).height(168.dp).clip(RoundedCornerShape(28.dp)).clickable { onPick(kind) }) {
                GameArt(kind, Modifier.fillMaxSize())
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, gameColors(kind)[1]))).padding(start = Space.lg, end = Space.md, top = Space.xl, bottom = 14.dp)) {
                    Text(gameName(kind), fontWeight = FontWeight.Bold, maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 17.sp), style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(if (kind == "ludo" || isTable(kind)) "2 to 4 players" else "2 players", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.86f))
                }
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
    if (!ViewAs.on && !isTable(kind)) ItemRow("Find a player", "Somebody new, no invitation needed", PorchIcons.Search, onClick = { onOpen(findId(kind)) })
    ItemRow("Play a friend", if (kind == "ludo" || isTable(kind)) "Up to three friends" else "They get a message in your chat", PorchIcons.People, onClick = onFriend)
    if (!ViewAs.on && !isTable(kind)) ItemRow("Coin match", "Both put in coins, the winner takes them all", leading = { androidx.compose.foundation.layout.Box(Modifier.padding(end = 2.dp)) { CoinMark(24.dp) } }, onClick = { onOpen("$COINS_PAGE:$kind") })
    ItemRow("Play against the phone", "Works without internet too", PorchIcons.Bot, onClick = { onOpen("solo:$kind") })
}
