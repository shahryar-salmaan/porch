package com.porch.app

import com.porch.app.data.CommentPeek
import com.porch.app.data.FeedPost
import com.porch.app.data.PostMemory
import com.porch.app.data.TagRef
import com.porch.app.ui.home.Talk
import com.porch.app.ui.home.talkOf
import org.junit.Assert.assertEquals
import org.junit.Test

/** The one quiet line under a post. The same examples as tests/feed-talk.test.mjs. */
class FeedTalkTest {
    private val post = FeedPost(1, "Hello", createdAt = "2026-12-24T10:00:00Z", authorId = "a")
    private val peek = CommentPeek(1, "b", "riya", "Riya", text = "Hi")
    private val rafi = TagRef("c", "rafi", "Rafi")
    private fun on(p: FeedPost, feed: Boolean = true, said: String? = null, hearted: Boolean = false) = talkOf(p, feed, "me", said, hearted, 2)

    @Test fun oneLineAndWhich() {
        assertEquals(Talk.Nothing, on(post))
        assertEquals(Talk.Liked, on(post.copy(likedBy = rafi)))
        assertEquals(Talk.First, on(post.copy(likedBy = rafi), hearted = true))
        assertEquals(Talk.Nothing, on(post.copy(commentCount = 3), hearted = true))
        assertEquals(Talk.Peek, on(post.copy(peek = peek, commentCount = 3), hearted = true))
        assertEquals(Talk.Yours, on(post.copy(peek = peek, commentCount = 3), said = "Me too"))
        assertEquals(Talk.Nothing, on(post.copy(authorId = "me"), hearted = true))
        assertEquals(Talk.Nothing, on(post.copy(authorIsBot = true), hearted = true))
        assertEquals(Talk.Nothing, on(post, feed = false, said = "Me too", hearted = true))
    }

    @Test fun whatYouWroteStaysWithYourProfile() {
        PostMemory.reacted("t1", 77, "love"); PostMemory.said("t1", 77, " Me\n too ")
        assertEquals("Me too" to true, PostMemory.saidOn("t1", 77) to PostMemory.justHearted("t1", 77))
        assertEquals(null to false, PostMemory.saidOn("t2", 77) to PostMemory.justHearted("t2", 77))
        PostMemory.reacted("t1", 77, null); PostMemory.said("t1", 77, null)
        assertEquals(null to false, PostMemory.saidOn("t1", 77) to PostMemory.justHearted("t1", 77))
    }
}
