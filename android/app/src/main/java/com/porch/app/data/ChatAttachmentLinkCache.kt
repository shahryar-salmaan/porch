package com.porch.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Private signed URLs are short-lived and belong to one active profile session only.
 * All access is from the main dispatcher. Late responses from a prior activation are ignored. */
internal class ChatAttachmentLinkCache(
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val maxEntries: Int = 256,
) {
    class Session(val accountId: String, val profileId: String)
    data class Link(val url: String, val refreshAt: Long)

    private val active = MutableStateFlow<Session?>(null)
    val session = active.asStateFlow()
    private val links = object : LinkedHashMap<String, Link>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Link>?) = size > maxEntries
    }

    fun activate(accountId: String, profileId: String) {
        val prior = active.value
        if (prior != null && prior.accountId == accountId && prior.profileId == profileId) return
        links.clear()
        active.value = Session(accountId, profileId)
    }

    fun clear() {
        links.clear()
        active.value = null
    }

    fun isActive(viewer: Session) = active.value === viewer

    fun get(viewer: Session, ref: String): Link? {
        if (!isActive(viewer)) return null
        val link = links[ref] ?: return null
        if (remaining(link) <= 0) { links.remove(ref); return null }
        return link
    }

    fun startedAt() = clockMs()

    // Signing grants 10 minutes; renew after no more than 9, measured from request start.
    fun remember(viewer: Session, ref: String, url: String, startedAt: Long): Link? {
        val link = Link(url, startedAt + 540_000L)
        if (!isActive(viewer) || remaining(link) <= 0 || url.isBlank()) return null
        // A slow concurrent response must never replace a newer grant.
        return get(viewer, ref)?.takeIf { it.refreshAt >= link.refreshAt }
            ?: link.also { links[ref] = it }
    }

    fun remaining(link: Link): Long = link.refreshAt - clockMs()
}
