package com.porch.app

import com.porch.app.ui.chats.lastSeenLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class LastSeenTest {
    private val now = ZonedDateTime.of(2026, 12, 22, 21, 0, 0, 0, ZoneId.of("Asia/Dhaka"))

    @Test fun labels() {
        assertEquals("Active 5 min ago", lastSeenLabel("2026-12-22T14:55:00Z", now))
        assertEquals("Last seen today at 9:40 am", lastSeenLabel("2026-12-22T03:40:00Z", now))
        assertEquals("Last seen yesterday at 11:15 pm", lastSeenLabel("2026-12-21T17:15:00Z", now))
        assertEquals("Last seen 3 Dec", lastSeenLabel("2026-12-03T10:00:00+00:00", now))
    }
}
