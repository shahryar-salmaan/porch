package com.porch.app

import com.porch.app.data.ViewRule
import com.porch.app.data.viewRule
import org.junit.Assert.assertEquals
import org.junit.Test

/** The owner's read-only view: looking goes out as the viewed person, changes don't leave the phone. */
class ViewAsTest {
    private fun check(rule: ViewRule, vararg asks: String) = asks.forEach { a -> val (m, p) = a.split(' '); assertEquals(a, rule, viewRule(m, p)) }

    @Test fun `reading is done as them`() = check(ViewRule.AsThem, "GET /rest/v1/posts", "HEAD /rest/v1/notifications", "POST /rest/v1/rpc/my_chats")

    @Test fun `every change is refused`() = check(ViewRule.Refuse, "POST /rest/v1/posts", "PATCH /rest/v1/chat_members", "DELETE /rest/v1/likes",
        "PUT /auth/v1/user", "POST /auth/v1/logout", "POST /auth/v1/factors", "DELETE /auth/v1/factors/1",
        "POST /storage/v1/object/photos/a.jpg", "DELETE /storage/v1/object/photos", "POST /functions/v1/push")

    @Test fun `the view itself, the sign-in and pictures stay the owner's`() = check(ViewRule.AsYourself, "POST /rest/v1/rpc/owner_view_as_end",
        "POST /rest/v1/rpc/owner_view_as_touch", "POST /auth/v1/token", "GET /auth/v1/user", "POST /storage/v1/object/sign/chat-media/a/b.jpg", "GET /storage/v1/object/public/photos/a.jpg")
}
