package com.porch.app.data

import androidx.compose.runtime.mutableStateMapOf

/** When this copy of a post came from the server. It never makes two copies of a post count as different. */
class LoadedAt(val nanos: Long = System.nanoTime()) {
    override fun equals(other: Any?) = other is LoadedAt
    override fun hashCode() = 0
}

/**
 * What you did with posts since they were loaded: your reaction, repost, coins, vote and saving. The feed, a post's own page,
 * profiles and search each hold their own copy of a post, and a card is thrown away when it leaves the screen;
 * without this a post you just liked came back with an empty heart. A copy loaded later wins, the server knows best.
 */
object PostMemory {
    /** The post somebody just tapped: its page starts with it, instead of grey bars until the server answers. Only for that one page. */
    private var tapped: FeedPost? = null
    fun tapped(p: FeedPost) { tapped = p }
    fun takeTapped(id: Long): FeedPost? = tapped?.takeIf { it.id == id && System.nanoTime() - it.loadedAt.nanos < 3_600_000_000_000L }.also { tapped = null }

    private data class Did(val at: Long, val reaction: String? = null, val reacted: Long = 0, val reposted: Boolean = false, val repostedSet: Long = 0,
                           val coins: Long = 0, val gifted: Long = 0, val bookmark: Long? = null, val saved: Long = 0,
                           val poll: PollView? = null, val voted: Long = 0, val said: String? = null)
    private val did = mutableStateMapOf<String, Did>()   // by profile and post
    private const val GRACE = 5_000_000_000L   // a copy asked for just before the tap may arrive just after it

    private fun note(me: String, post: Long, change: Did.(Long) -> Did) {
        val now = System.nanoTime()
        if (did.size > 500) did.entries.minByOrNull { it.value.at }?.let { did.remove(it.key) }
        did["$me/$post"] = (did["$me/$post"] ?: Did(now)).change(now).copy(at = now)
    }
    fun reacted(me: String, post: Long, kind: String?) = note(me, post) { copy(reaction = kind, reacted = it) }
    fun reposted(me: String, post: Long, on: Boolean) = note(me, post) { copy(reposted = on, repostedSet = it) }
    fun gifted(me: String, post: Long, total: Long) = note(me, post) { copy(coins = total, gifted = it) }
    fun saved(me: String, post: Long, bookmark: Long?) = note(me, post) { copy(bookmark = bookmark, saved = it) }

    /** What you just wrote under a post (null: taken back), for the line under it in the feed. */
    fun said(me: String, post: Long, words: String?) = note(me, post) { copy(said = words?.replace(Regex("\\s+"), " ")?.trim()?.take(140)?.ifEmpty { null }) }
    fun saidOn(me: String, post: Long): String? = did["$me/$post"]?.said

    fun voted(me: String, post: Long, poll: PollView) = note(me, post) { copy(poll = poll, voted = it) }

    /** This copy of a post with what you did since. */
    fun now(me: String, p: FeedPost): FeedPost {
        val d = did["$me/${p.id}"] ?: return p
        fun newer(at: Long) = at != 0L && at + GRACE > p.loadedAt.nanos
        var out = p
        val had = p.myReaction != null || p.likedByMe
        if (newer(d.reacted) && (d.reaction != p.myReaction || had != (d.reaction != null))) out = out.copy(myReaction = d.reaction, likedByMe = d.reaction != null,
            likeCount = (p.likeCount + (if (d.reaction != null) 1 else 0) - (if (had) 1 else 0)).coerceAtLeast(0))
        if (newer(d.repostedSet) && d.reposted != p.repostedByMe) out = out.copy(repostedByMe = d.reposted, repostCount = (p.repostCount + if (d.reposted) 1 else -1).coerceAtLeast(0))
        if (newer(d.gifted)) out = out.copy(giftCoins = d.coins)
        if (newer(d.saved)) out = out.copy(bookmarkId = d.bookmark)
        if (newer(d.voted) && p.poll != null) out = out.copy(poll = d.poll)
        return out
    }
}
