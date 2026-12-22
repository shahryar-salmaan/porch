package com.porch.app.data

import java.util.concurrent.atomic.AtomicInteger

internal object CounterRefresh {
    const val NOTIFICATIONS = 1
    const val CHATS = 2
    const val FRIENDS = 4
    const val ALL = 7
}

/** Keep all distinct invalidations when several Realtime events are coalesced. */
internal class PendingCounterRefresh {
    private val mask = AtomicInteger(0)

    fun add(flags: Int) { mask.getAndUpdate { it or flags } }
    fun take(): Int = mask.getAndSet(0)
}
