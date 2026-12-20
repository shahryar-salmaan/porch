package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationCacheTest {
    private val cache = NotificationCache()

    private fun activate(accountId: String = "account", profileId: String = "profile") =
        run {
            cache.activate(accountId, profileId)
            checkNotNull(cache.session.value)
        }

    private fun row(id: Long) = NotificationRow(id, "like", createdAt = "2026-12-21T00:00:00Z")

    @Test
    fun reopeningShowsLastSuccessfulListBeforeRefreshCompletes() {
        val session = activate()
        assertNull(cache.rows(session))
        assertTrue(cache.complete(checkNotNull(cache.begin(session)), Result.success(listOf(row(1)))))

        val reopened = activate()
        val refresh = checkNotNull(cache.begin(reopened))
        assertEquals(listOf(row(1)), cache.rows(reopened))
        assertTrue(cache.complete(refresh, Result.success(emptyList())))
        // An empty success is also a cache hit and should not show a shimmer.
        assertEquals(emptyList<NotificationRow>(), cache.rows(activate()))
    }

    @Test
    fun failedRefreshKeepsTheListAndAllowsRetry() {
        val session = activate()
        assertTrue(cache.complete(checkNotNull(cache.begin(session)), Result.success(listOf(row(1)))))

        val refresh = checkNotNull(cache.begin(session))
        assertTrue(cache.complete(refresh, Result.failure(IllegalStateException("offline"))))
        assertEquals(listOf(row(1)), cache.rows(session))
        assertTrue(cache.complete(checkNotNull(cache.begin(session)), Result.success(listOf(row(2)))))
        assertEquals(listOf(row(2)), cache.rows(session))
    }

    @Test
    fun switchingProfilesRejectsLateResultsEvenAfterSwitchingBack() {
        val first = activate(profileId = "first")
        assertTrue(cache.complete(checkNotNull(cache.begin(first)), Result.success(listOf(row(1)))))
        val previousRefresh = checkNotNull(cache.begin(first))

        val second = activate(profileId = "second")
        assertNull(cache.rows(first))
        assertNull(cache.rows(second))
        assertFalse(cache.complete(previousRefresh, Result.success(listOf(row(99)))))
        assertFalse(cache.markRead(previousRefresh))
        assertFalse(cache.update(first) { emptyList() })
        assertTrue(cache.complete(checkNotNull(cache.begin(second)), Result.success(listOf(row(2)))))
        assertEquals(listOf(row(2)), cache.rows(second))

        val backToFirst = activate(profileId = "first")
        assertNotSame(first, backToFirst)
        assertFalse(cache.complete(previousRefresh, Result.success(listOf(row(99)))))
        assertEquals(listOf(row(1)), cache.rows(backToFirst))
    }

    @Test
    fun clearingTheSessionAndSwitchingAccountsDiscardPrivateRows() {
        val first = activate()
        val load = checkNotNull(cache.begin(first))
        assertTrue(cache.complete(load, Result.success(listOf(row(1)))))
        val otherAccount = activate(accountId = "other-account")
        assertNull(cache.rows(otherAccount))
        assertTrue(cache.complete(checkNotNull(cache.begin(otherAccount)), Result.success(listOf(row(2)))))
        val pending = checkNotNull(cache.begin(otherAccount))

        cache.clear()
        assertNull(cache.session.value)
        val signedBackIn = activate(accountId = "other-account")
        assertFalse(cache.complete(pending, Result.success(listOf(row(3)))))
        assertNull(cache.rows(signedBackIn))
        assertNull(cache.rows(activate()))
    }

    @Test
    fun readStatusAndLocalRemovalSurviveReopening() {
        val session = activate()
        val load = checkNotNull(cache.begin(session))
        assertTrue(cache.complete(load, Result.success(listOf(row(1), row(2)))))
        assertTrue(cache.markRead(load))
        assertEquals(listOf(row(1).copy(read = true), row(2).copy(read = true)), cache.rows(activate()))

        val refresh = checkNotNull(cache.begin(session))
        assertTrue(cache.update(session) { rows -> rows.filter { it.id != 1L } })
        assertFalse(cache.complete(refresh, Result.success(listOf(row(1), row(2)))))
        assertEquals(listOf(row(2).copy(read = true)), cache.rows(activate()))
    }
}
