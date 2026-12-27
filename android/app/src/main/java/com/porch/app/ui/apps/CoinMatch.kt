package com.porch.app.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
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

/** [can]: a game between two that hasn't started. */
internal fun coinStep(coins: Int, state: String?, by: String?, me: String, winner: String?, can: Boolean): CoinStep = when {
    coins > 0 && state == "on" -> CoinStep.On
    coins > 0 && state == "won" -> if (winner == me) CoinStep.Won else CoinStep.Lost
    coins > 0 && state == "back" -> CoinStep.Back
    !can -> CoinStep.None
    coins > 0 && state == "asked" -> if (by == me) CoinStep.Waiting else CoinStep.Question
    else -> CoinStep.Offer
}

/** A game that was just started as a Coin match: on its board you are asked at once how many coins. */
internal object AskCoins { var game: String? = null }

/** The first move waits while a question about coins is open, so nobody starts a game the other thinks is for coins. */
internal fun coinsOpen(coins: Int, state: String?, started: Boolean) = coins > 0 && state == "asked" && !started

/** Why a Coin match can't be made now, or null. */
internal fun coinsNo(info: CoinMatchInfo?, error: String?): String? = when {
    error != null && info == null -> error
    info == null -> "Loading…"
    info.most <= 0 -> "Coin matches are turned off right now."
    info.left <= 0 -> "That was enough Coin matches for today. Play a normal game!"
    info.balance <= 0 -> "You need a few coins first. A friend can send you some."
    else -> null
}

/** How many coins: any number up to what you have. No amounts are suggested (the owner's wish). [text] is what stands in the box. */
@Composable
internal fun MatchAmount(info: CoinMatchInfo, text: String, label: String = "Coins each", onText: (String) -> Unit) {
    val top = minOf(info.most.toLong(), info.balance)
    val n = text.toLongOrNull() ?: 0
    OutlinedTextField(text, { v -> onText(v.filter { it in '0'..'9' }.take(10).trimStart('0')) }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
        leadingIcon = { CoinMark(24.dp) }, label = { Text(label) }, isError = n > top, textStyle = MaterialTheme.typography.titleLarge,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        supportingText = { Text(when {
            n > info.balance -> "You have ${coins(info.balance)}"
            n > info.most -> "At most ${coins(info.most.toLong())}"
            n > info.balance / 2 && n > 0 -> "More than half of your ${coins(info.balance)} coins"
            else -> "You have ${coins(info.balance)} coins"
        }) })
}
/** What was typed, when it can be put in. */
internal fun matchAmount(info: CoinMatchInfo, text: String): Int? = text.toLongOrNull()?.takeIf { it in 1..minOf(info.most.toLong(), info.balance) }?.toInt()

/** Coin match: each puts in the same coins, the winner takes both parts. */
@Composable
internal fun CoinMatchLine(id: String, coins: Int, state: String?, by: String?, winner: String?, me: String, them: String, can: Boolean, theirTurn: Boolean, updatedAt: String?, quick: Boolean, onChanged: () -> Unit) {
    val step = coinStep(coins, state, by, me, winner, can)
    var asking by remember(id) { mutableStateOf(AskCoins.game == id && step == CoinStep.Offer) }
    LaunchedEffect(id) { if (AskCoins.game == id) AskCoins.game = null }
    // what you have, to say so before you try to put in more
    var have by remember(id) { mutableStateOf<Long?>(null) }
    LaunchedEffect(id, step) { if (step == CoinStep.Question) runCatching { Repo.coinMatchInfo() }.onSuccess { have = it.balance } }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var now by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(updatedAt, step) { while (step == CoinStep.On) { now = java.time.Instant.now(); kotlinx.coroutines.delay(15_000) } }
    fun act(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { runCatching { work() }.onFailure { AppState.toast(Errors.message(it)) }; onChanged(); busy = false }
    }
    if (step != CoinStep.None) CoinMatchCard(step, coins, them, busy, have,
        onAsk = { asking = true }, onUndo = { act { Repo.coinMatch(id, 0, null) } },
        onYes = { act { Repo.coinMatch(id, coins, true) } }, onNo = { act { Repo.coinMatch(id, null, false) } },
        // nobody can keep the coins locked by not playing: after a while the other wins (the database decides when)
        onClaim = if (step == CoinStep.On && theirTurn && parseInstant(updatedAt)?.isBefore(now.minusSeconds(if (quick) 305 else 86_460)) == true) ({ act { Repo.claimGame(id) } }) else null, quick = quick)
    if (asking) AskCoinMatch(them, answer = step == CoinStep.Question, onDismiss = { asking = false }) { n -> asking = false; act { Repo.coinMatch(id, n, null) } }
}

@Composable
internal fun CoinMatchCard(step: CoinStep, coins: Int, them: String, busy: Boolean, have: Long?, onAsk: () -> Unit, onUndo: () -> Unit, onYes: () -> Unit, onNo: () -> Unit, onClaim: (() -> Unit)?, quick: Boolean = false) {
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
                    CoinStep.On -> "Coin match · ${coins(2L * coins)} coins"
                    CoinStep.Won -> "You won ${coins(2L * coins)} coins"
                    CoinStep.Lost -> "$them won ${coins(2L * coins)} coins"
                    else -> "Coins given back"
                }, fontWeight = FontWeight.SemiBold)
                Text(when (step) {
                    CoinStep.Offer -> "Both put in the same coins, the winner takes all."
                    CoinStep.Waiting -> "${coins(coins.toLong())} coins each. Waiting for $them to say yes or name another amount. Undo to just play."
                    CoinStep.Question -> "${coins(coins.toLong())} coins from each of you, the winner takes ${coins(2L * coins)}." + if (have != null && have < coins) " You have ${coins(have)}, so name a smaller amount." else ""
                    CoinStep.On -> "The winner takes them all, in a draw you both get yours back. Who gives up or doesn't play for ${if (quick) "5 minutes" else "a day"} loses them."
                    CoinStep.Won, CoinStep.Lost -> "${coins(coins.toLong())} from each of you."
                    else -> "Nobody won, so you both got your ${coins(coins.toLong())} back."
                }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (step == CoinStep.Waiting) TextButton(onClick = onUndo, enabled = !busy) { Text("Undo") }
        }
        if (step == CoinStep.Question) {
            val enough = have == null || have >= coins
            Button(onClick = if (enough) onYes else onAsk, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text(if (enough) "Put in ${coins(coins.toLong())}" else "Another amount") }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (enough) OutlinedButton(onClick = onAsk, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Another amount", maxLines = 1) }
                OutlinedButton(onClick = onNo, enabled = !busy, modifier = Modifier.weight(1f)) { Text("No, just play", maxLines = 1) }
            }
        }
        if (onClaim != null) TextButton(onClick = onClaim, enabled = !busy) { Text("$them stopped playing · end the game and win") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AskCoinMatch(them: String, answer: Boolean, onDismiss: () -> Unit, onAsk: (Int) -> Unit) {
    val (info, error) = coinMatchInfo()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CoinMatchChoices(info, error, if (answer) "Another amount" else "How many coins?",
            if (answer) "$them sees your amount and can say yes." else "You and $them each put in the same coins. $them can say yes or name another amount.", "Ask $them", onAsk = onAsk)
    }
}

/** Somebody new: there is no talking it over, so each says the most they would put in and the smaller one counts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AskMostCoins(onDismiss: () -> Unit, onFind: (Int) -> Unit) {
    val (info, error) = coinMatchInfo()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CoinMatchChoices(info, error, "What is the most you'd put in?", "The other player says theirs too, and the smaller one counts for both. You never put in more than this.", "Find a player", "At most", onFind)
    }
}

@Composable
private fun coinMatchInfo(): Pair<CoinMatchInfo?, String?> {
    var info by remember { mutableStateOf<CoinMatchInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { runCatching { Repo.coinMatchInfo() }.onSuccess { info = it }.onFailure { error = Errors.message(it) } }
    return info to error
}

@Composable
internal fun CoinMatchChoices(info: CoinMatchInfo?, error: String?, title: String, words: String, button: String, label: String = "Coins each", onAsk: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.lg).padding(bottom = Space.lg)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(words, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = Space.md))
        val no = coinsNo(info, error)
        if (no != null || info == null) { Text(no.orEmpty()); return@Column }
        var text by remember { mutableStateOf("") }
        MatchAmount(info, text, label) { text = it }
        val n = matchAmount(info, text)
        Button(onClick = { n?.let(onAsk) }, enabled = n != null, modifier = Modifier.padding(top = Space.md).fillMaxWidth()) { Text(button) }
        if (leftToday(info.left).isNotEmpty()) Text(leftToday(info.left), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.sm))
    }
}

/** Empty when there is no limit (the server says 1000000 then). */
internal fun leftToday(left: Int) = if (left > 1000) "" else "${coins(left.toLong())} Coin ${if (left == 1) "match" else "matches"} left today"
