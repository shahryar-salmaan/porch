package com.porch.app.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The app asks the server only for what can have changed, and only while somebody is looking. */
@OptIn(ExperimentalCoroutinesApi::class)
class FewerRequestsTest {
    @Test fun theLiveConnectionWaitsForYouAndLetsGoWhenYouLeave() = runTest {
        val inUse = MutableStateFlow(false)
        var open = 0; var opened = 0
        val job = launch { whileInUse(inUse, 120_000) { open++; opened++; try { awaitCancellation() } finally { open-- } } }
        runCurrent(); assertEquals("a push woke Porch: nothing connects", 0, opened)
        inUse.value = true; runCurrent(); assertEquals(1, open)
        inUse.value = false; advanceTimeBy(60_000); assertEquals("away for a minute: still connected", 1, open)
        inUse.value = true; runCurrent(); assertEquals("back in time: the same connection", 1, opened)
        inUse.value = false; advanceTimeBy(121_000); runCurrent(); assertEquals("away longer: let go", 0, open)
        inUse.value = true; runCurrent(); assertEquals("back again: connected again", 2, opened)
        assertEquals(1, open)
        job.cancel()
    }

    @Test fun aPushAsksOnlyForWhatItIsAbout() {
        assertEquals(CounterRefresh.NOTIFICATIONS, CounterRefresh.forPush("like"))
        assertEquals(CounterRefresh.NOTIFICATIONS or CounterRefresh.FRIENDS, CounterRefresh.forPush("friend_request"))
        listOf("like", "comment", "mention").forEach { assertFalse(it, changesScreens(it)) }
        listOf("follow_accept", "relationship", "friend_accept", "something_new", null).forEach { assertTrue("$it", changesScreens(it)) }
    }

    private fun chat(id: String, by: String?, at: String) = ChatSummary(id = id, kind = "direct", lastSender = by, lastMessageAt = at)

    @Test fun deliveredIsToldOncePerNewMessage() {
        val list = listOf(chat("a", "sam", "2026-12-24T10:00:00+00:00"), chat("b", "me", "2026-12-24T11:00:00+00:00"))
        assertTrue(Delivered.due("me", list))
        assertFalse("the same list again", Delivered.due("me", list))
        assertFalse("only your own message is newer", Delivered.due("me", list + chat("c", "me", "2026-12-24T12:00:00+00:00")))
        assertTrue(Delivered.due("me", list + chat("c", "sam", "2026-12-24T12:00:00.5+00:00")))
        assertTrue("another profile of yours", Delivered.due("other", list))
    }

    @Test fun reactionsAreNotAskedForMessagesThatJustCame() {
        val asked = ReactionsAsked { Instant.parse("2026-12-24T10:00:30Z") }
        fun m(id: Long, at: String) = Message(id = id, chatId = "c", senderId = "sam", createdAt = at)
        val old = m(1, "2026-12-24T09:00:00+00:00")
        assertFalse("first time", asked.covers("x", listOf(old)))
        asked.done("x", listOf(1))
        assertTrue("one that just came", asked.covers("x", listOf(old, m(2, "2026-12-24T10:00:29+00:00"))))
        assertFalse("somebody reacted, or you came back", asked.covers("y", listOf(old)))
        assertFalse("an older one that was missed", asked.covers("x", listOf(old, m(3, "2026-12-24T09:58:00+00:00"))))
    }
}
