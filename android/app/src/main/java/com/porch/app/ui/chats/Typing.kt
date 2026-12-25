package com.porch.app.ui.chats

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.porch.app.data.Backend
import com.porch.app.ui.components.Avatar
import com.porch.app.ui.components.Text
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcast
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/*
 * "Someone is typing…", the same way the website does it: a short live
 * message on the channel "typing:<chat>" that only says which profile is
 * typing (never what). Nothing is stored.
 *
 * "Seen" takes the same short way: "read up to message 123" goes straight to the others who have the
 * chat open, instead of waiting for the database to be changed and to tell everyone. The database is
 * still told as before (that is the one that counts); this only shows it sooner. The website does the same.
 */

class TypingState internal constructor() {
    /** profile id -> when we last heard they were typing */
    internal val who = mutableStateMapOf<String, Long>()
    /** profile id -> "I've read up to here", just heard */
    internal val seen = mutableStateMapOf<String, Heard>()
    internal var channel: RealtimeChannel? = null
    /** The live connection for this chat is ready. */
    internal var joined by mutableStateOf(false)
    private var lastSent = 0L
    private var lastSeen = 0L

    val typing: List<String> get() = who.keys.toList()

    /** Call as you type; it sends at most every 2 seconds. */
    suspend fun ping(meId: String) {
        val ch = channel ?: return
        val now = System.currentTimeMillis()
        if (now - lastSent < 2000) return
        lastSent = now
        runCatching { ch.broadcast("typing", buildJsonObject { put("id", meId) }) }
    }

    /** You emptied the message box without sending: the dots needn't stay for seconds more. */
    suspend fun stopped(meId: String) {
        val ch = channel ?: return
        if (System.currentTimeMillis() - lastSent > 5000) return
        lastSent = 0
        runCatching { ch.broadcast("stopped", buildJsonObject { put("id", meId) }) }
    }

    /** Tells the others who have this chat open that you've read up to [message]; each message once. */
    suspend fun tellSeen(meId: String, message: Long) {
        val ch = channel ?: return
        if (!joined || message <= lastSeen) return
        lastSeen = message
        runCatching { ch.broadcast("seen", buildJsonObject { put("id", meId); put("m", message) }) }
    }
}

/** Listens for typing in one chat while the screen is open. */
@Composable
fun rememberTyping(chatId: String, meId: String): TypingState {
    val state = remember(chatId) { TypingState() }
    val scope = rememberCoroutineScope()
    // Only while the chat is on screen: one put aside or in the background has nobody to show it to.
    androidx.lifecycle.compose.LifecycleStartEffect(chatId) {
        if (!Backend.isConfigured || com.porch.app.data.ViewAs.on) return@LifecycleStartEffect onStopOrDispose { }
        val ch = runCatching {
            Backend.client.channel("typing:$chatId") { broadcast { receiveOwnBroadcasts = false } }
        }.getOrNull()
        state.channel = ch
        val job = ch?.let { c ->
            scope.launch {
                launch {
                    c.broadcastFlow<JsonObject>("typing").collect { msg ->
                        val id = runCatching { msg["id"]?.jsonPrimitive?.content }.getOrNull()
                        if (id != null && id != meId) state.who[id] = System.currentTimeMillis()
                    }
                }
                launch {
                    c.broadcastFlow<JsonObject>("stopped").collect { msg ->
                        runCatching { msg["id"]?.jsonPrimitive?.content }.getOrNull()?.let { state.who.remove(it) }
                    }
                }
                launch {
                    c.broadcastFlow<JsonObject>("seen").collect { msg ->
                        val id = runCatching { msg["id"]?.jsonPrimitive?.content }.getOrNull()
                        val upTo = runCatching { msg["m"]?.jsonPrimitive?.longOrNull }.getOrNull()
                        if (id != null && id != meId && upTo != null) state.seen[id] = Heard(upTo, System.currentTimeMillis())
                    }
                }
                runCatching { c.subscribe(blockUntilSubscribed = true); state.joined = true }
            }
        }
        onStopOrDispose {
            job?.cancel()
            state.who.clear(); state.seen.clear(); state.joined = false
            state.channel = null
            ch?.let { c -> scope.launch { runCatching { Backend.client.realtime.removeChannel(c) } } }
        }
    }
    // forget people who stopped typing a few seconds ago
    LaunchedEffect(chatId) {
        while (true) {
            delay(1500)
            val now = System.currentTimeMillis()
            state.who.entries.filter { now - it.value > 4000 }.forEach { state.who.remove(it.key) }
        }
    }
    return state
}

internal data class Heard(val upTo: Long, val at: Long)

/**
 * The members with the "seen" just heard. Only for messages that are here ([newest] is the last of them),
 * only for people in the chat, and only forwards. A mark ahead of what's here waits a few seconds for the message.
 */
internal fun List<com.porch.app.data.ChatMember>.withSeen(seen: Map<String, Heard>, newest: Long, now: Long): List<com.porch.app.data.ChatMember> {
    if (seen.isEmpty() || newest <= 0) return this
    var changed = false
    val next = map { m ->
        val h = seen[m.profileId]?.takeIf { now - it.at < 10_000 } ?: return@map m
        val upTo = minOf(h.upTo, newest)
        if (m.requestState != "open" || upTo <= m.lastReadId) m else { changed = true; m.copy(lastReadId = upTo) }
    }
    return if (changed) next else this
}

/** Who shows as typing. Someone whose message just came isn't, from the same moment: the dots and the message never show together. */
internal fun stillTyping(who: Map<String, Long>, lastFrom: String?, cameAt: Long): List<String> =
    who.filter { (id, heard) -> id != lastFrom || heard > cameAt }.keys.toList()

/** How high dot [i] is (0 low, 1 high) at [beat] of the loop: one wave through the three dots, then a short rest. */
internal fun dotLift(beat: Float, i: Int): Float {
    val at = (beat - i * 0.13f) / 0.5f
    return if (at <= 0f || at >= 1f) 0f else (1f - kotlin.math.cos(at * 2f * Math.PI.toFloat())) / 2f
}

/** "Nadia is typing", "Nadia and Rafi are typing", "Nadia and 2 others are typing". The website says the same (`typing.js`). */
internal fun typingWords(names: List<String>): String = when (names.size) {
    0 -> ""
    1 -> "${names[0]} is typing"
    2 -> "${names[0]} and ${names[1]} are typing"
    else -> "${names[0]} and ${names.size - 1} others are typing"
}

/** Whether the dots carry on the last message: the same person, alone, wrote it within the last five minutes. */
internal fun dotsFollow(newest: com.porch.app.data.Message?, typers: List<String>, now: Long): Boolean {
    if (newest == null || newest.kind == "system" || typers.size != 1 || typers[0] != newest.senderId) return false
    val at = com.porch.app.data.parseInstant(newest.createdAt)?.toEpochMilli() ?: return false
    return now - at < 5 * 60_000
}

internal class Typer(val name: String, val avatarUrl: String?)

/**
 * Three dots in a bubble as tall as a one-line message, with the same space above and below as between messages.
 * [follows]: it joins the person's last message, which hands it their picture. [says]: in groups, who it is.
 * [clear]: room kept free on the right for the seen pictures.
 */
@Composable
internal fun TypingBubble(people: List<Typer>, modifier: Modifier = Modifier, follows: Boolean = false, says: Boolean = false, pop: Boolean = false, clear: androidx.compose.ui.unit.Dp = 0.dp) {
    val beat by rememberInfiniteTransition(label = "typing").animateFloat(0f, 1f,
        infiniteRepeatable(tween(1200, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart), label = "dots")
    val come = remember { androidx.compose.animation.core.Animatable(if (pop) 0f else 1f) }
    LaunchedEffect(Unit) { if (come.value < 1f) come.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 500f)) }
    val words = typingWords(people.map { it.name })
    val faces = people.take(3)
    val dot = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.fillMaxWidth().padding(top = if (follows) 0.dp else 6.dp, bottom = 6.dp).semantics(mergeDescendants = true) { contentDescription = words }, verticalAlignment = Alignment.Bottom) {
        Box(Modifier.width((36 + 16 * (faces.size - 1).coerceAtLeast(0)).dp)) {
            faces.forEachIndexed { i, p ->
                Box(Modifier.padding(start = (16 * i).dp).then(if (i > 0) Modifier.background(MaterialTheme.colorScheme.surface, CircleShape).padding(2.dp) else Modifier)) {
                    Avatar(p.avatarUrl, p.name, if (i > 0) 24.dp else 28.dp)
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Row(
            Modifier.graphicsLayer {
                val c = come.value
                scaleX = 0.5f + 0.5f * c; scaleY = scaleX; alpha = (c * 2f).coerceIn(0f, 1f)
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)
            }.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(topStart = if (follows) 5.dp else 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp))
                .heightIn(min = 37.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { i ->
                Box(
                    Modifier.size(8.dp).graphicsLayer {
                        val y = dotLift(beat, i)
                        translationY = (0.4f - y) * 4.dp.toPx(); alpha = 0.4f + 0.6f * y
                        scaleX = 0.85f + 0.15f * y; scaleY = scaleX
                    }.background(dot, CircleShape),
                )
            }
        }
        if (says) Text(words, Modifier.align(Alignment.CenterVertically).weight(1f, fill = false).padding(start = 8.dp, end = clear),
            style = MaterialTheme.typography.labelMedium, color = dot, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}
