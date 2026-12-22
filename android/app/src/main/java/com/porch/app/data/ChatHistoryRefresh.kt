package com.porch.app.data

/** Message changes that arrived since they were last handed over: which chats, and which had an edit or removal. */
internal data class ChatHistoryChanges(val chats: Set<String>, val edited: Set<String>, val unknown: Boolean)

/**
 * A message event must not be lost if a later non-message event wins conflation.
 * Each event remembers its chat, so only that chat refreshes (not the one you happen to have open).
 */
internal class PendingChatHistoryChange {
    private val lock = Any()
    private var chats = mutableSetOf<String>()
    private var edited = mutableSetOf<String>()
    private var unknown = false

    /** [chatId] null: the event didn't say which chat, so every open chat checks. */
    fun record(chatId: String? = null, edit: Boolean = false) = synchronized(lock) {
        if (chatId == null) unknown = true else { chats += chatId; if (edit) edited += chatId }
    }

    fun consume(): ChatHistoryChanges? = synchronized(lock) {
        if (chats.isEmpty() && !unknown) return null
        ChatHistoryChanges(chats, edited, unknown).also { chats = mutableSetOf(); edited = mutableSetOf(); unknown = false }
    }
}

/** How many times a chat's messages changed: [version] for any change, [edits] for edits and removals. */
data class ChatHistoryMark(val version: Int = 0, val edits: Int = 0) {
    operator fun plus(o: ChatHistoryMark) = ChatHistoryMark(version + o.version, edits + o.edits)
}

/** Key for changes whose chat isn't known: every chat counts them (as edits, so it checks fully). */
internal const val ANY_CHAT = "*"

internal fun applyHistoryChanges(marks: Map<String, ChatHistoryMark>, c: ChatHistoryChanges): Map<String, ChatHistoryMark> {
    val out = marks.toMutableMap()
    for (id in c.chats) {
        val m = out[id] ?: ChatHistoryMark()
        out[id] = ChatHistoryMark(m.version + 1, m.edits + if (id in c.edited) 1 else 0)
    }
    if (c.unknown) out[ANY_CHAT] = (out[ANY_CHAT] ?: ChatHistoryMark()).let { ChatHistoryMark(it.version + 1, it.edits + 1) }
    return out
}

/** This chat's changes, counting those whose chat isn't known. */
fun Map<String, ChatHistoryMark>.markFor(chatId: String): ChatHistoryMark =
    (this[chatId] ?: ChatHistoryMark()) + (this[ANY_CHAT] ?: ChatHistoryMark())

internal fun shouldRefreshChatHistory(
    loaded: Boolean,
    revision: Int,
    checkedRevision: Int,
    resumes: Int,
    checkedResume: Int,
): Boolean = loaded && (revision != checkedRevision || (resumes > 1 && resumes != checkedResume))
