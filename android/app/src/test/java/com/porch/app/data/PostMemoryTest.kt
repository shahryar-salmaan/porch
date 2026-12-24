package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** A post you liked keeps its heart on every screen, whichever copy of the post that screen holds. */
class PostMemoryTest {
    private val old = LoadedAt(System.nanoTime() - 60_000_000_000)
    private fun post(id: Long, likes: Long = 1, mine: String? = null, at: LoadedAt = old) =
        FeedPost(id, "Hello", createdAt = "2026-12-24T10:00:00Z", authorId = "a", likeCount = likes, likedByMe = mine != null, myReaction = mine, loadedAt = at)

    @Test fun `a like shows on the feed's older copy, once`() {
        PostMemory.reacted("me", 1, "love")
        val seen = PostMemory.now("me", post(1))
        assertEquals("love" to 2L, seen.myReaction to seen.likeCount)
        assertEquals(seen, PostMemory.now("me", seen))            // not counted again
        assertEquals(2L, PostMemory.now("me", post(1, 2, "love")).likeCount)   // a copy that already has it
        PostMemory.reacted("me", 1, null)
        assertEquals(null to 1L, PostMemory.now("me", seen).let { it.myReaction to it.likeCount })
    }

    @Test fun `a copy loaded later wins, and other profiles are left alone`() {
        PostMemory.reacted("me", 2, "love")
        val later = post(2, 7, null, LoadedAt(System.nanoTime() + 60_000_000_000))
        assertSame(later.body, PostMemory.now("me", later).body)
        assertEquals(null to 7L, PostMemory.now("me", later).let { it.myReaction to it.likeCount })
        assertEquals(1L, PostMemory.now("someone else", post(2)).likeCount)
    }

    @Test fun `reposts, coins and saving too`() {
        PostMemory.reposted("me", 3, true); PostMemory.gifted("me", 3, 40); PostMemory.saved("me", 3, 9)
        val p = PostMemory.now("me", post(3))
        assertEquals(listOf(true, 1L, 40L, 9L), listOf(p.repostedByMe, p.repostCount, p.giftCoins, p.bookmarkId))
        assertEquals("another kind of reaction doesn't change the count", 1L, run { PostMemory.reacted("me", 4, "haha"); PostMemory.now("me", post(4, 1, "love")).likeCount })
    }

    @Test fun `when a copy was loaded never makes two posts differ`() = assertEquals(post(5), post(5, at = LoadedAt()))
}
