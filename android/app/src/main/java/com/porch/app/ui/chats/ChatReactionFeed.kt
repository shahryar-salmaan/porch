package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import com.porch.app.data.AppState
import com.porch.app.data.Backend
import com.porch.app.data.ReactionsAsked
import com.porch.app.data.ViewAs
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

internal class ReactionFeed {
    val asked = ReactionsAsked()
    var revision by mutableIntStateOf(0)
        private set

    fun changed(id: Long?) {
        asked.changed(id)
        revision++
    }
}

/** Only the visible conversation displays reactions. Keep the list connection independent. */
@Composable
internal fun rememberReactionFeed(chatId: String, profile: String): ReactionFeed {
    val feed = remember(chatId, profile) { ReactionFeed() }
    val scope = rememberCoroutineScope()
    LifecycleStartEffect(feed) {
        if (!Backend.isConfigured || ViewAs.on) return@LifecycleStartEffect onStopOrDispose { }
        val channel = Backend.client.channel("reactions-${java.util.UUID.randomUUID()}")
        val changes = channel.postgresChangeFlow<PostgresAction>(schema = "public") {
            table = "message_reactions"
            filter = "chat_id=eq.$chatId"
        }
        val job = scope.launch {
            launch(start = CoroutineStart.UNDISPATCHED) {
                changes.collect { action ->
                    val row = when (action) {
                        is PostgresAction.Insert -> action.record
                        is PostgresAction.Update -> action.record
                        is PostgresAction.Delete -> action.oldRecord
                        else -> null
                    }
                    feed.changed((row?.get("message_id") as? JsonPrimitive)?.longOrNull)
                }
            }
            launch(start = CoroutineStart.UNDISPATCHED) {
                var joined = false
                channel.status.collect {
                    if (it == RealtimeChannel.Status.SUBSCRIBED) {
                        if (joined) feed.changed(null)
                        joined = true
                    }
                }
            }
            runCatching { channel.subscribe() }
        }
        onStopOrDispose {
            job.cancel()
            AppState.finish { runCatching { Backend.client.realtime.removeChannel(channel) } }
        }
    }
    return feed
}
