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

/** The people of a chat with [person]'s new picture, as a message just brought it; null when it is the one we have. Nothing known: nothing changes. */
internal fun withPicture(members: List<ChatMember>, person: String?, url: String?): List<ChatMember>? {
    val p = members.firstOrNull { it.profileId == person }?.profile ?: return null
    if (url.isNullOrBlank() || p.avatarUrl == url) return null
    return members.map { if (it.profileId == person) it.copy(profile = p.copy(avatarUrl = url)) else it }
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

/** The most messages asked for at once when catching up. */
internal const val NEWS_MOST = 100

/**
 * [block]: a chat's newest messages in a row, at most [limit] asked for; [upTo]: the newest message we had before.
 * True when so much was missed that some may be missing between the two. Then the old ones must go (they load again
 * when you scroll up): the chat opens on what is new, and never hides a hole in the middle.
 */
internal fun leavesHole(block: List<Message>, limit: Int, upTo: Long): Boolean = block.size >= limit && block.first().id > upTo

/** [have] and the [block] of newer ones together, without a hole. */
internal fun joinNews(have: List<Message>, block: List<Message>, limit: Int, upTo: Long): List<Message> {
    val kept = if (leavesHole(block, limit, upTo)) have.filter { it.id < 0 || it.id >= block.first().id } else have
    return (kept + block).associateBy { it.id }.values.sortedBy { it.id }
}

/**
 * A chat that isn't on screen writes down what it has ([mine]) while the copy ([copy]) already holds newer messages,
 * which came in by push: those stay. (A "seen" from the other side was enough to write the old ones over them, and
 * the chat opened without the new message.)
 */
internal fun keepNewer(mine: List<Message>, copy: List<Message>): List<Message> {
    val last = mine.lastOrNull()?.id ?: return copy
    val newer = copy.filter { it.id > last }
    return when {
        newer.isEmpty() -> mine
        newer.size == copy.size -> copy   // so much came in that the old ones were let go: no hole in the middle
        else -> mine + newer
    }
}
