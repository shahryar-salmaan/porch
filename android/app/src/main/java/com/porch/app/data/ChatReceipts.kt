package com.porch.app.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One row of chat_members as live updates send it: who has read what, and that person's settings in the chat. */
@Serializable
data class MemberRow(
    @SerialName("chat_id") val chatId: String,
    @SerialName("profile_id") val profileId: String,
    val role: String = "member",
    @SerialName("last_read_id") val lastReadId: Long,
    @SerialName("last_delivered_id") val lastDeliveredId: Long = 0,
    val nickname: String? = null,
    @SerialName("muted_until") val mutedUntil: String? = null,
    @SerialName("cleared_id") val clearedId: Long = 0,
    @SerialName("request_state") val requestState: String = "open",
    val hidden: Boolean = false,
) {
    fun sameSettings(o: MemberRow) =
        copy(lastReadId = 0, lastDeliveredId = 0) == o.copy(lastReadId = 0, lastDeliveredId = 0)
}

/** Shows a live change at once, with nothing to download. Null: someone we don't have yet, so ask the server. */
internal fun List<ChatMember>.withRow(row: MemberRow): List<ChatMember>? {
    val i = indexOfFirst { it.profileId == row.profileId }
    if (i < 0) return null
    val m = this[i]
    val next = m.copy(
        role = row.role, nickname = row.nickname, mutedUntil = row.mutedUntil, requestState = row.requestState,
        // these only ever go up; live updates can arrive out of order
        lastReadId = maxOf(m.lastReadId, row.lastReadId), lastDeliveredId = maxOf(m.lastDeliveredId, row.lastDeliveredId),
        clearedId = maxOf(m.clearedId, row.clearedId),
    )
    return if (next == m) this else toMutableList().also { it[i] = next }
}

/**
 * Decides whether a chat_members change can alter the chat list. In a busy chat nearly all of them
 * are "delivered" and "read" marks, and reloading the list for each one is what made every message
 * cost a dozen requests on every open phone.
 */
internal class ReceiptBook {
    private val rows = HashMap<Pair<String, String>, MemberRow>()
    private val readHere = HashMap<String, Long>()

    /** This phone has just marked [chatId] read up to [id]: its own echo is no news. */
    @Synchronized fun markedHere(chatId: String, id: Long) { readHere[chatId] = maxOf(readHere[chatId] ?: 0, id) }

    /** [waitingForSeen]: the list may still have to show "Seen" for that chat. */
    @Synchronized fun changesList(row: MemberRow, me: String, waitingForSeen: (String) -> Boolean): Boolean {
        val before = rows.put(row.chatId to row.profileId, row)
        if (before == row) return false
        val read = before == null || row.lastReadId > before.lastReadId
        return if (row.profileId == me) {
            before == null || !row.sameSettings(before) || (read && row.lastReadId > (readHere[row.chatId] ?: 0))
        } else {
            (before != null && !row.sameSettings(before)) || (read && waitingForSeen(row.chatId))
        }
    }

    @Synchronized fun clear() { rows.clear(); readHere.clear() }
}

/**
 * One answer shared by everyone who asks about the same moment: the chat list and the unread
 * number need the same data after each message, so it is fetched once. [revision] goes up with
 * every change; an answer is only reused if it was asked for after the latest one.
 */
internal class SharedLoad<T : Any>(
    private val keepMillis: Long = 3_000,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private class Answer<T>(val key: String, val revision: Int, val at: Long, val value: T)
    private val lock = Mutex()
    @Volatile private var last: Answer<T>? = null

    suspend fun get(key: String, revision: () -> Int, load: suspend () -> T): T = lock.withLock {
        last?.takeIf { it.key == key && it.revision == revision() && now() - it.at < keepMillis }?.let { return@withLock it.value }
        val asked = revision()
        val at = now()
        load().also { last = Answer(key, asked, at, it) }
    }

    /** The newest answer for [key], however old. */
    fun latest(key: String): T? = last?.takeIf { it.key == key }?.value
    fun clear() { last = null }
}

/** Remembers up to when "your messages reached my phone" was told, so the list doesn't say it again for nothing. */
internal object Delivered {
    private var told: Pair<String, java.time.Instant>? = null

    /** True when a chat has something from somebody else newer than last time. */
    @Synchronized fun due(profileId: String, chats: List<ChatSummary>): Boolean {
        val newest = chats.filter { it.lastSender != null && it.lastSender != profileId }.mapNotNull { parseInstant(it.lastMessageAt) }.maxOrNull() ?: return false
        if (told?.let { it.first == profileId && it.second >= newest } == true) return false
        told = profileId to newest
        return true
    }
}

/** Which messages' reactions an open chat already has. */
internal class ReactionsAsked(private val now: () -> java.time.Instant = { java.time.Instant.now() }) {
    private var why: Any? = null
    private val have = HashSet<Long>()

    private val dirty = HashSet<Long>()

    fun changed(id: Long?) {
        if (id == null || id <= 0) why = null else dirty += id
    }

    fun done(why: Any, ids: Collection<Long>, visible: Set<Long> = ids.toSet()) {
        if (this.why != why) have.clear()
        this.why = why
        have += ids
        dirty.removeAll(ids.toSet())
        have.retainAll(visible)
    }

    fun needed(why: Any, messages: List<Message>): List<Long> = messages.filter { m ->
        m.id > 0 && (this.why != why || m.id in dirty || (m.id !in have &&
            parseInstant(m.createdAt)?.let { java.time.Duration.between(it, now()).abs().seconds < 60 } != true))
    }.map { it.id }

    fun covers(why: Any, messages: List<Message>) = needed(why, messages).isEmpty()
}

/** An empty answer removes the last reaction only from the messages just checked. */
internal fun Map<Long, List<MessageReaction>>.replaceReactions(
    visible: Set<Long>, ids: List<Long>, rows: List<MessageReaction>,
) = filterKeys { it in visible && it !in ids } + rows.groupBy { it.messageId }
