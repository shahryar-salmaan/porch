package com.porch.app

import com.porch.app.data.MyStatus
import com.porch.app.data.Profile
import com.porch.app.ui.settings.untilText
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZonedDateTime

/** "Do not disturb": when it ends and how that reads. The website has the same examples (my-status.test.mjs). */
class StatusTest {
    private val now = ZonedDateTime.parse("2026-12-31T22:15:00+06:00[Asia/Dhaka]")
    private fun words(end: ZonedDateTime?) = untilText(end?.toInstant(), now) { "%02d:%02d".format(it.hour, it.minute) }

    @Test fun ends() {
        assertEquals(listOf("", "until 23:15", "until tomorrow 08:00", "until Sat 08:00"), listOf(null, now.plusHours(1), MyStatus.morning(now), MyStatus.morning(now).plusDays(1)).map(::words))
        assertEquals("2026-12-31T08:00", MyStatus.morning(now.withHour(3)).toLocalDateTime().toString())
        val dnd = Profile("me", status = "dnd"); val t = Instant.parse("2026-12-31T10:00:00Z")
        assertEquals(listOf(true, false, false, false), listOf(MyStatus.over(dnd, t, t), MyStatus.over(dnd, t, t.minusSeconds(1)), MyStatus.over(dnd, null, t), MyStatus.over(dnd.copy(status = "auto"), t, t)))
    }
}
