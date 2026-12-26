package com.porch.app.ui.apps

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.GameSaid
import com.porch.app.data.Profile
import com.porch.app.data.Repo
import com.porch.app.data.parseInstant
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The ready-made lines of a quick match (update 141): a stranger can't send words of their own. */
internal val QUICK_LINES = listOf(
    "hi" to "Hi 👋", "good_luck" to "Good luck 🍀", "good_move" to "Good move 👏", "wow" to "Wow 😮", "haha" to "Haha 😂",
    "oops" to "Oops 🙈", "your_turn" to "Your turn ⏳", "good_game" to "Good game 🤝", "again" to "One more? 🔁",
)
/** Unknown lines (from a newer app) show nothing. */
internal fun quickLine(code: String?): String? = QUICK_LINES.firstOrNull { it.first == code }?.second

/** A line is shown for a short while, not again each time the game is opened. */
internal fun freshLine(said: GameSaid?, me: String, now: java.time.Instant = java.time.Instant.now()): Boolean =
    said != null && said.by != me && quickLine(said.say) != null && parseInstant(said.at)?.isAfter(now.minusSeconds(45)) == true

/** Has the other player been gone for two minutes on their turn? The database decides; this only shows the button. */
internal fun walkedAway(updatedAt: String?, now: java.time.Instant = java.time.Instant.now()): Boolean =
    parseInstant(updatedAt)?.isBefore(now.minusSeconds(124)) == true

/** "Play now" on top of the Games screen: a game with whoever is waiting, nobody to invite. */
@Composable
internal fun PlayNow(onOpen: (String) -> Unit) {
    Column(Modifier.padding(start = Space.lg, end = Space.lg, top = Space.sm).fillMaxWidth().clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.primaryContainer).padding(Space.md)) {
        Text("Play now", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text("Pick a game and we find someone to play with. No invitation needed.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f), modifier = Modifier.padding(top = 2.dp, bottom = Space.md))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ludo", "chess", "tictactoe", "four").forEach { kind ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
                    .clickable(onClickLabel = "Find someone to play") { onOpen("find:$kind") }.padding(vertical = 10.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    MiniBoard(kind)
                    Text(if (kind == "four") "Four" else gameName(kind), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

/**
 * Waiting for someone who wants the same game. After a while you can play the phone; the search goes on.
 * [play] shows a game (a found one, or "solo:..."), so back from it leaves the search too.
 */
@Composable
internal fun QuickMatch(kind: String, onBack: () -> Unit, play: @Composable (id: String, onBack: () -> Unit) -> Unit) {
    var found by rememberSaveable { mutableStateOf<String?>(null) }
    var playing by rememberSaveable { mutableStateOf(false) }      // opened the game that was found
    var solo by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var seconds by rememberSaveable { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    fun gameId(id: String) = if (kind == "ludo") "ludo:$id" else id

    // only while Porch is on the screen: someone who left isn't matched
    LaunchedEffect(attempt) {
        if (found != null) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var new = true; var missed = 0
            while (found == null && problem == null) {
                runCatching { Repo.findGame(kind, new) }
                    .onSuccess { id -> new = false; missed = 0; if (id != null) { found = id; if (!solo) playing = true } }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; if (++missed >= 3) problem = Errors.message(it) }
                delay(3_000)
            }
        }
    }
    LaunchedEffect(attempt) { while (found == null) { delay(1_000); seconds++ } }
    DisposableEffect(Unit) {
        onDispose {
            // leaving: stop waiting; a game found in that very moment is cancelled, so nobody waits for you
            if (!playing) AppState.finish {
                runCatching { (Repo.stopFinding() ?: found)?.let { if (kind == "ludo") Repo.ludoLeave(it) else Repo.resignGame(it) } }
            }
        }
    }
    val id = found
    if (id != null && playing) { play(gameId(id), onBack); return }
    if (solo) {
        Box(Modifier.fillMaxSize()) {
            play("solo:$kind") { solo = false }
            // over the phone game: still looking, or somebody is here
            androidx.compose.material3.Surface(
                Modifier.align(Alignment.BottomCenter).padding(Space.md).padding(bottom = Space.lg), shape = RoundedCornerShape(24.dp), shadowElevation = 6.dp,
                color = if (id != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Row(Modifier.padding(start = Space.lg, end = Space.sm).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (id != null) "Someone wants to play!" else if (problem != null) "Stopped looking" else "Still looking for someone…", fontWeight = FontWeight.SemiBold,
                        color = if (id != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                    if (id != null) TextButton(onClick = { playing = true }) { Text("Play", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold) }
                    else Spacer(Modifier.width(Space.sm))
                }
            }
        }
        return
    }
    Looking(kind, seconds, problem, onBack, onSolo = { solo = true }, onRetry = { problem = null; seconds = 0; attempt++ })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Looking(kind: String, seconds: Int, problem: String?, onBack: () -> Unit, onSolo: () -> Unit, onRetry: () -> Unit) {
    Scaffold(topBar = {
        TopAppBar(navigationIcon = { IconButton(onClick = onBack) { Icon(PorchIcons.Back, "Back") } }, title = { Text(gameName(kind), fontWeight = FontWeight.Bold) })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(Space.lg), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
                if (problem == null) Ripples()
                Box(Modifier.size(96.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) { MiniBoard(kind) }
            }
            Text(problem ?: if (seconds < 20) "Finding someone to play…" else "Nobody is waiting yet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = Space.lg))
            Text(
                if (problem != null) "Check your connection and try again."
                else if (seconds < 20) "It starts by itself as soon as someone joins."
                else "Play the phone while you wait. We keep looking and tell you when someone is here.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp, bottom = Space.lg),
            )
            if (problem != null) Button(onClick = onRetry) { Text("Try again") }
            else if (seconds >= 20) Button(onClick = onSolo) { Text("Play the phone meanwhile") }
            TextButton(onClick = onBack, modifier = Modifier.padding(top = Space.sm)) { Text("Stop looking") }
        }
    }
}

@Composable
private fun Ripples() {
    val go = rememberInfiniteTransition(label = "looking")
    val color = MaterialTheme.colorScheme.primary
    repeat(2) { k ->
        val t by go.animateFloat(0f, 1f, infiniteRepeatable(tween(2200), RepeatMode.Restart, androidx.compose.animation.core.StartOffset(k * 1100)), label = "ring")
        Box(Modifier.size(180.dp).graphicsLayer { scaleX = 0.5f + t * 0.5f; scaleY = scaleX; alpha = (1f - t) * 0.28f }.clip(CircleShape).background(color))
    }
}

/** Under the board of a quick match: what they said, the ready-made lines, and a way out when they left. */
@Composable
internal fun QuickTalk(id: String, said: GameSaid?, me: String, other: Profile?, theirTurn: Boolean, playing: Boolean, updatedAt: String?, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var mine by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(java.time.Instant.now()) }
    LaunchedEffect(said, updatedAt) { while (true) { now = java.time.Instant.now(); delay(5_000) } }
    LaunchedEffect(mine) { if (mine != null) { delay(6_000); mine = null } }
    val theirs = if (freshLine(said, me, now)) quickLine(said?.say) else null
    Column(Modifier.fillMaxWidth().padding(top = Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
        // keeps its height, so nothing jumps when someone says something
        Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
            if (theirs != null) {
                Avatar(other?.avatarUrl, other?.displayName ?: "", 28.dp)
                Spacer(Modifier.width(8.dp))
                Said(theirs, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.weight(1f))
            mine?.let { Said(it, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK_LINES.forEach { (code, words) ->
                Box(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(enabled = !busy) {
                    busy = true; mine = words
                    scope.launch {
                        runCatching { Repo.sayInGame(id, code) }.onSuccess { onChanged(); delay(1_500) }.onFailure { mine = null; AppState.toast(Errors.message(it)) }
                        busy = false
                    }
                }.padding(horizontal = 14.dp, vertical = 9.dp)) { Text(words, style = MaterialTheme.typography.bodyMedium, maxLines = 1) }
            }
        }
        if (playing && theirTurn && walkedAway(updatedAt, now)) OutlinedButton(modifier = Modifier.padding(top = Space.md), onClick = {
            scope.launch { runCatching { Repo.claimGame(id) }.onSuccess { onChanged() }.onFailure { AppState.toast(Errors.message(it)) } }
        }) { Text("${other?.displayName ?: "They"} left · end the game") }
    }
}

@Composable
private fun Said(words: String, back: Color, ink: Color) =
    Text(words, color = ink, maxLines = 1, fontWeight = FontWeight.Medium, modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(back).padding(horizontal = 14.dp, vertical = 8.dp))

/** After a quick match: someone new, or get to know this one (their profile has Add friend, Report and Block). */
@Composable
internal fun AfterQuickMatch(kind: String, other: Profile?, onOpenProfile: (String) -> Unit, onOpenGame: (String) -> Unit) {
    Row(Modifier.padding(top = Space.lg), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = { onOpenGame("find:$kind") }) { Text("Play someone new") }
        if (other != null) OutlinedButton(onClick = { onOpenProfile(other.id) }) { Text("See profile") }
    }
}

/** The chat button on a game with a friend. */
@Composable
internal fun GameChatButton(onClick: () -> Unit) = IconButton(onClick = onClick) { Icon(PorchIcons.Message, "Chat") }

/** Your usual chat with this friend, over the lower part of the game. [content] is the chat itself. */
@Composable
internal fun ChatOverGame(friend: String?, onClose: () -> Unit, onOpenProfile: (String) -> Unit,
                          content: @Composable (chat: String, onBack: () -> Unit) -> Unit = { chat, back ->
                              com.porch.app.ui.chats.ChatScreen(chat, back, onOpenProfile, inBubble = true)
                          }) {
    var chat by remember(friend) { mutableStateOf<String?>(null) }
    LaunchedEffect(friend) {
        if (friend != null) runCatching { Repo.startDirectChat(friend) }.onSuccess { chat = it }.onFailure { AppState.toast(Errors.message(it)); onClose() }
    }
    BackHandler(enabled = friend != null, onBack = onClose)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(friend != null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close the chat", onClick = onClose))
        }
        val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        AnimatedVisibility(friend != null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            // with the keyboard up it needs the room of the board too
            Box(Modifier.fillMaxWidth().fillMaxHeight(if (typing) 0.92f else 0.6f).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(MaterialTheme.colorScheme.surface).consumeWindowInsets(WindowInsets.statusBars)) {
                chat?.let { content(it, onClose) }
            }
        }
    }
}
