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
import kotlinx.serialization.json.put

/*
 * "Someone is typing…", the same way the website does it: a short live
 * message on the channel "typing:<chat>" that only says which profile is
 * typing (never what). Nothing is stored.
 */

class TypingState internal constructor() {
    /** profile id -> when we last heard they were typing */
    internal val who = mutableStateMapOf<String, Long>()
    internal var channel: RealtimeChannel? = null
    private var lastSent = 0L

    val typing: List<String> get() = who.keys.toList()

    /** Call as you type; it sends at most every 2 seconds. */
    suspend fun ping(meId: String) {
        val ch = channel ?: return
        val now = System.currentTimeMillis()
        if (now - lastSent < 2000) return
        lastSent = now
        runCatching { ch.broadcast("typing", buildJsonObject { put("id", meId) }) }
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
                runCatching { c.subscribe() }
            }
        }
        onStopOrDispose {
            job?.cancel()
            state.who.clear()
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

/** Who shows as typing. Someone whose message just came isn't, from the same moment: the dots and the message never show together. */
internal fun stillTyping(who: Map<String, Long>, lastFrom: String?, cameAt: Long): List<String> =
    who.filter { (id, heard) -> id != lastFrom || heard > cameAt }.keys.toList()

/** How high dot [i] is (0 low, 1 high) at [beat] of the loop: one wave through the three dots, then a short rest. */
internal fun dotLift(beat: Float, i: Int): Float {
    val at = (beat - i * 0.13f) / 0.5f
    return if (at <= 0f || at >= 1f) 0f else (1f - kotlin.math.cos(at * 2f * Math.PI.toFloat())) / 2f
}

/** A grey bubble with three dots that bounce one after another. */
@Composable
fun TypingBubble(avatarUrl: String?, name: String, modifier: Modifier = Modifier) {
    val beat by rememberInfiniteTransition(label = "typing").animateFloat(0f, 1f,
        infiniteRepeatable(tween(1200, easing = androidx.compose.animation.core.LinearEasing), RepeatMode.Restart), label = "dots")
    Row(modifier.fillMaxWidth().padding(top = 6.dp).semantics { contentDescription = "$name is typing" }, verticalAlignment = Alignment.Bottom) {
        Box(Modifier.width(36.dp)) { Avatar(avatarUrl, name, 28.dp) }
        Spacer(Modifier.width(6.dp))
        Row(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            repeat(3) { i ->
                Box(
                    Modifier.size(7.dp).graphicsLayer { val y = dotLift(beat, i); translationY = (0.5f - y) * 5.dp.toPx(); alpha = 0.45f + 0.55f * y }
                        .background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape),
                )
            }
        }
    }
}
