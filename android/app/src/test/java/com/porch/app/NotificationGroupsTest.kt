package com.porch.app

import com.porch.app.data.NotificationRow
import com.porch.app.ui.people.groupNotifications
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationGroupsTest {
    private fun n(id: Long, kind: String, post: Long? = null) = NotificationRow(id = id, kind = kind, createdAt = "2026-12-22T10:00:00Z", postId = post)

    @Test fun likesOnOnePostBecomeOneRow() {
        val g = groupNotifications(listOf(n(5, "like", 1), n(4, "comment", 1), n(3, "like", 1), n(2, "like", 2), n(1, "mention", 1)))
        assertEquals(listOf(listOf(5L, 3L), listOf(4L), listOf(2L), listOf(1L)), g.map { r -> r.map { it.id } })
    }

    @Test fun followsGroupAndOthersStayAlone() {
        val g = groupNotifications(listOf(n(3, "follow"), n(2, "friend_request"), n(1, "follow")))
        assertEquals(listOf(listOf(3L, 1L), listOf(2L)), g.map { r -> r.map { it.id } })
    }
}
