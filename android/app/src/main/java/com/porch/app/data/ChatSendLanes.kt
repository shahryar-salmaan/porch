package com.porch.app.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Serializes sends in one conversation without holding up an unrelated conversation. */
internal class ChatSendLanes(maxInFlight: Int) {
    private data class Lane(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val lanes = mutableMapOf<String, Lane>()
    private val permits = Semaphore(maxInFlight)

    suspend fun <T> inChat(chatId: String, block: suspend () -> T): T {
        val lane = synchronized(lanes) { lanes.getOrPut(chatId) { Lane() }.also { it.users++ } }
        try {
            return lane.mutex.withLock { block() }
        } finally {
            synchronized(lanes) { if (--lane.users == 0) lanes.remove(chatId) }
        }
    }

    suspend fun <T> sendOne(block: suspend () -> T): T = permits.withPermit { block() }
}
