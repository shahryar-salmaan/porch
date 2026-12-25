package com.porch.app.data

import kotlinx.serialization.Serializable

/** What `my_chats_since` answers (database update 133): the chats that differ from the ones we have, and those that left. */
@Serializable
internal data class ChatChanges(
    val rows: List<ChatSummary> = emptyList(),
    val marks: Map<String, String> = emptyMap(),
    val gone: List<String> = emptyList(),
)

/** The chats list as last sent, with each chat's mark, so only what changed has to be downloaded. */
internal data class KnownChats(val owner: String, val chats: List<ChatSummary> = emptyList(), val marks: Map<String, String> = emptyMap()) {
    /** Requests wait at the bottom; then the newest first (as the server sorts them; the same in changedChats.js). */
    fun with(new: ChatChanges): KnownChats {
        if (new.rows.isEmpty() && new.gone.isEmpty()) return this
        val out = new.gone.toSet() + new.rows.map { it.id }
        val list = (chats.filter { it.id !in out } + new.rows)
            .sortedWith(compareBy<ChatSummary> { it.requestState == "pending" }.thenByDescending { it.lastMessageAt.orEmpty() })
        return copy(chats = list, marks = marks - out + new.marks)
    }
}
