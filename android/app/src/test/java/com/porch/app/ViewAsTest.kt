package com.porch.app

import com.porch.app.data.ViewRule
import com.porch.app.data.viewRule
import org.junit.Assert.assertEquals
import org.junit.Test

/** The owner's read-only view: looking goes out as the viewed person, changes don't leave the phone. */
class ViewAsTest {
    private fun check(rule: ViewRule, vararg asks: String) = asks.forEach { a -> val (m, p) = a.split(' '); assertEquals(a, rule, viewRule(m, p)) }

    @Test fun `reading is done as them`() = check(ViewRule.AsThem, "GET /rest/v1/posts", "HEAD /rest/v1/notifications", "POST /rest/v1/rpc/my_chats")

    @Test fun `it says from when a mini app is shown`() {
        val dhaka = java.time.ZoneId.of("Asia/Dhaka")
        assertEquals("Only things added since 24 December 2025. Older ones stay private.", com.porch.app.ui.profile.viewedSince("notes", "2025-12-23T19:00:00.5+00:00", dhaka))
        assertEquals("Only things added since 23 December 2025. Older ones stay private, so the totals can be incomplete.", com.porch.app.ui.profile.viewedSince("wallet", "2025-12-23T09:00:00+00:00", dhaka))
        assertEquals("This starts on 1 January 2999, as announced. Older things stay private.", com.porch.app.ui.profile.viewedSince("notes", "2998-12-31T18:00:00+00:00", dhaka))
    }

    @Test fun `money from an older account shows without that account's name`() {
        fun entry(id: String, from: String, to: String? = null) = com.porch.app.data.WalletEntry(id, "p", from, if (to == null) "expense" else "transfer", 5.0, to, happenedOn = "2026-12-23")
        val cash = com.porch.app.data.WalletAccount("a", "p", "Cash")
        val all = com.porch.app.data.withOlderAccounts(listOf(cash), listOf(entry("1", "a"), entry("2", "old", "a"), entry("3", "old")), "p")
        assertEquals(listOf("a" to "Cash", "old" to "Older account"), all.map { it.id to it.name })
    }

    @Test fun `every change is refused`() = check(ViewRule.Refuse, "POST /rest/v1/posts", "PATCH /rest/v1/chat_members", "DELETE /rest/v1/likes",
        "PUT /auth/v1/user", "POST /auth/v1/logout", "POST /auth/v1/factors", "DELETE /auth/v1/factors/1",
        "POST /storage/v1/object/photos/a.jpg", "DELETE /storage/v1/object/photos", "POST /functions/v1/push")

    @Test fun `the view itself, the sign-in and pictures stay the owner's`() = check(ViewRule.AsYourself, "POST /rest/v1/rpc/owner_view_as_end",
        "POST /rest/v1/rpc/owner_view_as_touch", "POST /auth/v1/token", "GET /auth/v1/user", "POST /storage/v1/object/sign/chat-media/a/b.jpg", "GET /storage/v1/object/public/photos/a.jpg")
}
