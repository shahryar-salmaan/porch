package com.porch.app.ui.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.porch.app.data.ChatMember
import com.porch.app.data.MentionSuggestion
import com.porch.app.data.Mentioning
import com.porch.app.data.Message

/**
 * Who can be mentioned in a chat: its members, straight from the phone, so they show at once. Those who wrote last come
 * first: they are the ones you mean most of the time.
 */
@Composable
internal fun rememberMentionPeople(members: List<ChatMember>, messages: List<Message>, meId: String): List<MentionSuggestion> {
    val lately by remember(messages) { derivedStateOf { messages.takeLast(80).asReversed().mapNotNull { it.senderId }.distinct() } }
    return remember(members, meId, lately) {
        Mentioning.latelyFirst(members.mapNotNull { m -> m.profile?.takeIf { it.id != meId && it.username.isNotBlank() } }
            .map { MentionSuggestion(it.id, it.username, it.displayName.ifBlank { it.username }, it.avatarUrl, it.verified) }
            .sortedBy { it.displayName.lowercase() }, lately)
    }
}
