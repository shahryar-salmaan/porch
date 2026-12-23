package com.porch.app.data

import android.os.SystemClock
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Remembers which posts you saw in the feed and how long they were on screen,
 * so "For you" can show posts people enjoy and move ones you've seen down.
 * Only the post id and time are sent (database update 027); only you can read your own rows.
 */
object PostViews {
    private val lock = Any()
    private val shown = mutableMapOf<Long, Long>()    // id -> when it came on screen
    private val pending = mutableMapOf<Long, Long>()  // id -> ms on screen, not sent yet
    private var lastFlush = SystemClock.elapsedRealtime()
    @Volatile private var off = false

    private fun leave(id: Long, now: Long) {
        val since = shown.remove(id) ?: return
        val ms = now - since
        if (ms >= 800) pending[id] = (pending[id] ?: 0L) + ms   // a quick scroll past isn't a view
    }

    /** The posts that are now mostly on screen. */
    fun update(visible: Set<Long>) {
        if (off || ViewAs.on) return
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            (shown.keys - visible).forEach { leave(it, now) }
            visible.forEach { if (it !in shown) shown[it] = now }
        }
    }

    /** The app went to the background, or the feed closed. */
    fun pause() = update(emptySet())

    /** Sends what was seen; [feedOpen] says the feed was on screen since the last call. */
    suspend fun flush(feedOpen: Boolean) {
        if (off || ViewAs.on) return
        val now = SystemClock.elapsedRealtime()
        val (items, seconds) = synchronized(lock) {
            // close the time so far for posts still on screen, and keep counting
            shown.keys.toList().forEach { leave(it, now); shown[it] = now }
            val batch = pending.entries.take(100).map { it.key to it.value }
            batch.forEach { pending.remove(it.first) }
            val s = if (feedOpen) ((now - lastFlush) / 1000).coerceIn(0, 120) else 0
            lastFlush = now
            batch to s
        }
        if (items.isEmpty() && seconds == 0L) return
        try {
            Repo.recordPostViews(buildJsonObject {
                put("p_items", buildJsonArray {
                    items.forEach { (id, ms) -> add(buildJsonObject { put("id", id); put("ms", ms.coerceAtMost(60000)) }) }
                })
                put("p_seconds", seconds)
            })
        } catch (e: Exception) {
            if ((e.message ?: "").contains("record_post_views")) off = true   // database without update 027
        }
    }

    /** Another person is on screen now: what was on screen before isn't counted for them. */
    fun forget() { synchronized(lock) { shown.clear() } }

    fun resetClock() { synchronized(lock) { lastFlush = SystemClock.elapsedRealtime() } }
}
