package com.porch.app.ui.chats

import com.porch.app.data.ChatSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatFilterTest {
    private val conversations = listOf(
        ChatSummary(id = "friend", kind = "direct", unread = 2),
        ChatSummary(id = "group", kind = "group", unread = 1),
        ChatSummary(id = "new-group", kind = "group"),
        ChatSummary(id = "request", kind = "direct", unread = 3, requestState = "pending"),
        ChatSummary(id = "read", kind = "direct"),
    )

    @Test
    fun allKeepsInboxOrderAndLeavesRequestsSeparate() {
        assertEquals(listOf("friend", "group", "new-group", "read"), ids(ChatFilter.All))
    }

    @Test
    fun unreadCountsConversationsAndExcludesRequests() {
        assertEquals(listOf("friend", "group"), ids(ChatFilter.Unread))
    }

    @Test
    fun groupsIncludesNewGroupsWithoutMessages() {
        assertEquals(listOf("group", "new-group"), ids(ChatFilter.Groups))
    }

    private fun ids(filter: ChatFilter) = conversations.filter(filter::includes).map { it.id }
}
