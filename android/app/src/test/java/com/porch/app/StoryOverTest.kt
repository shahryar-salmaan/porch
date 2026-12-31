package com.porch.app

import com.porch.app.data.StoryRef
import com.porch.app.ui.chats.storyOver
import org.junit.Assert.assertEquals
import org.junit.Test

/** The same examples as in the website's tests/chat-drafts.test.mjs. */
class StoryOverTest {
    private val now = java.time.Instant.parse("2026-12-31T12:00:00Z")
    private val old = "2026-12-30T11:00:00+00:00"

    @Test fun aStoryThatIsOverIsOneLine() {
        assertEquals("", storyOver(StoryRef(text = "Story"), old, now))
        assertEquals("Eid Mubarak", storyOver(StoryRef(text = " Eid Mubarak "), old, now))
        assertEquals(null, storyOver(StoryRef(text = "Eid Mubarak"), "2026-12-31T11:00:00+00:00", now))
        assertEquals(null, storyOver(StoryRef(imageUrl = "x.jpg"), old, now))
        assertEquals(null, storyOver(null, old, now))
    }
}
