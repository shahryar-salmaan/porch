package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import com.porch.app.data.ChatSummary
import com.porch.app.data.MiniProfile
import com.porch.app.data.Story
import com.porch.app.data.StoryGroup
import com.porch.app.ui.chats.ChatRow
import com.porch.app.ui.chats.ChatStories
import com.porch.app.ui.home.StoryTray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The story circle round people's pictures in the chats. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ChatStoryTest {
    private fun group(id: String, name: String, seen: Boolean, audience: String = "friends") =
        StoryGroup(MiniProfile(id, id, name), listOf(Story(id.hashCode().toLong(), id, audience = audience)), if (seen) setOf(id.hashCode().toLong()) else emptySet())
    private val groups = listOf(group("me", "Me", true), group("nadia", "Nadia Rahman", false), group("rafi", "Rafi Ahmed", true), group("mim", "Mim Akter", false, "close_friends"))

    @Before fun setUp() = Fake.signIn()

    @Test fun `whose circle, and when to ask again`() {
        StoryTray.keep("me", groups, now = 1_000_000)
        assertEquals("nadia", StoryTray.of("me", "nadia")!!.profile.id)
        assertNull("no story", StoryTray.of("me", "tania"))
        assertNull("a group chat", StoryTray.of("me", null))
        assertNull("your own", StoryTray.of("me", "me"))
        assertNull("another of your profiles sees nothing of this one's", StoryTray.of("page", "nadia"))
        assertFalse(StoryTray.stale("me", now = 1_100_000))
        assertTrue(StoryTray.stale("me", now = 1_200_000))
        assertTrue(StoryTray.stale("page", now = 1_100_000))
    }

    private fun rows(dark: Boolean) = shot("chat-stories", dark) {
        StoryTray.keep("me", groups)
        com.porch.app.data.AppState.activeNow.value = mapOf("nadia" to "online")
        val stories = ChatStories("me")
        Column(Modifier.fillMaxWidth()) {
            listOf("nadia" to "Nadia Rahman", "rafi" to "Rafi Ahmed", "mim" to "Mim Akter", "tania" to "Tania").forEach { (id, name) ->
                ChatRow(ChatSummary(id, "direct", otherId = id, otherName = name, lastBody = "See you at the book fair!", lastSender = id, lastMessageAt = "2026-12-17T10:00:00Z"), "me", {}, {}, stories = stories)
            }
        }
    }
    @Test fun light() = rows(false)
    @Test fun dark() = rows(true)
}
