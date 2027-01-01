package com.porch.app

import com.porch.app.data.CommentPeek
import com.porch.app.data.FeedPost
import com.porch.app.data.PostMemory
import com.porch.app.ui.home.Talk
import com.porch.app.ui.home.talkOf
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one quiet line under a post. The same examples as tests/feed-talk.test.mjs. */
class FeedTalkTest {
    private val post = FeedPost(1, "Hello", createdAt = "2026-12-24T10:00:00Z", authorId = "a")
    private val peek = CommentPeek(1, "b", "riya", "Riya", text = "Hi")

    @Test fun oneLineAndWhich() {
        assertEquals(Talk.Nothing, talkOf(post, true, null))
        assertEquals(Talk.Peek, talkOf(post.copy(peek = peek), true, null))
        assertEquals(Talk.Yours, talkOf(post.copy(peek = peek), true, "Me too"))
        assertEquals(Talk.Nothing, talkOf(post, false, "Me too"))
    }

    @Test fun whatYouWroteStaysWithYourProfile() {
        PostMemory.said("t1", 77, " Me\n too ")
        assertEquals("Me too" to null, PostMemory.saidOn("t1", 77) to PostMemory.saidOn("t2", 77))
        PostMemory.said("t1", 77, null)
        assertEquals(null, PostMemory.saidOn("t1", 77))
    }
}
