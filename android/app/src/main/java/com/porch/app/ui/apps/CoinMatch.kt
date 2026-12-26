package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.CoinMatchInfo
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.parseInstant
import com.porch.app.ui.components.ModalBottomSheet
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

/** What the coins line of a game shows (update 142). */
internal enum class CoinStep { None, Offer, Waiting, Question, On, Won, Lost, Back }

/** [can]: a game between two that hasn't started, and not chess (there the app, not the database, says who won). */
internal fun coinStep(coins: Int, state: String?, by: String?, me: String, winner: String?, can: Boolean): CoinStep = when {
    coins > 0 && state == "on" -> CoinStep.On
    coins > 0 && state == "won" -> if (winner == me) CoinStep.Won else CoinStep.Lost
    coins > 0 && state == "back" -> CoinStep.Back
    !can -> CoinStep.None
    coins > 0 && state == "asked" -> if (by == me) CoinStep.Waiting else CoinStep.Question
    else -> CoinStep.Offer
}

/** The amounts to pick from: never more than the rule or what you have. */
internal fun coinChoices(most: Int, balance: Long): List<Int> =
    (listOf(5, 10, 20, 50, 100, 200, 500) + most).filter { it in 1..most && it <= balance }.distinct().sorted().takeLast(4)

/** Coin match: each puts in the same coins, the winner takes both parts. */
@Composable
internal fun CoinMatchLine(id: String, coins: Int, state: String?, by: String?, winner: String?, me: String, them: String, can: Boolean, theirTurn: Boolean, updatedAt: String?, quick: Boolean, onChanged: () -> Unit) {
    val step = coinStep(coins, state, by, me, winner, can)
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(updatedAt, step) { while (step == CoinStep.On) { now = java.time.Instant.now(); kotlinx.coroutines.delay(15_000) } }
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { runCatching { work() }.onFailure { AppState.toast(Errors.message(it)) }; onChanged(); busy = false }
    }
    if (step != CoinStep.None) CoinMatchCard(step, coins, them, busy,
        onAsk = { asking = true }, onUndo = { act { Repo.coinMatch(id, 0, null) } },
        onYes = { act { Repo.coinMatch(id, coins, true) } }, onNo = { act { Repo.coinMatch(id, null, false) } },
        // nobody can keep the coins locked by not playing: after a while the other wins (the database decides when)
        onClaim = if (step == CoinStep.On && theirTurn && parseInstant(updatedAt)?.isBefore(now.minusSeconds(if (quick) 305 else 86_460)) == true) ({ act { Repo.claimGame(id) } }) else null)
    if (asking) AskCoinMatch(them, onDismiss = { asking = false }) { n -> asking = false; act { Repo.coinMatch(id, n, null) } }
}

@Composable
internal fun CoinMatchCard(step: CoinStep, coins: Int, them: String, busy: Boolean, onAsk: () -> Unit, onUndo: () -> Unit, onYes: () -> Unit, onNo: () -> Unit, onClaim: (() -> Unit)?) {
    Column(Modifier.padding(top = Space.md).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
        .then(if (step == CoinStep.Offer) Modifier.clickable(enabled = !busy, onClick = onAsk) else Modifier).padding(horizontal = Space.md, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoinMark(32.dp)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(when (step) {
                    CoinStep.Offer -> "Make it a Coin match"
                    CoinStep.Waiting -> "You asked for a Coin match"
                    CoinStep.Question -> "$them wants a Coin match"
                    CoinStep.On -> "Coin match · ${2 * coins} coins"
                    CoinStep.Won -> "You won ${2 * coins} coins"
                    CoinStep.Lost -> "$them won ${2 * coins} coins"
                    else -> "Coins given back"
                }, fontWeight = FontWeight.SemiBold)
                Text(when (step) {
                    CoinStep.Offer -> "Both put in the same coins, the winner takes all."
                    CoinStep.Waiting -> "$coins coins each. It counts when $them says yes before the first move."
                    CoinStep.Question -> "$coins coins from each of you, the winner takes ${2 * coins}."
                    CoinStep.On -> "The winner takes them all. In a draw you both get yours back."
                    CoinStep.Won, CoinStep.Lost -> "$coins from each of you."
                    else -> "Nobody won, so you both got your $coins back."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (step == CoinStep.Waiting) TextButton(onClick = onUndo, enabled = !busy) { Text("Undo") }
        }
        if (step == CoinStep.Question) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onNo, enabled = !busy, modifier = Modifier.weight(1f)) { Text("No, just play") }
            Button(onClick = onYes, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Put in $coins") }
        }
        if (onClaim != null) TextButton(onClick = onClaim, enabled = !busy) { Text("$them stopped playing · end the game and win") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AskCoinMatch(them: String, onDismiss: () -> Unit, onAsk: (Int) -> Unit) {
    var info by remember { mutableStateOf<CoinMatchInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { Repo.coinMatchInfo() }.onSuccess { info = it }.onFailure { error = Errors.message(it) } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { CoinMatchChoices(info, error, them, onAsk) }
}

@Composable
internal fun CoinMatchChoices(info: CoinMatchInfo?, error: String?, them: String, onAsk: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.lg)) {
        Text("Coin match", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("You and $them each put in the same coins. The winner takes them all, and in a draw you both get yours back.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = Space.md))
        val choices = info?.let { coinChoices(it.most, it.balance) }.orEmpty()
        val no = when {
            error != null -> error
            info == null -> "Loading…"
            info.most <= 0 -> "Coin matches are turned off right now."
            info.left <= 0 -> "That was enough Coin matches for today. Play a normal game!"
            choices.isEmpty() -> "You need a few more coins first. You have ${info.balance}."
            else -> null
        }
        if (no != null) { Text(no); return@Column }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { n ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(onClickLabel = "Ask for $n coins each") { onAsk(n) }.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CoinMark(28.dp)
                    Text("$n", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        Text("You have ${info!!.balance} coins · ${info.left} Coin ${if (info.left == 1) "match" else "matches"} left today", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.md))
    }
}
