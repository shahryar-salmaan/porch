package com.porch.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CounterRefreshTest {
    @Test fun chatBurstDoesNotRequestNotificationsOrFriends() {
        val pending = PendingCounterRefresh()
        repeat(20) { pending.add(CounterRefresh.CHATS) }
        assertEquals(CounterRefresh.CHATS, pending.take())
        assertEquals(0, pending.take())
    }

    @Test fun distinctInvalidationsSurviveConflation() {
        val pending = PendingCounterRefresh()
        pending.add(CounterRefresh.NOTIFICATIONS)
        pending.add(CounterRefresh.FRIENDS)
        assertEquals(CounterRefresh.NOTIFICATIONS or CounterRefresh.FRIENDS, pending.take())
    }

    @Test fun workAddedDuringPreviousRefreshIsNotLost() {
        val pending = PendingCounterRefresh()
        pending.add(CounterRefresh.ALL)
        assertEquals(CounterRefresh.ALL, pending.take())
        pending.add(CounterRefresh.CHATS)
        assertEquals(CounterRefresh.CHATS, pending.take())
    }
}
