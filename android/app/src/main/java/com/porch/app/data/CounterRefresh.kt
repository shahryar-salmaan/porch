package com.porch.app.data

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal object CounterRefresh {
    const val NOTIFICATIONS = 1
    const val CHATS = 2
    const val FRIENDS = 4
    const val ALL = 7

    /** What a pushed notification of this [kind] can have changed. */
    fun forPush(kind: String) = if (kind.startsWith("friend")) NOTIFICATIONS or FRIENDS else NOTIFICATIONS
}

/** News that can change a screen you are looking at. Likes, comments and mentions only change the bell. */
internal fun changesScreens(kind: String?) =
    kind !in setOf("like", "repost", "comment", "comment_reply", "comment_reaction", "message_reaction", "story_reaction", "mention")

/** Runs [work] while Porch is in use; away for [grace], it stops, and starts again when you're back. */
internal suspend fun whileInUse(
    inUse: kotlinx.coroutines.flow.StateFlow<Boolean>, grace: Long, work: suspend kotlinx.coroutines.CoroutineScope.() -> Unit,
) {
    while (true) {
        inUse.first { it }
        coroutineScope {
            val job = launch { work() }
            do { inUse.first { !it } } while (withTimeoutOrNull(grace) { inUse.first { it } } != null)
            job.cancelAndJoin()
        }
    }
}

/** Keep all distinct invalidations when several Realtime events are coalesced. */
internal class PendingCounterRefresh {
    private val mask = AtomicInteger(0)

    fun add(flags: Int) { mask.getAndUpdate { it or flags } }
    fun take(): Int = mask.getAndSet(0)
}
