package com.porch.app.data

import org.junit.Assert.*
import org.junit.Test

class ChatAttachmentLinkCacheTest {
    private var now = 100L
    private val cache = ChatAttachmentLinkCache({ now }, maxEntries = 2)
    private fun activate(account: String = "a", profile: String = "p"): ChatAttachmentLinkCache.Session {
        cache.activate(account, profile)
        return checkNotNull(cache.session.value)
    }

    @Test fun reuseUntilTheRefreshDeadline() {
        val session = activate()
        val link = cache.remember(session, "chat-media/file", "url", now)
        now += 539_999
        assertEquals(link, cache.get(session, "chat-media/file"))
        now++
        assertNull(cache.get(session, "chat-media/file"))
    }

    @Test fun switchingProfilesRejectsOldAndLateGrantsEvenAfterReturning() {
        val first = activate()
        cache.remember(first, "photo", "old", now)
        val second = activate(profile = "q")
        assertNull(cache.get(second, "photo"))
        assertNull(cache.remember(first, "photo", "late", now))
        val back = activate()
        assertNotSame(first, back)
        assertNull(cache.get(back, "photo"))
        assertNull(cache.remember(first, "photo", "late", now))
    }

    @Test fun signingOutOrChangingAccountsInvalidatesTheCache() {
        val first = activate()
        cache.remember(first, "photo", "secret", now)
        val second = activate(account = "b")
        assertNull(cache.get(second, "photo"))
        cache.remember(second, "photo", "another", now)
        cache.clear()
        assertNull(cache.session.value)
        assertNull(cache.get(second, "photo"))
        assertNull(cache.remember(second, "photo", "late", now))
    }

    @Test fun boundedCacheAndNoSlowResponseOverwrite() {
        val session = activate()
        cache.remember(session, "one", "url-1", now)
        cache.remember(session, "two", "url-2", now)
        now++
        val newer = cache.remember(session, "one", "new", now)
        assertEquals(newer, cache.remember(session, "one", "late", now - 1))
        cache.remember(session, "three", "url-3", now)
        assertNull(cache.get(session, "two"))
        assertEquals("new", cache.get(session, "one")?.url)
    }
}
