package com.porch.app.data

import org.junit.Assert.*
import org.junit.Test

class LiveFiltersTest {
    private fun id(n: Int) = "00000000-0000-4000-8000-" + n.toString().padStart(12, '0')

    @Test fun listsEachChatOnce() {
        assertEquals("chat_id=in.(${id(1)},${id(2)})", LiveFilters.inList("chat_id", listOf(id(1), id(2), id(1))))
    }

    @Test fun staysWithinTheSupabaseLimit() {
        val filter = LiveFilters.inList("id", (0 until 150).map(::id))!!
        assertEquals(LiveFilters.CHAT_LIMIT, filter.split(",").size)
    }

    @Test fun ignoresAnythingThatIsNotAChatId() {
        assertNull(LiveFilters.inList("chat_id", emptyList()))
        assertNull(LiveFilters.inList("chat_id", listOf("x),y")))
    }
}
