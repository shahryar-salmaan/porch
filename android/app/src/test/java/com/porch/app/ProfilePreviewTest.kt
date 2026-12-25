package com.porch.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.porch.app.data.Backend
import com.porch.app.data.FollowCounts
import com.porch.app.data.Highlight
import com.porch.app.data.Message
import com.porch.app.data.ProfileDetails
import com.porch.app.data.ProfileView
import com.porch.app.data.Repo
import com.porch.app.ui.chats.chatAlbum
import com.porch.app.ui.components.PhotoPages
import com.porch.app.ui.profile.Looker
import com.porch.app.ui.profile.LookerBar
import com.porch.app.ui.profile.PreviewBody
import com.porch.app.ui.profile.PreviewPage
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h900dp-xxhdpi")
class ProfilePreviewTest {
    @Before fun signIn() = Fake.signIn()

    private val answer = """{"pinned":{"id":3,"author_id":"me","author_name":"Rina","body":"Tea first.","created_at":"2026-12-20T10:00:00+00:00","quote_hidden":false},
        "posts":[{"id":2,"author_id":"me","author_name":"Rina","body":"Look","quote_of":9,"quote_hidden":true,"created_at":"2026-12-22T10:00:00+00:00"},
                 {"id":1,"author_id":"me","author_name":"Rina","body":"Mine","quote_of":8,"quote_hidden":false,"created_at":"2026-12-21T10:00:00+00:00"}],
        "reposts":[{"id":7,"author_id":"p2","author_name":"Oni","body":"Rain","created_at":"2026-12-01T10:00:00+00:00","quote_hidden":false,
                    "reposted_at":"2026-12-23T10:00:00+00:00","reposter":{"id":"me","username":"rina","display_name":"Rina"}}]}"""

    @Test fun reads() {
        val p = Repo.previewPosts(Backend.json.parseToJsonElement(answer).jsonObject)
        assertEquals(3L, p.pinned?.id)
        assertEquals(listOf(-1L, 8L), p.posts.map { it.quoteOf })   // one is not for them
        assertEquals("rina", p.reposts.single().repostedBy?.username)
    }

    @Test fun album() {
        fun m(id: Long, vararg photos: String, deleted: String? = null) = Message(id = id, chatId = "c", senderId = "a", createdAt = "2026-12-20T10:00:00+00:00",
            imageUrl = photos.firstOrNull(), additionalImageUrls = photos.drop(1), deletedAt = deleted)
        assertEquals(listOf("chat-media/1", "chat-media/2", "chat-media/3"), chatAlbum(listOf(m(1, "chat-media/1"), m(2), m(3, "chat-media/2", "chat-media/3"),
            m(4, "chat-media/4", deleted = "x"), m(5, "https://x.supabase.co/storage/v1/object/public/photos/a/stickers/s.webp"))))
    }

    @Test fun shots() {
        val p = Repo.previewPosts(Backend.json.parseToJsonElement(answer).jsonObject)
        val about = ProfileDetails("me", visibility = null, work = "Designer", hometown = "Feni")
        listOf(false, true).forEach { dark ->
            shot("view-as-anyone", dark) { Column {
                val v = ProfileView(true, about, friendsList = false, followsList = true, highlights = listOf(Highlight(1, "Roof", coverText = "Rain", coverBg = "#27405e", storyCount = 1)))
                LookerBar(Looker.Anyone, null, false, v) {}
                Box(Modifier.height(720.dp)) { PreviewBody(Fake.me.copy(bio = "Tea first, talk later."), FollowCounts(10, 11), Looker.Anyone, PreviewPage(v, listOf(p.pinned!!) + p.posts.takeLast(1), 3, null, true), false) {} }
            } }
            shot("view-as-private", dark) { Column {
                val v = ProfileView(false)
                LookerBar(Looker.Anyone, null, false, v) {}
                Box(Modifier.height(620.dp)) { PreviewBody(Fake.me.copy(isPrivate = true), FollowCounts(10, 11), Looker.Anyone, PreviewPage(v, emptyList(), null, null, false), false) {} }
            } }
        }
        shot("photos-slide", true) { Box(Modifier.height(700.dp)) { PhotoPages(listOf("a", "b", "c"), 1, {}) } }
    }
}
