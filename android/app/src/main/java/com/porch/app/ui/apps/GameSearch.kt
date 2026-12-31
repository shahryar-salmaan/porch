package com.porch.app.ui.apps

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.ViewAs
import com.porch.app.notify.ChatHeads
import com.porch.app.ui.components.PorchIcons
import com.porch.app.ui.components.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One search for somebody who wants the same game. Times are the phone's own clock. */
data class Search(val kind: String, val began: Long, val found: String? = null, val foundAt: Long = 0, val problem: String? = null,
    /** Looking for a Coin match: the most this person wants to put in. 0: a normal game. */
    val coins: Int = 0)

/** The address of a search: "find:ludo", or "find:ludo:500" for a Coin match. */
internal fun findId(kind: String, coins: Int = 0) = if (coins > 0) "find:$kind:$coins" else "find:$kind"

/**
 * Looking for somebody to play with goes on while you do other things in Porch (the owner's wish): it isn't tied to the game's screen.
 * It pauses when Porch isn't on screen, so nobody is matched with someone who left.
 */
object GameSearch {
    private const val LONGEST = 20 * 60_000L
    /** How long the found one waits for you to press Play. */
    const val WAIT = 40_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val _now = MutableStateFlow<Search?>(null)
    val now: StateFlow<Search?> = _now.asStateFlow()
    /** The screen of the search itself is open: the bubble isn't needed. */
    val screens = MutableStateFlow(0)
    /** Where the person put the bubble. */
    internal var place by mutableStateOf<Offset?>(null)

    // (tests put their own in)
    internal var find: suspend (String, Boolean, Int) -> String? = { k, new, c -> if (c > 0) Repo.findCoinMatch(k, c, new) else Repo.findGame(k, new) }
    internal var stopFinding: suspend () -> String? = { Repo.stopFinding() }
    internal var leave: suspend (String, String) -> Unit = { k, id -> if (k == "ludo") Repo.ludoLeave(id) else Repo.resignGame(id) }
    internal var clock: () -> Long = SystemClock::elapsedRealtime

    /** Starts looking, or goes on when this game is looked for already. */
    fun look(kind: String, coins: Int = 0) {
        val s = _now.value
        if (s?.kind == kind && s.coins == coins && s.problem == null) return
        // the server has one search per person; the first question ("new") ends the one before
        if (s?.found != null) stop()
        job?.cancel()
        val mine = Search(kind, clock(), coins = coins)
        _now.value = mine
        val who = AppState.me?.id
        job = scope.launch {
            var new = true; var missed = 0
            while (true) {
                val s = _now.value ?: return@launch
                if (AppState.me?.id != who || ViewAs.on) { _now.value = null; return@launch }   // another account or profile now
                if (s.found != null) {
                    if (clock() - s.foundAt < WAIT) { delay(1_000); continue }
                    _now.value = s.copy(found = null); new = true   // they waited long enough; look for the next one
                    s.found.let { id -> runCatching { leave(kind, id) } }
                    continue
                }
                if (!ChatHeads.inUse.value) { if (withTimeoutOrNull(LONGEST) { ChatHeads.inUse.first { it } } == null) { _now.value = null; return@launch }; continue }
                if (clock() - s.began > LONGEST) { end("Nobody came this time"); return@launch }
                try {
                    val id = find(kind, new, coins)
                    new = false; missed = 0
                    if (id != null) _now.value = s.copy(found = id, foundAt = clock())
                } catch (e: CancellationException) { throw e } catch (e: Exception) { if (++missed >= 3) { end(Errors.message(e)); return@launch } }
                // often at first; the server forgets a search after twelve seconds without a question
                delay(if (clock() - s.began < 60_000) 3_000 else 6_000)
            }
        }
    }

    private fun end(why: String) {
        _now.value = _now.value?.copy(problem = why)
        AppState.finish { runCatching { stopFinding() } }
        if (screens.value == 0) { AppState.toast("Stopped looking for a game. $why."); _now.value = null }
    }

    /** You play the one that was found: the search is over. */
    fun take(): String? { val id = _now.value?.found ?: return null; job?.cancel(); _now.value = null; return id }

    /** Stop. A game found in that very moment is cancelled, so nobody waits for you. */
    fun stop() {
        val s = _now.value ?: return
        job?.cancel(); _now.value = null
        AppState.finish { runCatching { (stopFinding() ?: s.found)?.let { leave(s.kind, it) } } }
    }
}

/** Over the rest of Porch: "still looking", or "someone wants to play". [onOpen] opens the search's own screen. */
@Composable
internal fun GameSearchBubble(onOpen: (String) -> Unit) {
    val s by GameSearch.now.collectAsState()
    val screens by GameSearch.screens.collectAsState()
    val now = s?.takeIf { screens == 0 && it.problem == null } ?: return
    var time by remember { mutableLongStateOf(GameSearch.clock()) }
    LaunchedEffect(Unit) { while (true) { time = GameSearch.clock(); delay(1_000) } }
    if (now.found != null) {
        val touch = LocalHapticFeedback.current
        LaunchedEffect(now.found) { touch.performHapticFeedback(HapticFeedbackType.LongPress) }
        Box(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp)) {
            FoundCard(now.kind, ((GameSearch.WAIT - (time - now.foundAt)) / 1000).coerceIn(0, GameSearch.WAIT / 1000).toInt(), now.coins, onPlay = { onOpen(findId(now.kind, now.coins)) }, onNo = GameSearch::stop)
        }
        return
    }
    // on the right, below the title: nothing to press is there in a chat or the feed
    DragPiece(GameSearch.place, { GameSearch.place = it }, 0.13f) { LookingPill(now.kind, ((time - now.began) / 1000).coerceAtLeast(0), now.coins, onOpen = { onOpen(findId(now.kind, now.coins)) }, onStop = GameSearch::stop) }
}

/** Something small that floats over Porch and goes where a finger drags it; first on the right, [down] part of the way down. */
@Composable
internal fun DragPiece(place: Offset?, onPlace: (Offset) -> Unit, down: Float, content: @Composable () -> Unit) {
    val put by androidx.compose.runtime.rememberUpdatedState(place)
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val room = IntSize(constraints.maxWidth, constraints.maxHeight)
        var size by remember { mutableStateOf(IntSize.Zero) }
        fun inside(o: Offset) = Offset(o.x.coerceIn(0f, (room.width - size.width).coerceAtLeast(0).toFloat()), o.y.coerceIn(0f, (room.height - size.height).coerceAtLeast(0).toFloat()))
        val first = Offset(room.width.toFloat(), room.height * down)
        val at = inside(place ?: first)
        Box(Modifier.offset { IntOffset(at.x.toInt(), at.y.toInt()) }.onSizeChanged { size = it }.pointerInput(room) {
            detectDragGestures { change, by -> change.consume(); onPlace(inside(inside(put ?: first) + by)) }
        }.padding(8.dp)) { content() }
    }
}

@Composable
private fun SmallBoard(kind: String, size: Int) = Box(Modifier.size(size.dp).clip(RoundedCornerShape((size / 4).dp)).background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
    Box(Modifier.requiredSize(56.dp).graphicsLayer { scaleX = (size - 6) / 56f; scaleY = scaleX }) { MiniBoard(kind) }
}

@Composable
internal fun LookingPill(kind: String, seconds: Long, coins: Int = 0, onOpen: () -> Unit, onStop: () -> Unit) {
    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 6.dp) {
        Row(Modifier.clickable(onClickLabel = "Open the search", onClick = onOpen).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallBoard(kind, 34)
            Column(Modifier.padding(start = 9.dp, top = 8.dp, bottom = 8.dp)) {
                Text(if (coins > 0) "Coin match…" else "Still looking…", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${gameName(kind)} · ${com.porch.app.calls.callTime(seconds)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.7f), maxLines = 1)
            }
            IconButton(onClick = onStop) { Icon(PorchIcons.Close, "Stop looking", Modifier.size(18.dp)) }
        }
    }
}

@Composable
internal fun FoundCard(kind: String, left: Int, coins: Int = 0, onPlay: () -> Unit, onNo: () -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallBoard(kind, 44)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(if (coins > 0) "Coin match found!" else "Player found!", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("${gameName(kind)} · waiting $left s", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.7f), maxLines = 1)
            }
            Button(onClick = onPlay, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.inverseOnSurface, contentColor = MaterialTheme.colorScheme.inverseSurface)) { Text("Play", fontWeight = FontWeight.Bold) }
            IconButton(onClick = onNo) { Icon(PorchIcons.Close, "Not now", Modifier.size(18.dp)) }
        }
    }
}
